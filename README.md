# FreePPS App

[English](docs/en/README.md) | **简体中文**

FreePPS 模块的配套 Android 应用。当前版本基于 UI v3 设计重构，把 PPS 开关从“手动点磁贴”扩展到“按时间、按 WiFi 地点自动切换”。

> **当前功能**：任务与地点使用本地 JSON 持久化；首次启动会先读取模块 `/data/adb/freepps` 下的任务/地点/设置并导入，之后每次修改都会通过模块 `control.sh apply-all` 同步；自动任务由 FreePPS 模块按 WiFi 事件和本地时间执行。未安装模块或 Root 不可用时，App 仍可编辑本地配置，但不会自动导出覆盖模块配置。

## 项目目标

- **自动化 PPS 开关**：支持定时、连接 WiFi、断开 WiFi 三类触发方式，可组合“时间 + 地点”条件。
- **用 WiFi 识别地点**：不申请定位权限，通过 SSID / BSSID 判断“在家 / 在公司”，降低后台耗电和权限门槛。
- **App 负责配置，模块负责执行**：App 只编辑并同步任务/地点/设置，实际调度、WiFi 事件匹配与 PPS 节点写入由 FreePPS 模块完成。
- **保持开源可复现**：继续使用 Apache-2.0 许可证，构建工具链和依赖版本全部写入仓库。

## 当前功能

- 底部导航：首页 / 任务 / 地点 / 设置
- 首页：PPS 状态卡、通知权限与 Root 权限检测、刷新、使用说明
- 任务：任务列表、启停开关、左滑删除、撤销
- 任务编辑：名称、定时 / 连接 WiFi / 断开 WiFi、星期、时间选择、地点选择、锁定 / 暂停 PPS
- 地点：当前 WiFi、SSID / BSSID 展示、地点列表、新增/编辑/删除地点
- 设置：主题模式（跟随系统 / 浅色 / 深色）、出差模式、状态通知、权限状态、模块日志、版本与开源地址
- 配置同步：首次启动导入模块配置；修改后串行导出，保留模块已有 `manual_protect` 与自动收集的 BSSID
- 状态通知：磁贴/通知操作与设置开关共用同一状态；通知支持切换、刷新、关闭
- 主题切换持久化；Debug 包与正式包使用不同包名，可共存

## 当前限制

- 设备需要 Root 与 FreePPS 模块；无 Root 时首页会显示“Root 权限未启用”，且不会自动导出空配置覆盖模块。
- 任务与地点各最多 500 条，单类配置 base64 后不超过 400KB（模块限制），超限时 App 会明确报错。
- BSSID 严格校验需要至少一个 BSSID：请先连接该 WiFi 自动收集，或关闭 BSSID 校验。
- `manual_protect` 由模块设置决定，App 同步时会读取并保留，不提供独立设置项。
- 自动任务的实际执行、WiFi 事件匹配与深度睡眠补跑由模块负责；执行记录可在“设置 → 自动任务日志”查看。
- 首次启动导入依赖模块配置文件可读；读取失败时本次会话不会自动导出，恢复 Root/模块后重新打开 App 或回到前台会重试。

## 构建

环境要求：

| 项 | 版本 |
|---|---|
| JDK | 17 |
| Gradle | 9.9.3 |
| Android Gradle Plugin | 9.5.3 |
| Kotlin Compose 插件 | 2.5.0 |
| Compose BOM | 2026.12.00 |
| Miuix | 0.8.8 |
| compileSdk / targetSdk / minSdk | 37.2 / 35 / 26 |

使用 Android Studio 打开仓库即可构建；命令行可使用本机 Gradle 9.9.3：

```bash
gradle :app:assembleDebug
```

Debug APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`。

### 包名

- Release：`me.freepps.tile`
- Debug：`me.freepps.tile.dev`

Debug 包可与正式版同时安装，便于在真机上对比测试。

## 开源与来源

本项目是以下项目的衍生作品：

- **原 App 项目**：[Seyud/FreePPS_app](https://github.com/Seyud/FreePPS_app)（Apache-2.0）
- **原模块项目**：[Seyud/FreePPS](https://github.com/Seyud/FreePPS)（GPL-3.0）
- **本仓库**：[callmenz/FreePPS-Automation-App](https://github.com/callmenz/FreePPS-Automation-App)
- **配套模块仓库**：[callmenz/FreePPS-Automation](https://github.com/callmenz/FreePPS-Automation)

原项目作者：Seyud（酷安 @瓦力喀）。模块致谢：酷安 @低线阻狂魔、酷安 @花橋桥 提供节点。

本仓库沿用 Apache License 2.0，详见 [LICENSE](LICENSE)。FreePPS 模块为独立仓库，采用 GPL-3.0，两者通过进程/文件接口协作，不混用代码。

## 免责声明

PPS 解锁、Root、系统节点写入均有一定风险，可能导致充电策略变化、原装快充失效或设备异常。请在理解风险后自行决定是否使用；本项目不对设备损坏、数据丢失或保修问题负责。
