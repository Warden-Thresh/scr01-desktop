# Contributing

感谢愿意一起折腾 SCR01。

## 开发环境

- JDK 17
- Android SDK 34（`platforms;android-34`、`build-tools;34.0.0`）
- 设备：SCR01（SM-H412J），Android 11

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 代码约定

- Kotlin + Compose，单 Activity + 无第三方 UI 库；新增依赖请在 PR 说明理由与体积影响。
- 数据层保持「纯函数 + 可注入 Context」，方便在设备外测试。
- UI 尺寸沿用现有 1480×720 设计坐标，单位统一用 `dp/sp`，不要在代码里写像素。
- 提交信息用 `feat:` / `fix:` / `docs:` / `chore:` 前缀。

## PR

1. Fork 后从 `main` 拉分支。
2. 说明「设备型号 / 固件 / 验证方式」，附截图。
3. 涉及额度接口的改动，请说明数据来源与失败时的降级表现。

## 安全

- 不要在仓库里提交 API Key、`config.json`、`quota.json` 或任何设备凭证。
- 截图请避免暴露手机号、公网 IP 等个人信息。
