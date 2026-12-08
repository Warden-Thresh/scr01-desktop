# 数据推送与连接优化方案

> 目标：额度/Token 数据可靠地到达设备；设备与 Mac 的链路可自动择优、断线自愈；面板准确展示「已连接设备」「USB 共享」等连接状态。

## 1. 现状（2026-12-08 实测）

| 项 | 值 |
|---|---|
| USB 共享 | `sys.usb.config = rndis,adb`，`rndis0 = 192.168.138.58/24`，`TetheredState` |
| ADB | USB 可用，`adb devices` 正常 |
| WiFi 热点 | `swlan0 = 192.168.100.1/24`，`TetheredState` |
| 热点客户端 | 0（`/proc/net/arp` 仅见 USB 侧的 Mac：192.168.138.219） |
| 移动网络 | `rmnet0`，NR SA |

> 结论：USB 与热点可以同时共享；「无法连接 USB」是 gadget 状态丢失（重启/电话进程重启触发），重启后恢复，属可自愈问题。

## 2. 数据推送

### 2.1 通道优先级

| 优先级 | 通道 | 条件 | 说明 |
|---|---|---|---|
| P0 | **USB adb push** | `adb get-state == device` | 最可靠，不依赖 IP；断网也能推 |
| P1 | USB 网络 HTTP | `rndis0` 有 IP，Mac 与设备同网段 | 用 `http://192.168.138.58:PORT/usage` 拉取 |
| P2 | WiFi 热点 HTTP | Mac 连上 `swlan0`，设备为网关 | `http://192.168.100.1:PORT/usage` |
| P3 | ADB over WiFi | 手动 `adb tcpip 5555` 后 | 兜底，需要先有一次 USB 连接 |

Mac 侧 `sync_quota.py` 保持现在的行为（`adb push quota.json`），增加：
- **原子写**：先推 `quota.json.tmp`，设备端读取时只认完整文件；或推完 rename（adb 不支持远程 mv，改用 `adb shell mv`）。
- **元数据**：`schema`、`generatedAt`、`source`、可选 `sha256`。
- **失败重试**：指数退避（5s→15s→60s），连续失败只在下次 USB 重连时重试。

### 2.2 设备侧消费

App 已是「读 `files/quota.json` 优先、失败回退直连」，需补充：
- **TTL**：`generatedAt` 超过 15 分钟标「数据陈旧」（卡片置灰 + 时间标红）。
- **版本兼容**：`schema` 不匹配时忽略未知字段，不崩。
- **离线回退**：文件不存在且网络不可达时，保留上一次内存值并标「离线」。

### 2.3 调度

- Mac：launchd/cron 每 5 分钟跑一次 `sync_quota_loop.sh`；
- 触发式：`adb wait-for-device` 后立刻推一次（插上 USB 就更新）；
- 设备侧无需后台轮询，App 在前台时读取即可（省电）。

## 3. 连接优化

### 3.1 链路探测与自动择优

```text
每 30s：
  adb 在线? ──是──> USB 通道（P0）
        └─否─> rndis0 有 IP? ──是──> USB 网络（P1）
                    └─否─> 热点网段可达? ──是──> WiFi（P2）
                                └─否──> 标记「离线」，等待重连
```

实现：
- Mac 侧用 `adb get-state` + `ping -c1 <device-ip>` 组合探测；
- 设备侧用 `NetworkInterface.getByName("rndis0")?.isUp` 判断 USB 共享，`getByName("swlan0")` 判断热点；
- 断线检测：连续 3 次推送失败 → 卡片标「离线」，恢复后自动清除。

### 3.2 USB 共享状态丢失的自愈

根因：SCRoot / 电话进程重启后 `sys.usb.config` 可能回落为 `none`。

自愈手段（按侵入性排序）：
1. **重启设备**（最简单，已验证有效）；
2. root 后脚本：`su -c 'setprop sys.usb.config adb,rndis'` + `svc usb setFunctions rndis,adb`；
3. 监控脚本：Mac 侧检测 `adb devices` 为空持续 > 60s 时提示用户重启，或在 root 环境用 `adb shell` 定时校准。

### 3.3 备用通道

- **ADB over WiFi**：`adb tcpip 5555` + `adb connect <device-ip>:5555`，用于 USB 失败但热点可达时；
- **反向推送**：设备 HTTP 客户端轮询 Mac（`http://<mac-ip>:8787/usage`），作为设备侧主动拉取的兜底（之前否决过，保留为 P3）。

## 4. 面板指标补充

| 指标 | 数据源 | 刷新 | 备注 |
|---|---|---|---|
| **已连接设备数** | `/proc/net/arp` 过滤 `swlan0`（+`rndis0` 区分 USB） | 10s | SELinux 为 permissive，实测可读；严格模式需改用 tethering 统计 |
| **USB 共享状态** | `NetworkInterface.getByName("rndis0")?.isUp` | 10s | 显示「USB 共享中 / 未连接」 |
| **链路类型** | 上述两者 + `ConnectivityManager` 默认网络 | 10s | `USB / WiFi / 5G` |
| **推送新鲜度** | `quota.json.generatedAt` | 读文件时 | >15min 标陈旧 |
| 热点客户端明细 | ARP 的 IP/MAC | 30s | 可选，做「设备列表」页 |

## 5. 实施步骤

| 阶段 | 内容 | 估时 |
|---|---|---|
| S1 | Mac 侧推送加 schema/TTL/重试；`wait-for-device` 触发推送 | 0.5 天 |
| S2 | 设备侧读 TTL/离线态；状态磁贴加「USB 共享」「设备数」 | 0.5 天 |
| S3 | 链路探测 + 自动择优（Mac 侧） | 0.5 天 |
| S4 | ADB over WiFi 兜底 + 自愈脚本 | 0.5 天 |
| S5 | 面板「连接」详情页（客户端列表） | 1 天 |

## 6. 风险

1. `/proc/net/arp` 在 SELinux enforcing 的 ROM 上可能不可读，需要降级为只显示 USB 状态；
2. 热点客户端数来自 ARP，存在缓存/老化（默认 30s 条目过期），数量可能瞬时偏差；
3. `adb push` 原子性差，读取方需要容忍半截文件（用 `.tmp` + rename 或校验）；
4. ADB over WiFi 需要设备与 Mac 同网段，且重启后需重新 `tcpip`。
