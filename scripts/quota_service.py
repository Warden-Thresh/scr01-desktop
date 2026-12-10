#!/usr/bin/env python3
"""SCR01 额度服务：HTTP + UDP 发现（网络传输优先）。

GET /quota   返回额度与 Token 用量（schema scr01.quota.v2）
GET /health  心跳
UDP 9099     收到任意探测包后回复 {"role":"quota","ip":<本机在该网段的地址>,"port":8787}

数据来源与 sync_quota.py 相同：Codex wham/usage、DeepSeek balance、TokenTracker queue.jsonl。
"""
import json
import os
import socket
import threading
import time
import datetime as dt
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import sync_quota as base

PORT = int(os.environ.get("QUOTA_PORT", "8787"))
TOKEN = os.environ.get("QUOTA_TOKEN", "")
CACHE_TTL = 60
_cache = {"at": 0.0, "payload": None}
_last_good = {}
_lock = threading.Lock()


def build_payload():
    now = dt.datetime.now().astimezone()
    out = {"schema": "scr01.quota.v2", "generatedAt": now.isoformat(timespec="seconds"), "source": "mac"}
    try:
        cx = base.codex_usage()
        _last_good["codex"] = cx
        out["codex"] = cx
    except Exception:
        prev = _last_good.get("codex")
        out["codex"] = prev if prev else {"error": "Codex 暂不可用"}
    try:
        out["deepseek"] = base.deepseek_balance()
    except Exception as e:
        out["deepseek"] = {"error": str(e)[:40]}
    try:
        out["usage"] = base.token_usage()
    except Exception as e:
        out["usage"] = {"error": str(e)[:40]}
    return out


def payload_cached():
    with _lock:
        if _cache["payload"] is None or time.time() - _cache["at"] > CACHE_TTL:
            _cache["payload"] = build_payload()
            _cache["at"] = time.time()
        return _cache["payload"]


class Handler(BaseHTTPRequestHandler):
    def _send(self, obj, code=200):
        try:
            self._send_raw(obj, code)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def _send_raw(self, obj, code=200):
        body = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        path = self.path.split("?")[0]
        if TOKEN:
            got = self.headers.get("X-Scr01-Token", "")
            if got != TOKEN:
                self._send({"error": "unauthorized"}, 401)
                return
        if path == "/health":
            self._send({"ok": True, "service": "scr01-quota", "port": PORT})
        elif path in ("/quota", "/"):
            self._send(payload_cached())
        else:
            self._send({"error": "not found"}, 404)

    def log_message(self, fmt, *args):
        pass


def udp_responder():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    s.bind(("0.0.0.0", 9099))
    while True:
        try:
            data, addr = s.recvfrom(512)
            probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            probe.connect((addr[0], addr[1]))
            ip = probe.getsockname()[0]
            probe.close()
            reply = json.dumps({"role": "quota", "ip": ip, "port": PORT}).encode()
            s.sendto(reply, addr)
        except Exception:
            time.sleep(0.2)


def warmer():
    while True:
        try:
            payload_cached()
        except Exception:
            pass
        time.sleep(30)


def main():
    threading.Thread(target=udp_responder, daemon=True).start()
    threading.Thread(target=warmer, daemon=True).start()
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    print(f"quota service on http://0.0.0.0:{PORT}/quota  (token={'on' if TOKEN else 'off'})")
    srv.serve_forever()


if __name__ == "__main__":
    main()
