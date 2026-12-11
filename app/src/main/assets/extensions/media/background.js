"use strict";
// Watches responses for streams (HLS, DASH) and media files, and tells the tab's content script,
// which passes them to the app. Segment requests and tiny files are ignored.
const HLS = /\.m3u8(\?|#|$)/i;
const DASH = /\.mpd(\?|#|$)/i;
const SEGMENT = /\.(ts|m4s|m4f|cmfv|cmfa|aac|vtt|webvtt|key)(\?|#|$)/i;
const MIN_FILE = 200 * 1024;

browser.webRequest.onHeadersReceived.addListener(
  (d) => {
    if (d.tabId < 0) return;
    const h = {};
    for (const x of d.responseHeaders || []) h[x.name.toLowerCase()] = x.value || "";
    const ct = (h["content-type"] || "").toLowerCase().split(";")[0].trim();
    let kind = null;
    if (HLS.test(d.url) || ct.includes("mpegurl")) kind = "hls";
    else if (DASH.test(d.url) || ct === "application/dash+xml") kind = "dash";
    else if (ct.startsWith("video/") || ct.startsWith("audio/") || d.type === "media") {
      if (SEGMENT.test(d.url) || ct === "video/mp2t" || ct === "video/iso.segment") return;
      kind = ct.startsWith("audio/") ? "audio" : "video";
    } else return;
    let size = -1;
    const cr = /\/(\d+)\s*$/.exec(h["content-range"] || "");
    if (cr) size = Number(cr[1]);
    else if (h["content-length"]) size = Number(h["content-length"]);
    if ((kind === "video" || kind === "audio") && size >= 0 && size < MIN_FILE) return;
    browser.tabs
      .sendMessage(d.tabId, { type: "media", url: d.url, mime: ct, kind, size }, { frameId: 0 })
      .catch(() => {});
  },
  { urls: ["<all_urls>"] },
  ["responseHeaders"]
);
