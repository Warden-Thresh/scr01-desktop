# SCR01 Desktop

![Android CI](https://github.com/Warden-Thresh/scr01-desktop/actions/workflows/android.yml/badge.svg)

为 **Samsung Galaxy 5G Mobile Wi-Fi（SCR01 / SM-H412J）** 写的自定义桌面与锁屏。用 Kotlin + Jetpack Compose 重做原本的 MiFi 首页，把「流量、网速、AI 额度、Token 用量」放在一屏，并接管 HOME 与锁屏。

> 只针对自己的设备折腾：SCR01 是 Android 11（API 30）、720×1480、2.4GB RAM 的随身路由。原生首页 `MHSHome` 是系统签名 priv-app，不能替换，只能共存——本项目就是「接管 HOME + 复刻数据卡片」的那条路线。

## 截图

| 主桌面 | 锁屏 |
|---|---|
| ![home](docs/screenshots/home.png) | ![lock](docs/screenshots/lock.png) |

应用抽屉（主桌面上滑）：

![drawer](docs/screenshots/drawer.png)

## 功能

- **数据使用**：本月 / 近 3 天双环，显示已用、剩余、超额倍数；数据源与原生首页一致（`Settings.System.mhs_data_usage_*` + `NetworkStatsManager`，rx+tx）。
- **实时网速**：`TrafficStats` 1 秒采样，上下行 + 60 秒波形，仅前台运行。
- **AI 额度**：DeepSeek 余额（低于阈值变色）、Codex 5h/周双进度条 + 重置倒计时 + 重置权益次数。
- **Token 用量**：今日/累计/本月/近 7 日柱状图，数据来自 [TokenTracker](https://github.com/xiufengsun/TokenTracker) 的本地聚合。
- **锁屏**：大时钟、农历 + 节气/节日、流量与 Token 图表、大日历、上滑解锁；亮屏由前台服务拉起。
- **右栏实时状态**：信号等级、延迟（TCP 探测）、电池、可用内存。
- **应用抽屉**：主桌面**上滑**打开，7 列图标，点击启动任意应用；右上角可手动锁屏。
- **锁屏**：亮屏自动拉起（前台服务 + 开机自启），也可从应用抽屉点「锁屏」手动进入。

## 技术栈

| 项 | 版本 |
|---|---|
| Kotlin | 2.5.0 |
| Compose BOM | 2026.06.01（Material 3） |
| AGP / Gradle | 9.5.3 / 9.9.3 |
| compileSdk / minSdk / targetSdk | 36 / 30 / 30 |
| JDK | 21 |

数据层是普通 Kotlin + 协程：`UsageRepo`（流量）、`QuotaRepo`（额度，优先读 Mac 推送的 `quota.json`）、`SpeedMeter`（网速）、`Lunar`（农历）、`History`（每日快照）。

## 构建

```bash
# 需要 JDK 21 与 Android SDK 36
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

也可以直接下载 Releases 里的 APK。

## 安装与授权

```bash
adb install -r app-debug.apk

# 流量统计（NetworkStatsManager 需要「使用情况访问」）
adb shell appops set com.scr01.desktop GET_USAGE_STATS allow
# 锁屏服务后台拉起 Activity 需要悬浮窗豁免
adb shell appops set com.scr01.desktop SYSTEM_ALERT_WINDOW allow

# 设为默认桌面
adb shell cmd package set-home-activity com.scr01.desktop/.HomeActivity

# 锁屏服务（亮屏时拉起自定义锁屏）
adb shell am start-foreground-service -n com.scr01.desktop/.LockService
```

回滚：`adb shell cmd package set-home-activity com.samsung.android.mhshome/.MainActivity`。

## 锁屏服务

亮屏自动拉起自定义锁屏依赖一个前台服务：

```bash
adb shell am start-foreground-service -n com.scr01.desktop/.LockService
# 建议加入电池优化白名单，避免被休眠杀掉
adb shell dumpsys deviceidle whitelist +com.scr01.desktop
```

已注册 `BOOT_COMPLETED` 接收器，开机会自动启动。若某次没有自动弹出，可从应用抽屉点「锁屏」手动进入。

## 短信功能（已在本机验证，需 root）

SCR01 出厂把 `config_sms_capable` 置为 false，短信角色因此不存在，装任何短信 App 都无法收发。恢复短信需要 root（SCRoot / KernelSU），再刷入社区模块：

- [27Aaron/SCR01-SMS-Receive](https://github.com/27Aaron/SCR01-SMS-Receive)：KernelSU 模块，通过主题 overlay 打开短信能力、安装 Fossify Messages、引导 SMS 角色、配置 IMS APN
- [bestoko/SCR01_SMS_Enable](https://github.com/bestoko/SCR01_SMS_Enable)：同类实现，附带 APN 数据与探针工具

```bash
# 前提：SCRoot 提权成功、ksud 可用
adb push SCR01-SMS-Receive-v0.1.2.zip /data/local/tmp/
adb shell "su -c 'ksud module install /data/local/tmp/SCR01-SMS-Receive-v0.1.2.zip'"
adb reboot   # 重启后等 2-3 分钟，看 /data/adb/scr01_sms_receive_state/run.log 出现 Active
```

> 本项目本身不含 root 组件，也不会自动改系统分区；短信属于设备级改造，风险与保修自负。

实测（2026-12-08）：SCRoot v1.1.1 提权成功（临时 root，已开 Run at boot），模块 v0.1.2 安装后 `apply.sh` 激活，状态：

```text
Active: capability true, role=org.fossify.messages, phone pid=6073
```

状态栏出现短信图标，Fossify Messages 持有 SMS 角色；发送依赖 IMS 注册。

> 注意：SCRoot 的 root 是临时的，重启后需要等 2–3 分钟自动提权；模块的激活也依赖这一步。

## 额度 / Token 数据（可选）

设备网络到不了 `chatgpt.com`，所以额度由 Mac 侧拉取后经 USB 推给设备：

```bash
# 1) DeepSeek API Key（二选一：环境变量或配置文件）
export DEEPSEEK_API_KEY=sk-...
# 或写入 ~/.config/scr01/config.json: {"deepseekKey": "sk-..."}

# 2) 单次同步（Codex 读 ~/.codex/auth.json，TokenTracker 读 ~/.tokentracker/tracker/queue.jsonl）
python3 scripts/sync_quota.py

# 3) 每 5 分钟自动同步（USB 连接时）
./scripts/sync_quota_loop.sh
```

结果写到 `/sdcard/Android/data/com.scr01.desktop/files/quota.json`，App 启动/切前台时读取；没有这个文件时回退为设备直连。

> Codex 的 access_token 会过期，过期后重新运行 Codex CLI 刷新 `~/.codex/auth.json` 即可。

## 目录结构

```
app/src/main/java/com/scr01/desktop/
├── Home.kt        # 主桌面（Compose）
├── Lock.kt        # 锁屏（Compose）
├── LockService.kt # 亮屏拉起锁屏
├── Data.kt        # UsageRepo / QuotaRepo / SpeedMeter / Lunar / History
├── Theme.kt       # 配色与卡片容器
└── Brands.kt      # 品牌图标
scripts/           # Mac 侧额度同步
docs/              # 截图与设计文档
```

## 已知限制

- `MHSHome` 在前台时会吞掉 HOME 键，从原生页面返回桌面需要手势/悬浮球，或 root 后打补丁。
- Codex / DeepSeek 的用量接口部分为非官方端点，字段可能随官方改版变化。
- 锁屏依赖悬浮窗 + 前台服务；被省电策略杀掉时会回落到系统锁屏。
- 热点「已连接设备数」尚未接入（原生 UI 的 0/11 来自 MHS 内部计数）。

## Roadmap

- [ ] 右栏改为实时状态（信号 RSRP/SINR、设备数、电池、温度）
- [ ] 网络质量（延迟 / 抖动 / 丢包）
- [ ] 流量预测（预计月底用量、超限日）
- [ ] Token 每工具 / 每模型分布
- [ ] 锁屏与桌面共用同一套数据快照

## 免责与合规

- 仅用于**自己拥有**的设备。
- 本项目不包含、也不分发 Samsung 的系统 APK；root 方案（如 SCRoot）与本项目无关，风险自负。
- 图标：DeepSeek、OpenAI/Codex 的商标归各自所有者，此处仅用于标识数据来源。

## License

[MIT](LICENSE)
