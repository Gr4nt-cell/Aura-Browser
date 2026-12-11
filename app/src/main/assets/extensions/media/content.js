"use strict";
// Finds <video>/<audio> sources and EME (DRM) use on the page and reports them to Aura through a
// native port. Also reads blob: media on request, in chunks, so the app can save it.
(() => {
  if (window.__auraMedia) return;
  window.__auraMedia = true;

  let port = null;
  const seen = new Set();
  const acks = new Map();
  let drmSent = false;

  function connect() {
    if (port) return port;
    try {
      port = browser.runtime.connectNative("aura");
      port.onMessage.addListener(onNative);
      port.onDisconnect.addListener(() => { port = null; });
    } catch (e) {
      port = null;
    }
    return port;
  }

  function send(msg) {
    const p = connect();
    if (!p) return;
    try { p.postMessage(msg); } catch (e) { port = null; }
  }

  function kindOf(url, mime, isVideo) {
    const u = url.toLowerCase();
    if (u.startsWith("blob:")) return "blob";
    if (u.startsWith("data:")) return "data";
    if (/\.m3u8(\?|#|$)/.test(u) || (mime || "").includes("mpegurl")) return "hls";
    if (/\.mpd(\?|#|$)/.test(u)) return "dash";
    return isVideo ? "video" : "audio";
  }

  function report(url, mime, kind, size) {
    if (!url || seen.has(url)) return;
    if (!/^(https?|blob|data):/i.test(url)) return;
    if (kind === "data" && url.length > 20 * 1024 * 1024) return;
    seen.add(url);
    send({
      type: "media",
      url,
      mime: mime || "",
      kind,
      size: typeof size === "number" ? size : -1,
      title: (document.title || "").slice(0, 200),
      top: window === window.top,
    });
  }

  function reportDrm(keySystem) {
    if (drmSent) return;
    drmSent = true;
    send({ type: "drm", keySystem: keySystem || "" });
  }

  function scan() {
    for (const el of document.querySelectorAll("video, audio")) {
      const isVideo = el.tagName === "VIDEO";
      const urls = new Set([el.currentSrc, el.getAttribute("src") && el.src]);
      for (const s of el.querySelectorAll("source")) {
        if (s.src) urls.add(s.src);
      }
      for (const u of urls) {
        if (!u) continue;
        const typeAttr = (el.querySelector(`source[src="${CSS.escape(u)}"]`) || {}).type || "";
        report(u, typeAttr, kindOf(u, typeAttr, isVideo), -1);
      }
      try {
        if (el.mediaKeys) reportDrm("");
      } catch (e) {}
    }
  }

  let timer = 0;
  function scanSoon() {
    if (timer) return;
    timer = setTimeout(() => { timer = 0; scan(); }, 400);
  }

  // DRM: any media element asking for keys means the page uses EME.
  document.addEventListener("encrypted", () => reportDrm(""), true);
  for (const ev of ["loadedmetadata", "play", "loadstart"]) document.addEventListener(ev, scanSoon, true);
  document.addEventListener("DOMContentLoaded", scanSoon);
  try {
    new MutationObserver(scanSoon).observe(document.documentElement || document, { childList: true, subtree: true });
  } catch (e) {}

  // Streams seen by the background script (only the top frame relays them).
  browser.runtime.onMessage.addListener((msg) => {
    if (msg && msg.type === "media" && window === window.top) report(msg.url, msg.mime, msg.kind, msg.size);
  });

  function toBase64(bytes) {
    let s = "";
    const step = 0x8000;
    for (let i = 0; i < bytes.length; i += step) s += String.fromCharCode.apply(null, bytes.subarray(i, i + step));
    return btoa(s);
  }

  function waitAck(req) {
    return new Promise((resolve) => acks.set(req, resolve));
  }

  async function grab(req, url) {
    const doFetch = typeof content !== "undefined" && content.fetch ? content.fetch : fetch;
    let blob;
    try {
      const resp = await doFetch(url);
      blob = await resp.blob();
    } catch (e) {
      send({ type: "chunk", req, error: "notfound" });
      return;
    }
    const total = blob.size;
    const step = 512 * 1024;
    for (let off = 0; off < total; off += step) {
      const buf = new Uint8Array(await blob.slice(off, off + step).arrayBuffer());
      const acked = waitAck(req);
      send({ type: "chunk", req, data: toBase64(buf), size: total, mime: blob.type || "" });
      await acked;
    }
    send({ type: "chunk", req, done: true, size: total, mime: blob.type || "" });
  }

  function onNative(msg) {
    if (!msg) return;
    if (msg.type === "grab" && seen.has(msg.url)) grab(msg.req, msg.url);
    else if (msg.type === "grab") send({ type: "chunk", req: msg.req, error: "notfound" });
    else if (msg.type === "ack") {
      const r = acks.get(msg.req);
      if (r) { acks.delete(msg.req); r(); }
    }
  }

  // The top frame always connects so the app can ask it for blobs.
  if (window === window.top) connect();
})();
