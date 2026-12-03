# FreePPS App

[English](docs/en/README.md) | **简体中文**

FreePPS 模块的配套 Android 应用。当前版本基于 UI v3 设计重构，目标是把 PPS 开关从“手动点磁贴”扩展到“按时间、按 WiFi 地点自动切换”。

> **当前为 UI 预览版**：任务与地点使用内存示例数据，杀进程后会重置；自动任务尚未真正执行；Root 检测、磁贴、通知和 PPS 开关仍由 FreePPS 模块负责。

## 项目目标

- **自动化 PPS 开关**：支持定时、连接 WiFi、断开 WiFi 三类触发方式，可组合“时间 + 地点”条件。
- **用 WiFi 识别地点**：不申请定位权限，通过 SSID / BSSID 判断“在家 / 在公司”，降低后台耗电和权限门槛。
- **App 负责配置，模块负责执行**：保持 App 轻量；后续由 FreePPS 守护进程读取任务配置并真正写入 PPS 节点。
- **保持开源可复现**：继续使用 Apache-2.0 许可证，构建工具链和依赖版本全部写入仓库。

## 当前功能

- 底部导航：首页 / 任务 / 地点 / 设置
- 首页：PPS 状态卡、通知权限与 Root 权限检测、刷新、使用说明
- 任务：任务列表、启停开关、左滑删除、撤销、最近执行
- 任务编辑：名称、定时 / 连接 WiFi / 断开 WiFi、星期、时间选择、地点选择、锁定 / 暂停 PPS
- 地点：当前 WiFi、SSID / BSSID 展示、地点列表、新增地点
- 设置：主题模式（跟随系统 / 浅色 / 深色）、出差模式、权限状态、版本与开源地址
- 主题切换持久化；Debug 包与正式包使用不同包名，可共存

## 当前限制

- 任务、地点是内存示例数据，尚未持久化。
- 自动任务尚未接入 FreePPS 守护进程，不会实际修改 PPS 状态。
- 真实 WiFi 识别、后台触发、充电中 `pending_off` 等逻辑仍在规划中。
- 设备需要 Root 与 FreePPS 模块；无 Root 时首页会显示“Root 权限未启用”。

## 路线图

1. 任务与地点持久化（本地配置 / DataStore）。
2. 与守护进程对接：`/data/adb/freepps/` 下的任务、地点、状态文件。
3. WiFi 链路事件监听、地点匹配与防抖。
4. `pending_off`：充电中关闭时，拔电后再落节点。
5. Root 真机端到端联调与发布。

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
- **本仓库 fork**：[callmenz/FreePPS_app](https://github.com/callmenz/FreePPS_app)

原项目作者：Seyud（酷安 @瓦力喀）。模块致谢：酷安 @低线阻狂魔、酷安 @花橋桥 提供节点。

本仓库沿用 Apache License 2.0，详见 [LICENSE](LICENSE)。FreePPS 模块为独立仓库，采用 GPL-3.0，两者通过进程/文件接口协作，不混用代码。

## 免责声明

PPS 解锁、Root、系统节点写入均有一定风险，可能导致充电策略变化、原装快充失效或设备异常。请在理解风险后自行决定是否使用；本项目不对设备损坏、数据丢失或保修问题负责。
