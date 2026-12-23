package com.example.engine

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.example.model.OfficeDocument
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

object OfficeParser {

    val supportedDocumentExtensions = setOf(
        "pdf", "docx", "doc", "xlsx", "xls", "pptx", "ppt",
        "odt", "ods", "odp", "rtf", "csv", "tsv",
        "txt", "md", "json", "xml", "log", "html", "htm",
        "yaml", "yml", "ini", "conf", "kt", "java", "cpp", "c", "h", "py", "js", "css"
    )

    fun isDocumentExtension(ext: String): Boolean = ext.lowercase() in supportedDocumentExtensions

    fun parseFromUri(context: Context, uri: Uri, displayName: String, sheetIndex: Int = 0): OfficeDocument {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                parseStream(stream, displayName, sheetIndex)
            } ?: OfficeDocument.ErrorDoc(displayName, "Tidak dapat membuka aliran file.")
        } catch (e: Exception) {
            OfficeDocument.ErrorDoc(displayName, "Gagal membaca dokumen: ${e.localizedMessage}")
        }
    }

    fun parseStream(inputStream: InputStream, fileName: String, sheetIndex: Int = 0): OfficeDocument {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "docx" -> parseDocx(inputStream, fileName)
            "xlsx" -> parseXlsx(inputStream, fileName, sheetIndex)
            "pptx" -> parsePptx(inputStream, fileName)
            "odt" -> parseOdt(inputStream, fileName)
            "ods" -> parseOds(inputStream, fileName)
            "odp" -> parseOdp(inputStream, fileName)
            "rtf" -> parseRtf(inputStream, fileName)
            "csv" -> parseDelimited(inputStream, fileName, listOf(',', ';'))
            "tsv" -> parseDelimited(inputStream, fileName, listOf('\t'))
            "doc", "xls", "ppt" -> parseLegacyBinaryReadable(inputStream, fileName, ext.uppercase())
            else -> parsePlainText(inputStream, fileName)
        }
    }

    private fun readZipEntries(inputStream: InputStream, predicate: (String) -> Boolean): Map<String, ByteArray> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && predicate(entry.name)) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return entries
    }

    private fun parseDocx(inputStream: InputStream, fileName: String): OfficeDocument {
        val entries = readZipEntries(inputStream) { it == "word/document.xml" }
        val docBytes = entries["word/document.xml"]
            ?: return OfficeDocument.ErrorDoc(fileName, "File DOCX tidak berisi word/document.xml yang valid.")

        val paragraphs = mutableListOf<OfficeDocument.TextDoc.Paragraph>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(docBytes), "UTF-8")

        var event = parser.eventType
        val currentText = StringBuilder()
        var isHeading = false
        var isBold = false
        var inText = false

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "p" -> {
                        currentText.clear()
                        isHeading = false
                        isBold = false
                    }
                    "pStyle" -> {
                        val styleVal = parser.getAttributeValue(null, "w:val")
                            ?: parser.getAttributeValue("http://schemas.openxmlformats.org/wordprocessingml/2006/main", "val")
                            ?: ""
                        if (styleVal.contains("Heading", ignoreCase = true) || styleVal.contains("Title", ignoreCase = true)) {
                            isHeading = true
                        }
                    }
                    "b" -> isBold = true
                    "t" -> inText = true
                    "br" -> currentText.append('\n')
                    "tab" -> currentText.append("    ")
                }
                XmlPullParser.TEXT -> if (inText) currentText.append(parser.text ?: "")
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "p" -> {
                        val txt = currentText.toString().trim()
                        if (txt.isNotEmpty()) {
                            paragraphs.add(OfficeDocument.TextDoc.Paragraph(txt, isHeading, isBold))
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (paragraphs.isEmpty()) {
            paragraphs.add(OfficeDocument.TextDoc.Paragraph("(Dokumen Word kosong)", false, false))
        }
        return OfficeDocument.TextDoc(fileName, paragraphs)
    }

    private fun parseXlsx(inputStream: InputStream, fileName: String, sheetIndex: Int): OfficeDocument {
        val entries = readZipEntries(inputStream) {
            it == "xl/workbook.xml" || it == "xl/sharedStrings.xml" || it.startsWith("xl/worksheets/sheet")
        }
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheetKeys = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 999 }

        if (sheetKeys.isEmpty()) {
            return OfficeDocument.ErrorDoc(fileName, "Tidak ditemukan lembar kerja pada file XLSX.")
        }

        val workbookNames = entries["xl/workbook.xml"]?.let { parseWorkbookSheetNames(it) } ?: emptyList()
        val displayNames = sheetKeys.mapIndexed { idx, key ->
            workbookNames.getOrNull(idx) ?: key.substringAfterLast('/').substringBefore('.').uppercase()
        }
        val safeIdx = sheetIndex.coerceIn(0, sheetKeys.lastIndex)
        val sheetBytes = entries[sheetKeys[safeIdx]]!!

        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(sheetBytes), "UTF-8")

        var event = parser.eventType
        var currentRow = mutableListOf<String>()
        var cellType: String? = null
        var inValue = false
        val valueBuilder = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> currentRow = mutableListOf()
                    "c" -> {
                        cellType = parser.getAttributeValue(null, "t")
                        // Isi sel kosong yang dilewati file agar kolom tidak bergeser
                        val col = parser.getAttributeValue(null, "r").orEmpty()
                            .takeWhile { it.isLetter() }
                            .fold(0) { n, ch -> n * 26 + (ch.uppercaseChar() - 'A' + 1) }
                        while (currentRow.size < minOf(col - 1, 200)) currentRow.add("")
                        valueBuilder.clear()
                    }
                    "v", "t" -> inValue = true
                }
                XmlPullParser.TEXT -> if (inValue) valueBuilder.append(parser.text ?: "")
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v", "t" -> inValue = false
                    "c" -> {
                        val raw = valueBuilder.toString()
                        val resolved = if (cellType == "s") {
                            val idx = raw.toIntOrNull()
                            if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else raw
                        } else {
                            raw
                        }
                        currentRow.add(resolved)
                    }
                    "row" -> {
                        if (currentRow.any { it.isNotBlank() }) {
                            rows.add(currentRow.toList())
                        }
                    }
                }
            }
            event = parser.next()
        }

        return OfficeDocument.SpreadsheetDoc(fileName, displayNames, safeIdx, rows.take(400))
    }

    private fun parseWorkbookSheetNames(bytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val n = parser.getAttributeValue(null, "name")
                if (!n.isNullOrBlank()) names.add(n)
            }
            event = parser.next()
        }
        return names
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        val current = StringBuilder()
        var inT = false
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> current.clear()
                    "t" -> inT = true
                }
                XmlPullParser.TEXT -> if (inT) current.append(parser.text ?: "")
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inT = false
                    "si" -> list.add(current.toString())
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parsePptx(inputStream: InputStream, fileName: String): OfficeDocument {
        val entries = readZipEntries(inputStream) { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
        val slideKeys = entries.keys.sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 999 }
        if (slideKeys.isEmpty()) {
            return OfficeDocument.ErrorDoc(fileName, "Tidak ditemukan slide pada file PPTX.")
        }

        val slides = slideKeys.mapIndexed { idx, key ->
            val texts = extractTextsByParagraph(entries[key]!!, "p", "t")
            val title = texts.firstOrNull() ?: "Slide ${idx + 1}"
            val bullets = if (texts.size > 1) texts.drop(1) else emptyList()
            OfficeDocument.PresentationDoc.Slide(idx + 1, title, bullets)
        }
        return OfficeDocument.PresentationDoc(fileName, slides)
    }

    private fun parseOdt(inputStream: InputStream, fileName: String): OfficeDocument {
        val entries = readZipEntries(inputStream) { it == "content.xml" }
        val bytes = entries["content.xml"] ?: return OfficeDocument.ErrorDoc(fileName, "File ODT tidak valid.")
        val paragraphs = mutableListOf<OfficeDocument.TextDoc.Paragraph>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        val cur = StringBuilder()
        var isHeading = false
        var inPara = false
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name
                    if (name == "h" || name == "p") {
                        cur.clear()
                        isHeading = name == "h"
                        inPara = true
                    }
                }
                XmlPullParser.TEXT -> if (inPara) cur.append(parser.text ?: "")
                XmlPullParser.END_TAG -> {
                    val name = parser.name
                    if ((name == "h" || name == "p") && inPara) {
                        val txt = cur.toString().trim()
                        if (txt.isNotEmpty()) paragraphs.add(OfficeDocument.TextDoc.Paragraph(txt, isHeading, isHeading))
                        inPara = false
                    }
                }
            }
            event = parser.next()
        }
        return OfficeDocument.TextDoc(fileName, paragraphs.ifEmpty { listOf(OfficeDocument.TextDoc.Paragraph("(Dokumen ODT kosong)")) })
    }

    private fun parseOds(inputStream: InputStream, fileName: String): OfficeDocument {
        val entries = readZipEntries(inputStream) { it == "content.xml" }
        val bytes = entries["content.xml"] ?: return OfficeDocument.ErrorDoc(fileName, "File ODS tidak valid.")
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        var currentRow = mutableListOf<String>()
        val cellText = StringBuilder()
        var inText = false
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "table-row" -> currentRow = mutableListOf()
                    "table-cell" -> cellText.clear()
                    "p" -> inText = true
                }
                XmlPullParser.TEXT -> if (inText) cellText.append(parser.text ?: "")
                XmlPullParser.END_TAG -> when (parser.name) {
                    "p" -> inText = false
                    "table-cell" -> currentRow.add(cellText.toString().trim())
                    "table-row" -> if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
                }
            }
            event = parser.next()
        }
        return OfficeDocument.SpreadsheetDoc(fileName, listOf("Sheet1"), 0, rows.take(400))
    }

    private fun parseOdp(inputStream: InputStream, fileName: String): OfficeDocument {
        val entries = readZipEntries(inputStream) { it == "content.xml" }
        val bytes = entries["content.xml"] ?: return OfficeDocument.ErrorDoc(fileName, "File ODP tidak valid.")
        val slides = mutableListOf<OfficeDocument.PresentationDoc.Slide>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        var texts = mutableListOf<String>()
        val cur = StringBuilder()
        var inP = false
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "page" -> texts = mutableListOf()
                    "p" -> { cur.clear(); inP = true }
                }
                XmlPullParser.TEXT -> if (inP) cur.append(parser.text ?: "")
                XmlPullParser.END_TAG -> when (parser.name) {
                    "p" -> {
                        inP = false
                        val t = cur.toString().trim()
                        if (t.isNotEmpty()) texts.add(t)
                    }
                    "page" -> {
                        val title = texts.firstOrNull() ?: "Slide ${slides.size + 1}"
                        val bullets = if (texts.size > 1) texts.drop(1) else emptyList()
                        slides.add(OfficeDocument.PresentationDoc.Slide(slides.size + 1, title, bullets))
                    }
                }
            }
            event = parser.next()
        }
        return OfficeDocument.PresentationDoc(fileName, slides)
    }

    private fun parseRtf(inputStream: InputStream, fileName: String): OfficeDocument {
        val raw = inputStream.bufferedReader(Charsets.UTF_8).readText().take(200_000)
        val cleaned = raw
            .replace(Regex("\\\\par\\b"), "\n")
            .replace(Regex("\\\\line\\b"), "\n")
            .replace(Regex("\\\\tab\\b"), "    ")
            .replace(Regex("\\\\'[0-9a-fA-F]{2}"), "")
            .replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), "")
            .replace("{", "")
            .replace("}", "")
            .trim()
        val paragraphs = cleaned.lines().filter { it.isNotBlank() }.map {
            OfficeDocument.TextDoc.Paragraph(it.trim())
        }
        return OfficeDocument.TextDoc(fileName, paragraphs.ifEmpty { listOf(OfficeDocument.TextDoc.Paragraph("(Dokumen RTF kosong)")) })
    }

    private fun parseLegacyBinaryReadable(inputStream: InputStream, fileName: String, format: String): OfficeDocument {
        val bytes = inputStream.readBytes().take(500_000).toByteArray()
        val sb = StringBuilder()
        var run = StringBuilder()
        for (b in bytes) {
            val ch = b.toInt() and 0xFF
            if (ch in 32..126 || ch == 10 || ch == 13 || ch == 9) {
                run.append(ch.toChar())
            } else {
                if (run.length >= 10) {
                    val text = run.toString().trim()
                    if (text.count { it.isLetterOrDigit() } >= 5) sb.append(text).append('\n')
                }
                run = StringBuilder()
            }
        }
        if (run.length >= 10) sb.append(run.toString().trim())
        val paragraphs = sb.toString().lines().filter { it.isNotBlank() }.take(300).map {
            OfficeDocument.TextDoc.Paragraph(it)
        }
        return if (paragraphs.isEmpty()) {
            OfficeDocument.ErrorDoc(fileName, "Format biner $format lama memerlukan konversi ke ${format}X untuk tampilan penuh.")
        } else {
            OfficeDocument.TextDoc(
                fileName,
                listOf(OfficeDocument.TextDoc.Paragraph("Pratinjau teks diekstrak dari format lama .$format", isHeading = true, isBold = true)) + paragraphs
            )
        }
    }

    private fun extractTextsByParagraph(bytes: ByteArray, paraTag: String, textTag: String): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        val current = StringBuilder()
        var inT = false
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    paraTag -> current.clear()
                    textTag -> inT = true
                }
                XmlPullParser.TEXT -> if (inT) current.append(parser.text ?: "")
                XmlPullParser.END_TAG -> when (parser.name) {
                    textTag -> inT = false
                    paraTag -> {
                        val txt = current.toString().trim()
                        if (txt.isNotEmpty()) list.add(txt)
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseDelimited(inputStream: InputStream, fileName: String, delimiters: List<Char>): OfficeDocument {
        val lines = inputStream.bufferedReader(Charsets.UTF_8).readLines().take(400)
        val rows = lines.filter { it.isNotBlank() }.map { line ->
            val delim = delimiters.firstOrNull { line.contains(it) } ?: delimiters.first()
            line.split(delim).map { it.trim().removeSurrounding("\"") }
        }
        return OfficeDocument.SpreadsheetDoc(fileName, listOf(fileName.substringAfterLast('.').uppercase()), 0, rows)
    }

    private fun parsePlainText(inputStream: InputStream, fileName: String): OfficeDocument {
        val text = inputStream.bufferedReader(Charsets.UTF_8).readText().take(250_000)
        val paragraphs = text.lines().map { line ->
            OfficeDocument.TextDoc.Paragraph(
                text = line,
                isHeading = line.startsWith("#"),
                isBold = line.startsWith("##")
            )
        }
        return OfficeDocument.TextDoc(fileName, paragraphs)
    }
}
