"use strict";
// Aura Browser page script, injected at document start in every frame.
// 1. Shields: element hiding (site rules at once, generic class/id rules as they appear).
// 2. Media: finds <video>/<audio> sources and DRM (EME) use, and reads blob: media on request.
(() => {
  if (window.__aura) return;
  window.__aura = true;
  const B = window.AuraBridge;
  if (!B) return;
  const isTop = window === window.top;

  // ---- Shields -----------------------------------------------------------------------------
  let style = null;
  function root() { return document.head || document.documentElement; }
  function addCss(css) {
    if (!css) return;
    if (!style) {
      style = document.createElement("style");
      style.setAttribute("data-aura", "");
    }
    style.appendChild(document.createTextNode(css));
    const r = root();
    if (r && !style.isConnected) r.appendChild(style);
  }

  let shields = false;
  try {
    const css = B.css(location.href);
    shields = B.shieldsOn(location.href);
    addCss(css);
  } catch (e) {}

  const seen = new Set();
  let pending = [];
  let timer = 0;
  function note(el) {
    if (el.id) {
      const k = "#" + el.id;
      if (!seen.has(k)) { seen.add(k); pending.push(k); }
    }
    const cl = el.classList;
    if (cl) for (const c of cl) {
      const k = "." + c;
      if (!seen.has(k)) { seen.add(k); pending.push(k); }
    }
  }
  function flush() {
    timer = 0;
    if (!pending.length) return;
    const keys = pending;
    pending = [];
    try { addCss(B.generic(location.href, JSON.stringify(keys))); } catch (e) {}
  }
  function schedule(ms) { if (pending.length && !timer) timer = setTimeout(flush, ms); }
  function scanTree(n) {
    if (!n || n.nodeType !== 1) return;
    note(n);
    for (const el of n.querySelectorAll("[id],[class]")) note(el);
  }

  // ---- Media -------------------------------------------------------------------------------
  const reported = new Set();
  let drmSent = false;
  function kindOf(url, mime, isVideo) {
    const u = url.toLowerCase();
    if (u.startsWith("blob:")) return "blob";
    if (u.startsWith("data:")) return "data";
    if (/\.m3u8(\?|#|$)/.test(u) || (mime || "").includes("mpegurl")) return "hls";
    if (/\.mpd(\?|#|$)/.test(u)) return "dash";
    return isVideo ? "video" : "audio";
  }
  function report(url, mime, kind) {
    if (!url || reported.has(url) || !/^(https?|blob|data):/i.test(url)) return;
    if (kind === "data" && url.length > 20 * 1024 * 1024) return;
    reported.add(url);
    try {
      B.media(JSON.stringify({ url, mime: mime || "", kind, size: -1, title: (document.title || "").slice(0, 200) }));
    } catch (e) {}
  }
  function drm() {
    if (drmSent) return;
    drmSent = true;
    try { B.drm(); } catch (e) {}
  }
  function scanMedia() {
    for (const el of document.querySelectorAll("video, audio")) {
      const isVideo = el.tagName === "VIDEO";
      const urls = new Set([el.currentSrc, el.getAttribute("src") ? el.src : ""]);
      for (const s of el.querySelectorAll("source")) if (s.src) urls.add(s.src);
      for (const u of urls) {
        if (!u) continue;
        const src = el.querySelector("source[src]");
        report(u, src && src.src === u ? src.type : "", kindOf(u, "", isVideo));
      }
      try { if (el.mediaKeys) drm(); } catch (e) {}
    }
  }
  let mediaTimer = 0;
  function scanMediaSoon() {
    if (mediaTimer) return;
    mediaTimer = setTimeout(() => { mediaTimer = 0; scanMedia(); }, 400);
  }
  try {
    const rmksa = navigator.requestMediaKeySystemAccess;
    if (rmksa) {
      navigator.requestMediaKeySystemAccess = function () {
        drm();
        return rmksa.apply(this, arguments);
      };
    }
  } catch (e) {}
  document.addEventListener("encrypted", drm, true);
  for (const ev of ["loadedmetadata", "play", "loadstart"]) document.addEventListener(ev, scanMediaSoon, true);

  // ---- Observers ---------------------------------------------------------------------------
  function observe() {
    const target = document.documentElement;
    if (!target) return false;
    new MutationObserver((muts) => {
      let media = false;
      for (const m of muts) {
        if (m.type === "attributes") { if (shields) note(m.target); continue; }
        for (const n of m.addedNodes) {
          if (n.nodeType !== 1) continue;
          if (shields) scanTree(n);
          if (!media && (n.tagName === "VIDEO" || n.tagName === "AUDIO" || n.tagName === "SOURCE" || n.querySelector && n.querySelector("video,audio"))) media = true;
        }
      }
      if (shields) schedule(100);
      if (media) scanMediaSoon();
    }).observe(target, { childList: true, subtree: true, attributes: shields, attributeFilter: shields ? ["class", "id"] : undefined });
    return true;
  }
  if (!observe()) document.addEventListener("readystatechange", observe, { once: true });
  document.addEventListener("DOMContentLoaded", () => {
    if (style && !style.isConnected && root()) root().appendChild(style);
    if (shields) { scanTree(document.documentElement); flush(); }
    scanMediaSoon();
  });

  // ---- Blob reading (asked by the app) -----------------------------------------------------
  const acks = new Map();
  function toBase64(bytes) {
    let s = "";
    const step = 0x8000;
    for (let i = 0; i < bytes.length; i += step) s += String.fromCharCode.apply(null, bytes.subarray(i, i + step));
    return btoa(s);
  }
  window.__auraAck = (req) => { const r = acks.get(req); if (r) { acks.delete(req); r(); } };
  window.__auraGrab = async (req, url) => {
    let blob;
    try {
      blob = await (await fetch(url)).blob();
    } catch (e) {
      B.chunk(JSON.stringify({ req, error: "notfound" }));
      return;
    }
    const total = blob.size;
    const step = 512 * 1024;
    for (let off = 0; off < total; off += step) {
      const buf = new Uint8Array(await blob.slice(off, off + step).arrayBuffer());
      const acked = new Promise((resolve) => acks.set(req, resolve));
      B.chunk(JSON.stringify({ req, data: toBase64(buf), size: total, mime: blob.type || "" }));
      await acked;
    }
    B.chunk(JSON.stringify({ req, done: true, size: total, mime: blob.type || "" }));
  };
  void isTop;
})();
