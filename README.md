# 快启动 MD3 (QuickStartMD3)

一款基于 **Material Design 3** 与 **Monet 动态取色** 的 Android 极速应用启动器。通过 T9 / 拼音 / 英文模糊搜索毫秒级直达应用、快捷方式、联系人、书签与算式计算，支持**悬浮窗零闪屏覆层**、**双击手机背部（Tap, Tap / Columbus 轻量化引擎）**、**边缘侧滑**、**悬浮球**、**快捷设置磁贴**以及**极简桌面小部件**等多种唤起方式，并可选接入 **Shizuku** 解锁强行停止、应用冻结、小窗打开、多开分身、静默卸载与完整快捷方式调用等高级能力。

---

## 核心功能特性

### 1. 极速搜索与统一结果
- **T9 九宫格 & 全键盘双模式**：
  - T9 键盘支持汉字**全拼、简拼（首字母）、混合输入**与超级模糊匹配，支持自定义**多音字词库**。
  - 搜索时自动定位列表顶部最匹配项，支持点击底部键盘图标或小部件搜索框切换系统输入法检索。
- **Frecency 智能排序 & 多维排序**：支持按智能常用度（Frecency）、启动次数、最近使用、名称、安装时间等多种维度排序与切换。
- **统一结果聚合**：
  - **应用**：支持网格 / 列表双布局切换与自定义列数。
  - **应用快捷方式**：支持在「快捷」页集中管理、或从结果列表直接调用（内置微信、支付宝、云闪付扫一扫 / 付款码预设，并兼容动态快捷方式）。
  - **联系人**：支持拼音 / 号码检索并一键直拨。
  - **书签 / 网页**：支持内置书签与 URL 快速直达。
  - **快捷计算器**：搜索框输入四则运算表达式（如 `128*6+32`）实时输出计算结果。
  - **网络搜索直达**：输入关键词后可直接一键跳转多搜索源（含 **Gemini** 等可自定义搜索引擎）。

### 2. 桌面级悬浮快捷方式与长按菜单
- **图标滑动直出 Shortcuts 浮窗**：在应用网格图标或列表项上**左右滑动**，就近弹出桌面长按同款快捷方式浮窗，点击即可直接拉起，也可一键绑定到 T9 按键。
- **完整应用管理菜单（长按 / 更多）**：
  - 查看与管理应用全部快捷方式、Activity 入口与自定义 URI / Scheme。
  - **应用分组 / 收藏**：支持自定义分类抽屉（如「全部」「收藏」「快捷」「书签」「联系人」等），并支持对分组内应用**一键批量强行停止**。
  - **多开 / 分身应用支持**：自动识别并启动工作资料 / 克隆应用（`userId` 隔离）。
  - **小窗 / 自由窗口 & 原生气泡启动**：支持自选弹出方式——**自动适配**、**ColorOS 原生浮窗**（`OplusZoomWindowManager`）、**AOSP 标准自由小窗**（Freeform），以及在 Android 17+ 设备上通过内嵌 **LSPosed 模块**调起系统原生**应用消息气泡（App Bubbles）**。
  - **隐藏应用、应用详情、卸载（支持 Shizuku 静默卸载）**。

### 3. T9 键位绑定与手势自定义
- **3×4 交互式 T9 键位管理**：可为 `0–9` 等按键绑定直达目标（应用、Activity、快捷方式或 URI）。
- **多种按键手势**：支持为按键分别配置**单击、双击、长按**动作（如快速启动绑定项、切换面板模式、清理输入等）。
- **底部快捷切换按钮（小飞机）**：单击直接切换「快捷方式」与「全部应用」，长按弹出快捷菜单。

### 4. 多种零闪屏唤起方式
- **悬浮窗覆层模式（OverlayPanelHost）**：开启悬浮窗权限后以桌面上方半透明高斯模糊（Android 12+）+ 弹性缩放浮层打开，**保留原桌面/应用背景**、不遮挡全部画面、冷启动无白屏闪烁，并支持整体调节窗口上下位置与横屏适配。
- **双击背部唤起（Tap, Tap 轻量化引擎）**：
  - 将 [KieronQuinn/TapTap](https://github.com/KieronQuinn/TapTap) 的双击背部识别引擎轻量化合入单进程，**无需开启无障碍服务**。
  - **双引擎与多模型切换**：默认启用三星 RegiStar「通用旗舰」引擎（**仅需加速度计、免开陀螺仪**，功耗减半且大屏召回更稳），同时保留 Columbus 660KB 完整版及多尺寸轻量模型可选。
  - **低功耗与防误触门控**：独立后台线程零热路径分配、息屏自动注销传感器（待机零额外功耗）、锁屏暂停与解锁复检、按需口袋防误触、桌面平放暂停、省电模式暂停，以及**禁用应用列表**（仅在触发瞬间按需检测前台应用，无需轮询）。
- **边缘隐形侧滑触发条**：支持左 / 右 / 双侧自定义位置、宽度、高度与灵敏度。
- **悬浮球 & 常驻通知**：可随时点击或拖动唤起面板。
- **快捷设置磁贴（Quick Settings Tile）**：下拉状态栏一键唤起。
- **桌面小部件**：
  - **4×1 极简搜索条**：仿 Google 搜索条低遮挡半透明设计（贴合底部 Dock），分三区直达：**[⚡ T9 搜索]**、**[✈ 快捷方式]** 与 **[搜索框 / 键盘检索]**。
  - **1×1 零闪屏悬浮图标**：多种图标样式可选，点击无黑/白屏过渡直接拉起浮层。
- **系统助手 / 桌面角色**：可设为系统默认助手（ASSIST）或桌面启动器（HOME）。

### 5. Shizuku 高级能力集成
在「设置」中配置 [Shizuku](https://shizuku.rikka.app/) 授权后，通过常驻隔离服务 `ShizukuShellService` 解锁：
- **强行停止（Force Stop）**：单应用强行停止及分组批量强行停止（带结果 Toast 反馈）。
- **冻结 / 解冻（Disable / Enable）**：快速停用或恢复不常用应用。
- **快捷方式增强调用**：结合 `ILauncherApps.startShortcut`、Scheme URI 解析（兼容微信、支付宝、云闪付 `upwallet://` 等特殊快捷方式）与 `am start` 多层回落机制。
- **小窗启动、多开分身包管理与静默卸载**。

### 6. 个性化与数据备份
- **Material Design 3 + Monet 动态取色**：支持跟随系统壁纸取色、浅色 / 深色 / 跟随系统主题切换。
- **图标包与图标形状**：支持加载第三方图标包及多种自适应图标裁剪形状（圆形、圆角矩形、水滴、方圆等）。
- **触感与音效**：支持按键音效与多档震动反馈。
- **配置导入与导出**：支持将快捷方式、分组、T9 绑键、多音字与偏好设置导出为 JSON 备份并一键恢复。

---

## 环境要求

- **系统要求**：Android 8.0（API 26）及以上，目标版本 Android 15（API 35）
- **可选依赖**：[Shizuku](https://shizuku.rikka.app/)（用于强行停止、冻结/解冻、小窗启动、静默卸载及增强快捷方式调用）

## 所需权限说明

| 权限 | 用途 |
| --- | --- |
| `QUERY_ALL_PACKAGES` | 扫描与列出已安装应用及 Activity |
| `SYSTEM_ALERT_WINDOW` | 显示零闪屏悬浮面板、悬浮球与边缘侧滑触发条 |
| `POST_NOTIFICATIONS` / `FOREGROUND_SERVICE` | 常驻通知与前台服务保活 |
| `HIGH_SAMPLING_RATE_SENSORS` | 读取高采样率加速度计 / 陀螺仪用于双击背部识别 |
| `PACKAGE_USAGE_STATS` | 可选，用于 Frecency 统计及双击背部禁用应用按需识别 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 引导加入电池优化白名单，保障双击背部与侧滑稳定保活 |
| `RECEIVE_BOOT_COMPLETED` | 开机及应用更新后自动恢复触发服务 |
| `READ_CONTACTS` / `CALL_PHONE` | 检索本地联系人并一键拨号 |
| `REQUEST_DELETE_PACKAGES` | 从应用菜单卸载应用 |
| `VIBRATE` | 按键与双击触感反馈 |

---

## 技术栈

- **语言与 UI**：Kotlin、Jetpack Compose、Material Design 3
- **机器学习**：TensorFlow Lite（Columbus 7 分类手势推理）
- **异步与存储**：Kotlin Coroutines、DataStore、kotlinx.serialization
- **系统增强**：Shizuku API（AIDL UserService）、Xposed / LSPosed API（`compileOnly`，可选用于 Android 17+ 原生气泡）
- **中文检索**：pinyin4j

---

## 本地构建

```bash
# 调试版 APK
./gradlew assembleDebug

# 正式签名版 APK（需配置签名环境变量 KEYSTORE_PATH 等）
./gradlew assembleRelease

# 运行单元测试
./gradlew testDebugUnitTest
```

> Release 签名密钥请自行准备（`signing/` 目录已被 `.gitignore` 忽略），GitHub Actions 会在推送 `v*` 标签时自动构建并发布 Release APK。

## 项目结构

```text
app/src/main/java/com/quickstart/md3/
├── backtap/   # 轻量化 TapTap / Columbus 双击背部引擎（滤波器、TFLite 推理、门控与前台应用检测）
├── data/      # 应用仓库、拼音搜索、计算器、图标包、音效、DataStore 配置与备份
├── service/   # 前台保活服务、悬浮面板宿主、快捷磁贴、桌面小部件、开机广播
├── shizuku/   # Shizuku 管理器与跨进程 Shell UserService（强停/冻结/小窗/快捷方式）
├── xposed/    # 可选内嵌 LSPosed 模块与 SystemUI 原生气泡桥接（Android 17+）
└── ui/        # 主面板、T9 键盘、Shortcuts 浮窗、设置页与 MD3 主题
```

---

## 更新日志

### v1.4.3
- **新增应用小窗弹出方式自选**：在「设置」中支持切换 **自动适配 / ColorOS 浮窗 / AOSP 自由小窗 / 原生消息气泡 (LSPosed)**。
- **补全 AOSP 标准自由小窗（Freeform）**：在非 ColorOS 设备上通过 `ActivityOptions` + `IActivityTaskManager` 支持标准自由小窗启动。
- **新增 Android 17+ 原生消息气泡支持**：内嵌轻量 LSPosed 模块（仅需勾选作用域「系统界面」），通过 `BubbleController.expandStackAndSelectAppBubble` 直接以系统原生应用气泡弹出任意应用。

### v1.4.2
- **修复部分机型启动闪退**：为 `PackageManager.getApplicationEnabledSetting` 增加异常保护，避免因 `MATCH_UNINSTALLED_PACKAGES` 返回未在当前用户完整安装的占位包（如 `com.android.privatespace`）抛出 `IllegalArgumentException` 导致主线程崩溃。

### v1.4.1
- **修复云闪付快捷方式跳转**：增强 Shizuku 快捷方式与深层链接（`upwallet://`）解析与拉起兼容性。

### v1.4.0
- **新增图标滑动直出 Shortcuts 浮窗**：在应用网格或列表项上左右滑动，就近弹出桌面级长按快捷方式浮窗，支持直接点击启动或一键绑定至 T9 按键。

### v1.3.2
- **新增自定义 URI / Scheme 快捷方式**：支持手动添加自定义 URI / Scheme 入口，并在书签中支持直接跳转 Scheme 链接。

### v1.3.1
- **优化双击背部识别体验**：重构灵敏度曲线、置信度门控（Confidence Gating）与桌面平放防误触保护。

### v1.3.0
- **新增双击背部禁用应用列表**：通过按需 `UsageStats` 检测前台应用，在指定应用内自动禁用双击背部触发。

---

## 致谢与许可证

- 双击背部识别算法与 Columbus 模型资产移植自开源项目 [KieronQuinn/TapTap](https://github.com/KieronQuinn/TapTap)。
- 本项目遵循 **GNU General Public License v3.0 (GPL-3.0)** 协议开源，详见 [LICENSE](LICENSE)。
