(function () {
  "use strict";

  let cfg = {
    adBlockerEnabled: true,
    popupBlockerEnabled: true,
    isDark: false,
    cssSelectors: []
  };

  const host = (location.hostname || "").toLowerCase();
  const path = (location.pathname || "").toLowerCase();

  function isYouTube() {
    return host === "youtube.com" || host.endsWith(".youtube.com") || host === "youtu.be";
  }

  function isYouTubeMusic() {
    return host === "music.youtube.com";
  }

  function isFacebook() {
    return host === "facebook.com" || host.endsWith(".facebook.com") || host === "fb.com" || host.endsWith(".fb.com");
  }

  function isMetaAuth() {
    return host === "auth.meta.com" || host === "accountscenter.facebook.com" || host === "accountscenter.meta.com" || host.endsWith(".meta.com");
  }

  function isGoogleAuth() {
    return (
      host === "accounts.google.com" ||
      host.startsWith("accounts.google.") ||
      host === "myaccount.google.com" ||
      host === "consent.google.com" ||
      host === "ogs.google.com" ||
      host === "gds.google.com" ||
      host === "accounts.youtube.com"
    );
  }

  function isBenchmark() {
    return host.endsWith("browserbench.org") || host.endsWith("speedometer.app");
  }

  function isChallengePage() {
    return (
      host.includes("challenges.cloudflare.com") ||
      host.includes("hcaptcha.com") ||
      host.includes("recaptcha.net") ||
      path.includes("/cdn-cgi/")
    );
  }

  function isAuthPage() {
    if (isGoogleAuth() || isMetaAuth()) return true;
    if (host === "login.live.com" || host === "login.microsoftonline.com" || host === "appleid.apple.com") return true;
    if (isFacebook()) {
      return (
        path.includes("/login") ||
        path.startsWith("/reg") ||
        path.includes("/r.php") ||
        path.includes("/checkpoint") ||
        path.includes("/two_step_verification") ||
        path.includes("/twofactor") ||
        path.includes("/recover") ||
        path.includes("/device-based") ||
        path.includes("/dialog/oauth") ||
        path.includes("/privacy/consent") ||
        path.includes("/cookie/consent") ||
        path.includes("/confirmemail") ||
        path.includes("/reauth")
      );
    }
    if (isYouTube()) {
      return path.includes("/signin") || path.includes("/account") || path.includes("/logout") || path.includes("/consent");
    }
    return path.includes("/oauth") || path.includes("/servicelogin") || path.includes("/interactivelogin") || path.includes("/signinchooser");
  }

  function notifyNative(payload) {
    try {
      browser.runtime.sendMessage(payload).catch(() => {});
    } catch (e) {}
  }

  function applyCosmeticFilters() {
    const id = "__balibrowse_adblock_css";
    const existing = document.getElementById(id);
    if (!cfg.adBlockerEnabled || isYouTube() || isFacebook() || isAuthPage() || isChallengePage() || isBenchmark()) {
      if (existing) existing.remove();
      return;
    }
    if (!cfg.cssSelectors || cfg.cssSelectors.length === 0) return;
    // Satu aturan per selector: selector yang tidak valid tidak membatalkan yang lain
    const css = cfg.cssSelectors.map((s) => s + " { display:none!important; }").join("\n");
    if (!existing) {
      const style = document.createElement("style");
      style.id = id;
      style.textContent = css;
      (document.head || document.documentElement).appendChild(style);
    } else if (existing.textContent !== css) {
      existing.textContent = css;
    }
  }

  function applySmartDarkMode() {
    const id = "__balibrowse_dark_css";
    const existing = document.getElementById(id);
    if (!cfg.isDark || isYouTube() || isFacebook() || isAuthPage() || isChallengePage() || isBenchmark()) {
      if (existing) existing.remove();
      return;
    }
    if (existing) return;
    const s = document.createElement("style");
    s.id = id;
    s.textContent =
      "html { filter: invert(0.92) hue-rotate(180deg) !important; background: #121212 !important; } " +
      'img, video, picture, canvas, svg, [style*="background-image"] { filter: invert(1) hue-rotate(180deg) !important; }';
    (document.head || document.documentElement).appendChild(s);
  }

  function applyYouTubeMusicFit() {
    if (!isYouTubeMusic() || isAuthPage()) return;
    const id = "__balibrowse_ytm_fit";
    if (document.getElementById(id)) return;
    const s = document.createElement("style");
    s.id = id;
    s.textContent =
      "html, body { background: #030303 !important; overscroll-behavior-y: contain; } " +
      "ytmusic-app-layout { --ytmusic-nav-bar-height: 56px !important; } " +
      'ytmusic-mealbar-promo-renderer, tp-yt-paper-dialog.ytmusic-popup-container[aria-label*="app"] { display: none !important; }';
    (document.head || document.documentElement).appendChild(s);
  }

  function applyFacebookEnhancer() {
    const cssId = "__balibrowse_fb_ui_css";
    const stale = document.getElementById(cssId);
    const hasLoginInput = document.querySelector && document.querySelector('input[type="password"], form[action*="login"]');
    if (!isFacebook() || isAuthPage() || hasLoginInput) {
      if (stale) stale.remove();
      if (window.__balibrowse_fb_observer) {
        try { window.__balibrowse_fb_observer.disconnect(); } catch (e) {}
        window.__balibrowse_fb_observer = null;
      }
      return;
    }

    const isDark = !!cfg.isDark;
    const bg = isDark ? "#0F1115" : "#F0F2F5";
    const surface = isDark ? "#181B22" : "#FFFFFF";
    const text = isDark ? "#E4E6EB" : "#1C1E21";
    const textMuted = isDark ? "#9AA3B2" : "#65676B";
    const border = isDark ? "rgba(255,255,255,0.08)" : "rgba(15,23,42,0.08)";
    const shadow = isDark ? "0 2px 10px rgba(0,0,0,0.34)" : "0 2px 8px rgba(15,23,42,0.06)";

    const css =
      `:root { --fb-bg:${bg}; --fb-surface:${surface}; --fb-text:${text}; --fb-muted:${textMuted}; --fb-border:${border}; } ` +
      `html, body, #root, #viewport, #MRoot { background-color: var(--fb-bg) !important; color: var(--fb-text) !important; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif !important; } ` +
      `#objects_container, #MRoot, #m_newsfeed_stream, main, [role="main"] { max-width: 680px !important; margin-left: auto !important; margin-right: auto !important; } ` +
      `#header, [data-sigil="MTopBlueBarHeader"] { background-color: var(--fb-surface) !important; border-bottom: 1px solid var(--fb-border) !important; box-shadow: 0 1px 6px rgba(0,0,0,0.06) !important; } ` +
      `article, [role="article"], #m_newsfeed_stream > div > section > article, .story_body_container { background-color: var(--fb-surface) !important; color: var(--fb-text) !important; border-radius: 16px !important; border: 1px solid var(--fb-border) !important; box-shadow: ${shadow} !important; margin: 10px 8px !important; overflow: hidden; } ` +
      `article article, article .story_body_container { border: none !important; box-shadow: none !important; margin: 0 !important; border-radius: 0 !important; } ` +
      `article abbr, article [data-sigil="m-feed-voice-subtitle"] *, .fcg { color: var(--fb-muted) !important; } ` +
      `article img, article video, [role="article"] img, [role="article"] video { border-radius: 10px; } ` +
      `#m_app_upsell_banner, .mAppUpsellBanner, [data-testid="open_in_app_banner"], .openInAppBanner, .fb-app-banner { display: none !important; height: 0 !important; pointer-events: none !important; }`;

    if (!stale) {
      const style = document.createElement("style");
      style.id = cssId;
      style.textContent = css;
      (document.head || document.documentElement).appendChild(style);
    } else if (stale.textContent !== css) {
      stale.textContent = css;
    }
  }

  function applyPopupShield() {
    if (!cfg.popupBlockerEnabled || isYouTube() || isFacebook() || isAuthPage() || isChallengePage() || isBenchmark()) return;
    if (window.__balibrowse_popup_guard) return;
    window.__balibrowse_popup_guard = true;
    try {
      const script = document.createElement("script");
      script.textContent = `
        (function() {
          if (window.__bbPopupPatched) return;
          window.__bbPopupPatched = true;
          var origOpen = window.open;
          window.open = function(url, target, features) {
            var raw = String(url || '');
            var u = raw.toLowerCase();
            var safe =
              raw === '' || u === 'about:blank' ||
              /challenges\\.cloudflare\\.com|turnstile|hcaptcha\\.com|recaptcha\\.net|\\/cdn-cgi\\//.test(u) ||
              /accounts\\.google\\.|myaccount\\.google\\.|accounts\\.youtube\\.|consent\\.google\\.|facebook\\.com|auth\\.meta\\.com|accountscenter\\.|appleid\\.apple\\.com|login\\.live\\.com|login\\.microsoftonline\\.com|\\/oauth|\\/dialog\\/oauth|\\/signin|\\/login/.test(u);
            if (safe) return origOpen ? origOpen.call(window, url, target, features) : null;
            var isAd = /popads|popcash|propeller|adsterra|exoclick|clickadu|doubleclick|googlesyndication|onclickalgo|tsyndicate/.test(u);
            if (isAd || (features && /width=|height=|popup/i.test(String(features)))) {
              var absUrl = raw;
              try { if (raw) absUrl = new URL(raw, location.href).href; } catch (e) {}
              window.postMessage({ __bbType: 'popup_blocked', url: absUrl }, '*');
              return null;
            }
            return origOpen ? origOpen.call(window, url, target, features) : null;
          };
        })();
      `;
      (document.head || document.documentElement).appendChild(script);
      script.remove();
    } catch (e) {}
  }

  window.addEventListener("message", (ev) => {
    const d = ev.data;
    if (!d || typeof d !== "object") return;
    if (d.__bbType === "popup_blocked") {
      notifyNative({ type: "popup_blocked", url: d.url || "" });
    } else if (d.__bbType === "media_found" && d.url) {
      notifyNative({
        type: "media_found",
        url: d.url,
        pageUrl: location.href,
        title: document.title || "",
        res: d.res || "",
        w: d.w || 0,
        h: d.h || 0
      });
    }
  });

  function installMediaSnifferHook() {
    if (isYouTube() || isAuthPage() || isChallengePage() || isBenchmark()) return;
    if (window.__balibrowse_media_hook) return;
    window.__balibrowse_media_hook = true;
    try {
      const s = document.createElement("script");
      s.textContent = `
        (function() {
          if (window.__bbMediaHooked) return;
          window.__bbMediaHooked = true;
          var re = /\\.(m3u8|mpd|mp4|webm|mkv|mov)(?:$|[?#&])/i;
          function emit(u) {
            if (!u || typeof u !== 'string') return;
            var low = u.toLowerCase();
            if (low.startsWith('blob:') || low.startsWith('data:')) return;
            if (low.includes('.ts?') || low.endsWith('.ts') || low.includes('.m4s')) return;
            if (re.test(low) || low.includes('playlist.m3u8') || low.includes('master.m3u8')) {
              try {
                var abs = new URL(u, location.href).href;
                window.postMessage({ __bbType: 'media_found', url: abs }, '*');
              } catch (e) {}
            }
          }
          var origFetch = window.fetch;
          if (origFetch) {
            window.fetch = function(input) {
              try { emit(typeof input === 'string' ? input : (input && input.url)); } catch (e) {}
              return origFetch.apply(this, arguments);
            };
          }
          var origOpen = XMLHttpRequest.prototype.open;
          XMLHttpRequest.prototype.open = function(method, url) {
            try { emit(String(url || '')); } catch (e) {}
            return origOpen.apply(this, arguments);
          };
        })();
      `;
      (document.head || document.documentElement).appendChild(s);
      s.remove();
    } catch (e) {}
  }

  function scanPageMedia(reportDone) {
    if (isYouTube() || isAuthPage()) {
      if (reportDone) notifyNative({ type: "scan_done", count: 0 });
      return;
    }
    const found = new Set();
    const sendOne = (raw, w, h) => {
      if (!raw || raw.startsWith("blob:") || raw.startsWith("data:")) return;
      try {
        const abs = new URL(raw, location.href).href;
        if (found.has(abs)) return;
        found.add(abs);
        const res = h > 0 ? `${h}p` : "";
        notifyNative({
          type: "media_found",
          url: abs,
          pageUrl: location.href,
          title: document.title || "Video",
          res: res,
          w: w || 0,
          h: h || 0
        });
      } catch (e) {}
    };

    try {
      document.querySelectorAll("video").forEach((v) => {
        const src = v.currentSrc || v.src || v.getAttribute("src");
        sendOne(src, v.videoWidth || 0, v.videoHeight || 0);
        v.querySelectorAll("source").forEach((s) => sendOne(s.src || s.getAttribute("src"), v.videoWidth || 0, v.videoHeight || 0));
      });
      document.querySelectorAll("audio").forEach((a) => {
        sendOne(a.currentSrc || a.src, 0, 0);
        a.querySelectorAll("source").forEach((s) => sendOne(s.src, 0, 0));
      });
      const mediaRe = /\.(m3u8|mpd|mp4|webm|mkv|mov)(?:$|[?#&])/i;
      if (performance && performance.getEntriesByType) {
        performance.getEntriesByType("resource").forEach((r) => {
          const n = r.name || "";
          if (mediaRe.test(n) && !n.includes(".m4s") && !n.includes(".ts?") && !n.endsWith(".ts")) {
            sendOne(n, 0, 0);
          }
        });
      }
      document.querySelectorAll("script").forEach((sc) => {
        const txt = sc.textContent || "";
        if (txt.length > 0 && txt.length < 180000 && (txt.includes(".m3u8") || txt.includes(".mpd"))) {
          const matches = txt.match(/https?:\/\/[^"'\\\s<>]+?\.(?:m3u8|mpd)(?:\?[^"'\\\s<>]*)?/gi);
          if (matches) {
            matches.slice(0, 12).forEach((m) => sendOne(m, 0, 0));
          }
        }
      });
    } catch (e) {}

    if (reportDone) {
      notifyNative({ type: "scan_done", count: found.size });
    }
  }

  function extractReader() {
    try {
      const title = document.title || location.hostname;
      const root =
        document.querySelector("article") ||
        document.querySelector("main") ||
        document.querySelector('[role="main"]') ||
        document.body;
      const clone = root.cloneNode(true);
      clone.querySelectorAll("script, style, nav, header, footer, aside, iframe, noscript, .ads, .ad-container").forEach((el) => el.remove());
      const paragraphs = [];
      clone.querySelectorAll("h1, h2, h3, p, li, blockquote").forEach((el) => {
        const t = (el.innerText || "").trim();
        if (t.length > 18) paragraphs.push(t);
      });
      const text = paragraphs.length > 0 ? paragraphs.join("\n\n") : (clone.innerText || "").trim().slice(0, 25000);
      notifyNative({
        type: "reader_html",
        url: location.href,
        title: title,
        content: text.slice(0, 45000)
      });
    } catch (e) {
      notifyNative({ type: "reader_html", url: location.href, title: document.title || "", content: "" });
    }
  }

  function applyAll() {
    applyCosmeticFilters();
    applySmartDarkMode();
    applyYouTubeMusicFit();
    applyFacebookEnhancer();
    applyPopupShield();
    installMediaSnifferHook();
  }

  browser.runtime.onMessage.addListener((msg) => {
    if (!msg || typeof msg !== "object") return;
    if (msg.type === "config") {
      cfg = Object.assign({}, cfg, msg);
      applyAll();
    } else if (msg.type === "scan_media") {
      scanPageMedia(true);
    } else if (msg.type === "extract_reader") {
      extractReader();
    }
  });

  // Fetch initial config early and apply as DOM loads
  try {
    browser.runtime.sendMessage({ type: "get_config" }).then((res) => {
      if (res && typeof res === "object") {
        cfg = Object.assign({}, cfg, res);
      }
      applyAll();
    }).catch(() => applyAll());
  } catch (e) {
    applyAll();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => {
      applyAll();
      setTimeout(() => scanPageMedia(false), 1200);
    }, { once: true });
  } else {
    applyAll();
    setTimeout(() => scanPageMedia(false), 1200);
  }
})();
