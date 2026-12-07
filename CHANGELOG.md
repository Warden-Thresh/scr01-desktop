# Changelog

All notable changes to this project will be documented in this file.

## [0.1.0] - 2026-12-07

### Added
- Compose 主桌面：数据使用双环（本月/近 3 天，含剩余与超额提示）、实时网速 + 60s 波形。
- 额度卡：DeepSeek 余额（分级配色）、Codex 5h/周 双进度条与重置倒计时、重置权益次数。
- Token 用量卡：今日/累计/本月/近 7 日柱状图（数据来自 TokenTracker 聚合）。
- 锁屏：大时钟、农历 + 节气/节假日、流量与 Token 图表、大日历、上滑解锁。
- Mac 侧额度同步脚本 `scripts/sync_quota.py`（Codex wham/usage、DeepSeek balance、TokenTracker queue.jsonl）。
