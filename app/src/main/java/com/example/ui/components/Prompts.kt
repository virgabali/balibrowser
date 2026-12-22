package com.example.ui.components

import android.app.AlertDialog
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ChoicePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.FilePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse

/** Dialog untuk elemen <select>. */
fun showChoicePrompt(context: Context, prompt: ChoicePrompt): GeckoResult<PromptResponse> {
    val result = GeckoResult<PromptResponse>()
    // Ratakan optgroup; judul grup dan pemisah tidak bisa dipilih
    fun flatten(list: Array<ChoicePrompt.Choice>): List<ChoicePrompt.Choice> =
        list.flatMap { c -> c.items?.let { flatten(it) } ?: listOf(c) }
    val items = flatten(prompt.choices).filter { !it.disabled && !it.separator }
    val labels = items.map { it.label as CharSequence }.toTypedArray()
    var answered = false
    val builder = AlertDialog.Builder(context)
    prompt.title?.let { builder.setTitle(it) }
    if (prompt.type == ChoicePrompt.Type.MULTIPLE) {
        val checked = BooleanArray(items.size) { items[it].selected }
        builder.setMultiChoiceItems(labels, checked) { _, i, on -> checked[i] = on }
        builder.setPositiveButton("OK") { _, _ ->
            answered = true
            val ids = items.filterIndexed { i, _ -> checked[i] }.map { it.id }.toTypedArray()
            result.complete(prompt.confirm(ids))
        }
        builder.setNegativeButton("Batal", null)
    } else {
        builder.setItems(labels) { _, i ->
            answered = true
            result.complete(prompt.confirm(items[i].id))
        }
    }
    builder.setOnDismissListener { if (!answered) result.complete(prompt.dismiss()) }
    builder.show()
    return result
}

// Salin ke cache karena GeckoView butuh file nyata, bukan content://
private fun copyToCache(context: Context, uri: Uri, index: Int): Uri? = runCatching {
    var name = "upload"
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) name = it.getString(0) ?: name
    }
    val dir = File(context.cacheDir, "uploads/${System.currentTimeMillis()}_$index").apply { mkdirs() }
    val file = File(dir, File(name).name)
    context.contentResolver.openInputStream(uri)!!.use { input ->
        file.outputStream().use { input.copyTo(it) }
    }
    Uri.fromFile(file)
}.getOrNull()

/** Pemilih file untuk <input type="file">. */
@Composable
fun rememberFilePrompt(): (FilePrompt) -> GeckoResult<PromptResponse> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pending = remember { mutableStateOf<Pair<FilePrompt, GeckoResult<PromptResponse>>?>(null) }

    fun finish(picked: List<Uri>) {
        val (prompt, result) = pending.value ?: return
        pending.value = null
        scope.launch {
            val files = withContext(Dispatchers.IO) {
                picked.mapIndexedNotNull { i, u -> copyToCache(context, u, i) }
            }
            result.complete(
                if (files.isEmpty()) prompt.dismiss()
                else if (prompt.type == FilePrompt.Type.MULTIPLE) prompt.confirm(context, files.toTypedArray())
                else prompt.confirm(context, files.first())
            )
        }
    }

    val single = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { finish(listOfNotNull(it)) }
    val multiple = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { finish(it) }

    return { prompt ->
        val result = GeckoResult<PromptResponse>()
        pending.value = prompt to result
        val requested = prompt.mimeTypes.orEmpty().toList()
        // Filter berupa ekstensi (mis. ".pdf") tidak didukung pemilih Android
        val types = if (requested.isNotEmpty() && requested.all { '/' in it }) requested.toTypedArray() else arrayOf("*/*")
        runCatching {
            when (prompt.type) {
                FilePrompt.Type.MULTIPLE -> multiple.launch(types)
                FilePrompt.Type.SINGLE -> single.launch(types)
                else -> finish(emptyList())
            }
        }.onFailure { finish(emptyList()) }
        result
    }
}
