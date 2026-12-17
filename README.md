# FreePPS App

[English](docs/en/README.md) | **简体中文**

[FreePPS 自动化模块](https://github.com/callmenz/FreePPS-Automation)的配套 Android 应用。可以在首页、快捷设置磁贴或状态通知中切换 PPS，也可以设置工作日到点锁定、回家连接 WiFi 后暂停等规则。

App 在本地保存和同步配置。**模块负责识别地点、调度任务和写入充电节点**，同步成功后不需要保持 App 在前台。未安装模块或 Root 不可用时，仍可编辑本地配置。

## 界面预览

下图是 **V11 重设计稿**，同时提供浅色与深色主题，覆盖首页、任务、地点、自动任务日志、设置和任务编辑等界面。设计稿中的 WiFi、地点、任务与日志均为演示数据。

| 浅色主题 | 深色主题 |
| :---: | :---: |
| <a href="docs/images/ui-v11/FreePPS-UI-v11-redesign.png"><img src="docs/images/ui-v11/FreePPS-UI-v11-redesign.png" alt="FreePPS V11 界面设计稿：浅色主题" width="420"></a> | <a href="docs/images/ui-v11/FreePPS-UI-v11-redesign-dark.png"><img src="docs/images/ui-v11/FreePPS-UI-v11-redesign-dark.png" alt="FreePPS V11 界面设计稿：深色主题" width="420"></a> |

点击图片可查看原图。矢量源文件：[浅色主题 SVG](docs/images/ui-v11/FreePPS-UI-v11-redesign.svg) · [深色主题 SVG](docs/images/ui-v11/FreePPS-UI-v11-redesign-dark.svg)。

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
- 设置：主题模式（跟随系统 / 浅色 / 深色）、出差模式、状态通知、诊断、版本与开源地址。出差模式暂停定时与 WiFi 任务，手动开关和磁贴仍可用。
- WiFi 任务：进入地点时触发连接任务，同一地点换 AP 只更新连接信息。离开任务由断开事件触发。
- 状态通知默认关闭，支持切换、刷新和关闭。关闭通知后，磁贴仍能切换 PPS。

## 配置同步与恢复

任务与地点以 JSON 保存在本机。首次启动时，App 先尝试从模块的 `/data/adb/freepps/` 导入任务、地点与设置。若首次读取失败，App 暂停自动导出。恢复 Root 或模块后，可重新打开 App、回到前台或在首页刷新。

连续编辑会合并，再按顺序提交。App 优先读取 `control.sh snapshot`，把三份配置连同读到的版本交给 `apply-all <版本>`。如果期间已有别的写入，模块会拒绝过期版本。旧模块不支持 `snapshot` 时可回退读取三个文件，这条兼容路径没有版本校验。上次导出未确认时，即使本地配置没再变，下一次同步也会重新检查。

同步保留模块的 `manual_protect`，仅合并**地点 ID 与 SSID 均相同**的历史 BSSID。手动保护默认 60 秒，App 没有独立的时长设置项。

## 通知与日志排查

- **状态通知没有显示**。在设置中检查状态通知开关。Android 13 及以上还需授予通知权限。应用通知和状态通知类别都要开启，点击受限项可进入对应的系统设置。
- **任务没有执行**。打开「设置 → 诊断 → 自动任务日志」，对照执行历史和 WiFi 事件。`already` 表示 PPS 已处于目标状态。监听未运行时，WiFi 信息显示的是上次记录。
- **日志没有变化**。回到前台或手动刷新。日志页固定展示最近 7 天（今天 + 前 6 天），点日期只显示当天记录；读取失败时会提示并保留上次成功的数据，成功读到空日志才清空。每类日志优先读取模块的按天文件，旧版 `task_history.log(.1)`、`wifi_events.log(.1)` 仍会合并展示。顶栏「导出当天」可分享当天 TXT，「管理」里可多选导出或按整天删除。长按可复制原始行，分享前请隐去网络名称和地址。

## 使用限制

- 设备需要 Root 和配套模块才能控制 PPS 或执行自动任务。仅保存在 App 的修改要等同步成功才会生效。
- 任务与地点各最多 500 条，每类配置的 Base64 载荷最多 400000 个字符。
- 开启 BSSID 严格校验至少需要一个 BSSID。启用 WiFi 任务前必须选择有效地点。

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

仓库只带有 `gradle-wrapper.properties`。在本仓库根目录使用本机 Gradle 9.9.3，分别构建 Debug APK 和运行 JVM 单元测试。

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

Debug APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`。离线运行测试还需要本地缓存 `junit:junit:4.13.2`。

### 包名与签名

- Release 使用 `me.freepps.tile`，要求仓库根目录有完整的本地 `keystore.properties`。签名配置和密钥不要提交。
- Debug 使用 `me.freepps.tile.dev`，可与正式版共存。两套 App 有各自的本地设置，操作同一个模块。

### Debug CLI v2

接收器与调试工具只在 `app/src/debug` 中编译。调用方须持有 `android.permission.DUMP`。在已授权的调试设备上，用只读的 `version` 确认接口版本。

```sh
adb shell am broadcast -n me.freepps.tile.dev/me.freepps.tile.DebugCommandReceiver \
  -a me.freepps.tile.DEBUG_COMMAND --es cmd version
adb shell run-as me.freepps.tile.dev cat files/debug_cli/result.txt
```

一次只发一个请求。结果文件写在应用内部，执行中显示 `RUNNING|v2|version`。确认文件已更新，成功结果应包含 `OK|v2|version`、`debugApi=2` 和结尾的 `END|OK|0`。失败时检查 `ERR|错误码|消息`。可把 `version` 换成 `help` 查看完整命令列表。

`config` 查看本地摘要，`task-list` 查看模块中的任务。以下两项需要配套模块实现相应命令，**都可能改变实际 PPS 状态**。

- `task-recheck` 请求重算到期的定时任务。
- `task-run` 通过 `--es arg <任务ID>` 指定任务，直接测试其动作，跳过任务启用、星期、时间、地点和触发方式。模块禁用、出差模式及手动保护仍有效，正式配置保持不变。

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
