(function () {
  "use strict";

  const NATIVE_APP = "balibrowse";
  let nativePort = null;

  let config = {
    adBlockerEnabled: true,
    popupBlockerEnabled: true,
    adBlockLevel: "AGGRESSIVE",
    isDark: false,
    whitelist: new Set(),
    blockedDomains: new Set(),
    allowedDomains: new Set(),
    urlPatterns: [],
    cssSelectors: []
  };

  const CHALLENGE_HOSTS = new Set([
    "challenges.cloudflare.com",
    "turnstile.cloudflare.com",
    "hcaptcha.com",
    "assets.hcaptcha.com",
    "newassets.hcaptcha.com",
    "recaptcha.net",
    "arkoselabs.com",
    "funcaptcha.com"
  ]);

  const GOOGLE_AUTH_HOSTS = new Set([
    "accounts.google.com",
    "myaccount.google.com",
    "consent.google.com",
    "ogs.google.com",
    "gds.google.com",
    "accounts.youtube.com",
    "apis.google.com"
  ]);

  const GOOGLE_MEDIA_ALLOW = new Set([
    "googlevideo.com",
    "ytimg.com",
    "ggpht.com",
    "gstatic.com",
    "googleapis.com",
    "youtube.com",
    "youtu.be",
    "accounts.google.com",
    "myaccount.google.com",
    "consent.google.com",
    "ogs.google.com",
    "gds.google.com",
    "accounts.youtube.com",
    "googleusercontent.com"
  ]);

  const META_AUTH_ALLOW = new Set([
    "auth.meta.com",
    "accountscenter.facebook.com",
    "accountscenter.meta.com",
    "facebook.com",
    "fbcdn.net",
    "fbsbx.com",
    "meta.com",
    "connect.facebook.net"
  ]);

  const STATIC_EXT = new Set([
    "js", "mjs", "css", "woff", "woff2", "ttf", "otf", "eot",
    "svg", "svgz", "png", "jpg", "jpeg", "gif", "webp", "ico",
    "bmp", "avif", "json", "xml", "html", "htm"
  ]);

  const MEDIA_EXT_RE = /\.(m3u8|mpd|mp4|webm|mkv|mov|avi|flv|m4v|3gp|mp3|m4a|aac|ogg|flac|wav|opus)(?:$|[?#&])/i;

  function extractHost(url) {
    if (!url) return "";
    const idx = url.indexOf("://");
    const start = idx >= 0 ? idx + 3 : 0;
    let end = url.length;
    for (let i = start; i < url.length; i++) {
      const c = url[i];
      if (c === "/" || c === "?" || c === "#" || c === ":") {
        end = i;
        break;
      }
    }
    if (end <= start) return "";
    let host = url.substring(start, end).toLowerCase();
    const at = host.lastIndexOf("@");
    if (at >= 0) host = host.substring(at + 1);
    if (host.startsWith("www.")) host = host.substring(4);
    return host;
  }

  function matchesDomainSet(host, set) {
    if (!host || !set || set.size === 0) return false;
    if (set.has(host)) return true;
    let dot = host.indexOf(".");
    while (dot !== -1 && dot + 1 < host.length) {
      if (set.has(host.substring(dot + 1))) return true;
      dot = host.indexOf(".", dot + 1);
    }
    return false;
  }

  function isYouTubeHost(host) {
    return host === "youtube.com" || host.endsWith(".youtube.com") || host === "youtu.be";
  }

  function isFacebookOrMetaHost(host) {
    return (
      host === "facebook.com" ||
      host.endsWith(".facebook.com") ||
      host === "fb.com" ||
      host.endsWith(".fb.com") ||
      host === "meta.com" ||
      host.endsWith(".meta.com")
    );
  }

  function isGoogleAuthHost(host) {
    return GOOGLE_AUTH_HOSTS.has(host) || host.startsWith("accounts.google.");
  }

  function isChallenge(host, lower) {
    if (matchesDomainSet(host, CHALLENGE_HOSTS)) return true;
    return (
      lower.includes("/cdn-cgi/challenge-platform/") ||
      lower.includes("/cdn-cgi/scripts/") ||
      lower.includes("/cdn-cgi/rum") ||
      lower.includes("/cdn-cgi/l/chk_jschl") ||
      lower.includes("/turnstile/") ||
      lower.includes("/recaptcha/") ||
      lower.includes("__cf_chl_")
    );
  }

  function sendNative(msg) {
    try {
      if (nativePort) {
        nativePort.postMessage(msg);
      } else {
        browser.runtime.sendNativeMessage(NATIVE_APP, msg).catch(() => {});
      }
    } catch (e) {}
  }

  function connectNative() {
    try {
      nativePort = browser.runtime.connectNative(NATIVE_APP);
      nativePort.onMessage.addListener((msg) => handleNativeCommand(msg));
      nativePort.onDisconnect.addListener(() => {
        nativePort = null;
        setTimeout(connectNative, 1200);
      });
      sendNative({ type: "ready" });
    } catch (e) {
      nativePort = null;
    }
  }

  function handleNativeCommand(msg) {
    if (!msg || typeof msg !== "object") return;
    if (msg.type === "update_config") {
      config.adBlockerEnabled = !!msg.adBlockerEnabled;
      config.popupBlockerEnabled = !!msg.popupBlockerEnabled;
      config.adBlockLevel = msg.adBlockLevel || "AGGRESSIVE";
      config.isDark = !!msg.isDark;
      config.whitelist = new Set(Array.isArray(msg.whitelist) ? msg.whitelist : []);
      config.blockedDomains = new Set(Array.isArray(msg.blockedDomains) ? msg.blockedDomains : []);
      config.allowedDomains = new Set(Array.isArray(msg.allowedDomains) ? msg.allowedDomains : []);
      config.urlPatterns = Array.isArray(msg.urlPatterns) ? msg.urlPatterns : [];
      config.cssSelectors = Array.isArray(msg.cssSelectors) ? msg.cssSelectors : [];

      broadcastToTabs({
        type: "config",
        adBlockerEnabled: config.adBlockerEnabled,
        popupBlockerEnabled: config.popupBlockerEnabled,
        isDark: config.isDark,
        cssSelectors: config.cssSelectors
      });
    } else if (msg.type === "scan_media" || msg.type === "extract_reader") {
      browser.tabs.query({ active: true, currentWindow: true }).then((tabs) => {
        if (tabs && tabs.length > 0 && tabs[0].id != null) {
          browser.tabs.sendMessage(tabs[0].id, { type: msg.type }).catch(() => {});
        }
      }).catch(() => {});
    }
  }

  function broadcastToTabs(payload) {
    browser.tabs.query({}).then((tabs) => {
      for (const t of tabs) {
        if (t.id != null) {
          browser.tabs.sendMessage(t.id, payload).catch(() => {});
        }
      }
    }).catch(() => {});
  }

  browser.runtime.onMessage.addListener((msg, sender, sendResponse) => {
    if (!msg || typeof msg !== "object") return;
    if (msg.type === "get_config") {
      sendResponse({
        adBlockerEnabled: config.adBlockerEnabled,
        popupBlockerEnabled: config.popupBlockerEnabled,
        isDark: config.isDark,
        cssSelectors: config.cssSelectors
      });
      return true;
    }
    if (
      msg.type === "media_found" ||
      msg.type === "popup_blocked" ||
      msg.type === "reader_html" ||
      msg.type === "scan_done"
    ) {
      sendNative(msg);
    }
  });

  // Real blocking webRequest filter for AdBlocker + URL-based Video Grabber sniffing
  browser.webRequest.onBeforeRequest.addListener(
    (details) => {
      const reqUrl = details.url || "";
      if (!reqUrl.startsWith("http://") && !reqUrl.startsWith("https://")) return {};
      const lower = reqUrl.toLowerCase();
      const host = extractHost(lower);
      const pageUrl = details.documentUrl || details.originUrl || "";
      const pageHost = extractHost(pageUrl);

      if (details.type === "main_frame") return {};
      if (isChallenge(host, lower)) return {};

      const isYT = isYouTubeHost(pageHost);
      const isFB = isFacebookOrMetaHost(pageHost);
      const isGAuth = isGoogleAuthHost(pageHost) || isGoogleAuthHost(host);

      // Exempt user-whitelisted sites
      if (pageHost && matchesDomainSet(pageHost, config.whitelist)) {
        maybeReportMedia(lower, reqUrl, pageUrl, details.type);
        return {};
      }

      // Never break Google/YouTube/Meta/Facebook login or OAuth scripts
      if (isGAuth && !lower.includes("/pagead/") && !lower.includes("/api/stats/ads")) {
        return {};
      }
      if ((isFB || isYT) && matchesDomainSet(host, META_AUTH_ALLOW)) {
        return {};
      }
      if (isYT && matchesDomainSet(host, GOOGLE_MEDIA_ALLOW)) {
        if (!lower.includes("/pagead/") && !lower.includes("/api/stats/ads") && !lower.includes("/ptracking")) {
          return {};
        }
      }

      // AdBlocker decision
      if (config.adBlockerEnabled) {
        if (!matchesDomainSet(host, config.allowedDomains)) {
          let block = matchesDomainSet(host, config.blockedDomains);
          if (!block && !isGAuth) {
            for (let i = 0; i < config.urlPatterns.length; i++) {
              const p = config.urlPatterns[i];
              if (p && lower.includes(p)) {
                block = true;
                break;
              }
            }
          }
          if (block) {
            sendNative({ type: "ad_blocked", host: host, url: reqUrl });
            return { cancel: true };
          }
        }
      }

      // Video Grabber network capture (skip YouTube so MSE playback stays untouched)
      if (!isYT && !isGAuth) {
        maybeReportMedia(lower, reqUrl, pageUrl, details.type);
      }

      return {};
    },
    { urls: ["<all_urls>"] },
    ["blocking"]
  );

  // Content-Type header inspection to catch extension-less / obfuscated HLS, DASH, and MP4 streams
  browser.webRequest.onHeadersReceived.addListener(
    (details) => {
      if (details.type === "main_frame" || !details.responseHeaders) return {};
      const reqUrl = details.url || "";
      if (!reqUrl.startsWith("http")) return {};
      const pageUrl = details.documentUrl || details.originUrl || "";
      const pageHost = extractHost(pageUrl);
      if (isYouTubeHost(pageHost) || isGoogleAuthHost(pageHost)) return {};

      let ct = "";
      let cl = 0;
      for (const h of details.responseHeaders) {
        const name = (h.name || "").toLowerCase();
        if (name === "content-type") ct = (h.value || "").toLowerCase();
        else if (name === "content-length") cl = parseInt(h.value || "0", 10) || 0;
      }

      const isStream =
        ct.includes("application/vnd.apple.mpegurl") ||
        ct.includes("application/x-mpegurl") ||
        ct.includes("audio/mpegurl") ||
        ct.includes("application/dash+xml");
      const isVideo = ct.startsWith("video/") && !ct.includes("video/mp2t");
      if (isStream || (isVideo && (cl === 0 || cl > 262144))) {
        const lower = reqUrl.toLowerCase();
        if (!lower.includes(".ts?") && !lower.endsWith(".ts") && !lower.includes(".m4s")) {
          sendNative({
            type: "media_found",
            url: reqUrl,
            pageUrl: pageUrl,
            title: "",
            res: "",
            w: 0,
            h: 0,
            mime: ct,
            size: cl
          });
        }
      }
      return {};
    },
    { urls: ["<all_urls>"] },
    ["responseHeaders"]
  );

  function maybeReportMedia(lower, rawUrl, pageUrl, reqType) {
    if (reqType === "image" || reqType === "stylesheet" || reqType === "font" || reqType === "script") return;
    if (lower.includes(".ts?") || lower.endsWith(".ts") || lower.includes(".m4s") || lower.includes("init.mp4")) return;
    const q = lower.indexOf("?");
    const path = q >= 0 ? lower.substring(0, q) : lower;
    const dot = path.lastIndexOf(".");
    const ext = dot >= 0 && path.length - dot <= 6 ? path.substring(dot + 1) : "";
    if (STATIC_EXT.has(ext)) return;

    if (
      MEDIA_EXT_RE.test(lower) ||
      lower.includes("/playlist.m3u8") ||
      lower.includes("/master.m3u8") ||
      lower.includes("/manifest.mpd") ||
      reqType === "media"
    ) {
      sendNative({
        type: "media_found",
        url: rawUrl,
        pageUrl: pageUrl,
        title: "",
        res: "",
        w: 0,
        h: 0
      });
    }
  }

  connectNative();
})();
