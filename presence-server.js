#!/usr/bin/env node
/*
 * Presence server mandiri CCTV Soloraya (tanpa dependency).
 *
 * Dipakai APK untuk menampilkan "berapa pengguna yang sedang membuka aplikasi"
 * (chip hijau pojok kanan atas).
 *
 * Jalankan:  node presence-server.js        (PORT env, default 8791)
 * Endpoint:
 *   POST /api/presence/heartbeat  { "id": "<uuid-instalasi>" } -> { online }
 *   GET  /api/presence/count                               -> { online }
 *   GET  /api/health                                       -> { ok, online }
 *
 * Pengguna dianggap online bila heartbeat terakhir < 90 detik (APK mengirim
 * tiap 30 detik). Deploy di VPS/srv mana pun, lalu set
 * PresenceClient.HTTP_BASE_URL di APK ke URL dasar server ini
 * (mis. "https://presence.contoh.id") dan rebuild APK.
 * Bila HTTP_BASE_URL kosong, APK memakai mode peer MQTT publik sebagai cadangan.
 */
const http = require('http');

const PORT = Number(process.env.PORT) || 8791;
const WINDOW_MS = 90_000;
const seen = new Map(); // installId -> terakhir terlihat (ms)

function onlineCount() {
  const now = Date.now();
  for (const [id, t] of seen) {
    if (now - t > WINDOW_MS) seen.delete(id);
  }
  return seen.size;
}

function sendJson(res, obj, code = 200) {
  const body = JSON.stringify(obj);
  res.writeHead(code, {
    'Content-Type': 'application/json; charset=utf-8',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET,POST,OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type',
  });
  res.end(body);
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://' + (req.headers.host || 'localhost'));
  const p = url.pathname;

  if (req.method === 'OPTIONS') {
    sendJson(res, {});
    return;
  }
  if (p === '/api/health') {
    sendJson(res, { ok: true, online: onlineCount(), uptime: Math.round(process.uptime()) });
    return;
  }
  if (p === '/api/presence/count' && req.method === 'GET') {
    sendJson(res, { online: onlineCount() });
    return;
  }
  if (p === '/api/presence/heartbeat' && req.method === 'POST') {
    let body = '';
    req.on('data', (chunk) => {
      body += chunk;
      if (body.length > 2048) req.destroy();
    });
    req.on('end', () => {
      try {
        const j = JSON.parse(body || '{}');
        const id = String(j.id || '').slice(0, 80);
        if (id) seen.set(id, Date.now());
      } catch (e) { /* abaikan body rusak */ }
      sendJson(res, { online: onlineCount() });
    });
    return;
  }
  sendJson(res, { error: 'tidak ditemukan' }, 404);
});

server.listen(PORT, () => {
  console.log('CCTV Soloraya presence di http://localhost:' + PORT);
});
