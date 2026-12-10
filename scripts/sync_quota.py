#!/usr/bin/env python3
"""Mac 侧拉取 AI 额度并推送到 SCR01（USB/adb）。

DeepSeek Key 读取顺序：环境变量 DEEPSEEK_API_KEY -> ~/.config/scr01/config.json
-> scripts/scr01_config.json（后者已被 .gitignore 忽略）。

- Codex: 读 ~/.codex/auth.json 的 access_token + account_id，调 wham/usage
- DeepSeek: 读 config.json 里的 deepseekKey，调 /user/balance（没有就留空）
输出 quota.json -> adb push 到 App files 目录。
"""
import json, os, subprocess, sys, datetime as dt
import urllib.request

HOME = os.path.expanduser("~")
ADB = os.environ.get("ADB", "adb")
PKG = os.environ.get("PKG", "com.scr01.desktop")
DEST = f"/sdcard/Android/data/{PKG}/files/quota.json"
CFG = f"/sdcard/Android/data/{PKG}/files/config.json"


def http_json(url, headers):
    cmd = ["curl", "-sS", "--max-time", "25", "--retry", "2", "--retry-delay", "1",
           "--connect-timeout", "6", url]
    for k, v in headers.items():
        cmd += ["-H", f"{k}: {v}"]
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError(f"curl {r.returncode}: {r.stderr.strip()[:60]}")
    body = (r.stdout or "").strip()
    if not body:
        raise RuntimeError("empty response")
    return json.loads(body)


def codex_usage():
    path = os.path.join(HOME, ".codex", "auth.json")
    if not os.path.exists(path):
        return {"error": "no auth.json"}
    tokens = json.load(open(path))["tokens"]
    access = tokens.get("access_token", "")
    import base64
    payload = access.split(".")[1]
    payload += "=" * (-len(payload) % 4)
    claims = json.loads(base64.urlsafe_b64decode(payload))
    acc = claims.get("https://api.openai.com/auth", {}).get("chatgpt_account_id", "")
    data = http_json("https://chatgpt.com/backend-api/wham/usage", {
        "Authorization": "Bearer " + access,
        "ChatGPT-Account-Id": acc,
        "Accept": "application/json",
    })
    rl = data.get("rate_limit") or {}
    p = rl.get("primary_window") or {}
    s = rl.get("secondary_window") or {}
    rc = data.get("rate_limit_reset_credits") or {}
    return {
        "plan": data.get("plan_type", ""),
        "resetCredits": rc.get("available_count", 0),
        "primary": p.get("used_percent"),
        "primaryReset": p.get("reset_after_seconds"),
        "secondary": s.get("used_percent"),
        "secondaryReset": s.get("reset_after_seconds"),
        "error": None,
    }


def deepseek_balance():
    key = ""
    key = os.environ.get("DEEPSEEK_API_KEY", "")
    for cfg_local in [
        os.path.expanduser("~/.config/scr01/config.json"),
        os.path.join(os.path.dirname(os.path.abspath(__file__)), "scr01_config.json"),
    ]:
        if not key and os.path.exists(cfg_local):
            try:
                key = json.load(open(cfg_local)).get("deepseekKey", "")
            except Exception:
                pass
    if not key:
        return {"error": "未配置 Key"}
    data = http_json("https://api.deepseek.com/user/balance", {
        "Authorization": "Bearer " + key, "Accept": "application/json"
    })
    infos = data.get("balance_infos") or []
    if not infos:
        return {"error": "无余额数据"}
    b = infos[0]
    return {"balance": b.get("total_balance"), "currency": b.get("currency", "CNY"), "error": None}


def token_usage():
    """聚合 TokenTracker 的 queue.jsonl（同 source+model+hour 取最后一条）。"""
    import collections
    path = os.path.join(HOME, ".tokentracker", "tracker", "queue.jsonl")
    if not os.path.exists(path):
        return {"error": "no tokentracker data"}
    tz = dt.datetime.now().astimezone().tzinfo
    today = dt.datetime.now(tz).date()
    rows = {}
    for line in open(path, encoding="utf-8", errors="ignore"):
        line = line.strip()
        if not line:
            continue
        try:
            d = json.loads(line)
        except Exception:
            continue
        rows[(d.get("source"), d.get("model"), d.get("hour_start"))] = d
    buckets = {"today": 0, "week": 0, "month": 0, "total": 0}
    cost = 0.0
    daily = collections.defaultdict(int)
    for d in rows.values():
        try:
            day = dt.datetime.fromisoformat(d["hour_start"].replace("Z", "+00:00")).astimezone(tz).date()
        except Exception:
            continue
        toks = int(d.get("total_tokens") or 0)
        buckets["total"] += toks
        if (today - day).days < 30:
            buckets["month"] += toks
        if (today - day).days < 7:
            buckets["week"] += toks
        if day == today:
            buckets["today"] += toks
        cost += float(d.get("total_cost_usd") or 0)
        daily[day] += toks
    series = []
    for i in range(6, -1, -1):
        d = today - dt.timedelta(days=i)
        series.append(daily.get(d, 0))
    return {"today": buckets["today"], "week": buckets["week"], "month": buckets["month"],
            "total": buckets["total"], "cost": round(cost, 2), "daily": series,
            "source": "tokentracker"}


def main():
    out = {"generatedAt": dt.datetime.now().astimezone().isoformat(timespec="seconds")}
    try:
        out["usage"] = token_usage()
    except Exception as e:
        out["usage"] = {"error": str(e)[:40]}
    try:
        out["codex"] = codex_usage()
    except Exception as e:
        out["codex"] = {"error": str(e)[:40]}
    out["deepseek"] = deepseek_balance()
    tmp = "/tmp/scr01_quota.json"
    json.dump(out, open(tmp, "w"), ensure_ascii=False)
    subprocess.run([ADB, "push", tmp, DEST], check=False,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    print(json.dumps(out, ensure_ascii=False))


if __name__ == "__main__":
    main()
