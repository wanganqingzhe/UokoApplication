# 灵眸（LingMou）

> 一个**本机优先、不联网、不上传**的 Android 手机整理工具：整理照片与视频、清理重复内容、盘点应用、检查隐私与安全，所有识别 / 比对 / 统计都在设备上完成。

欢迎加入！这份文档会让你在几分钟内搞明白：**这个项目是做什么的、用了哪些技术、代码怎么组织、新功能该写在哪里**。如果只想看某一点，直接跳到对应章节。

---

## 目录

- [1. 项目是做什么的](#1-项目是做什么的)
- [2. 技术栈](#2-技术栈)
- [3. 架构设计](#3-架构设计)
- [4. 模块地图](#4-模块地图)
- [5. 核心流程](#5-核心流程)
- [6. 快速开始](#6-快速开始)
- [7. 代码导航：我要改的东西在哪](#7-代码导航我要改的东西在哪)
- [8. 编码约定与设计原则](#8-编码约定与设计原则)
- [9. 数据库与权限](#9-数据库与权限)
- [10. 常见开发任务](#10-常见开发任务)
- [11. 已知取舍与边界](#11-已知取舍与边界)

---

## 1. 项目是做什么的

「灵眸」是一款面向个人手机的**本地整理与隐私工具**。它不依赖云端，不采集、不上传任何用户内容。核心功能：

| 功能 | 说明 | 主要落地位置 |
| :--- | :--- | :--- |
| **本机索引** | 扫描本机照片 / 视频，建立元数据、内容哈希、分类与画质索引，支持暂停 / 续扫 / 断点续扫 | `:core:data` 的 `ScanCoordinator` |
| **重复清理** | 检测完全重复（内容哈希）、相似连拍、低画质候选，给出"推荐保留 + 可释放空间"建议 | `:core:data` 的 `DuplicateDetector` / `DuplicateRepository` |
| **回收站** | "预览 → 确认 → 移入回收站 → 可恢复期 → 永久删除"完整闭环，删除可撤销 | `:core:data` 的 `TrashRepository` |
| **相册与媒体** | 按相册聚合查看照片 / 视频、详情、分享前本地敏感检查、敏感缩略图打码 | `:feature:gallery` |
| **应用管家** | 盘点已安装应用（数量 / 存储 / 权限 / 安装来源 / 使用情况），启动与查看详情 | `:feature:applist` / `:feature:appmanager` |
| **隐私中心** | 授权概况、索引管理、敏感打码、操作记录、设备安全检查入口 | `:feature:privacy` |
| **保险箱** | 用 Android Keystore 的 AES/GCM 加密保存私密文件，生物识别 / 设备凭据门禁 | `:core:data` 的 `VaultRepository` |
| **全局搜索** | 离线自然语言解析（时间 / 类型 / 大小 / 方向等条件），搜应用与媒体 | `:core:data` 的 `NaturalLanguageParser` / `SearchRepository` |
| **能力中心** | 通知 / 干扰减少 / 自动化 / 多源索引 / 分享检查的规则与偏好管理 | `:feature:privacy` 的 `CapabilityCenterActivity` |

### 贯穿全局的产品原则（代码里到处体现，务必理解）

1. **本地优先**：所有处理在设备端完成。不存在云端分析开关，也不上传任何内容。
2. **诚实文案**：系统没开放的信息显示"系统未提供"，识别不出来标"无法确定"，不用"危险 / 中毒"等词吓人，不编造数据填空（如总数未知时进度条用不确定态，不显示假的 0%）。
3. **删除可恢复**：任何删除都经过预览与二次确认，先进回收站，保留期内可还原。
4. **不假装能用**：没有真实引擎的能力（如多源索引）只提供用户自有规则管理，并在界面如实说明边界；入口保留但不跳空白页。
5. **不打扰**：首次启动只申请媒体读取一项权限，且允许跳过；扫描默认仅在充电 + Wi-Fi 下执行，不做后台定时扫描。

这些不是口号——它们是代码注释和 UI 状态判断的依据，改动时请延续。

---

## 2. 技术栈

| 层面 | 选型 | 版本 / 说明 |
| :--- | :--- | :--- |
| 语言 | Kotlin | 由 AGP 9 内置 Kotlin 编译支持，无独立 Kotlin 插件 |
| 构建 | Gradle + Android Gradle Plugin | Gradle **9.5.0**（腾讯镜像分发），AGP **9.3.3** |
| 依赖管理 | Gradle Version Catalog | `gradle/libs.versions.toml`，全工程统一，禁止子项目自行声明仓库 |
| 架构 | MVVM + 单向数据流 | ViewModel 持有 `StateFlow` 状态、`SharedFlow` 一次性事件，UI 只渲染、不反向写数据 |
| 依赖注入 | 手工容器 + 服务定位器 | `AppContainer` 组装依赖，`ServiceLocator` 提供全局访问；不用 Hilt |
| 异步 | Kotlin 协程 + Flow | `kotlinx-coroutines-android 1.8.1`，`lifecycle` 2.6.2，`repeatOnLifecycle` 安全订阅 |
| UI | 传统 View 体系 | ViewBinding + Material Components 1.14.0 + 约束布局 / RecyclerView / ViewPager2，主题为 Material3 深色沉浸式 |
| 本地存储 | 手写 SQLite | `SQLiteOpenHelper` + DAO，不用 Room；`SharedPreferences` 存设置（7 张表见[第 9 节](#9-数据库与权限)） |
| 图片加载 | Glide | 4.16.0，缩略图按 View 实测尺寸解码 |
| 加密 | Android Keystore | AES/GCM（见 `CryptoBox`），用于保险箱 |
| 跨模块路由 | 隐式 Action + 应用内解析 | `AppActions`，各模块 Manifest 声明 intent-filter，规避国产 ROM 拦截 |
| 测试 | JUnit4 + Espresso | 目前仅示例测试，见各模块 `src/test`、`src/androidTest` |

**关键编译参数**（`app/build.gradle`）：

- `compileSdk`：36（`minorApiLevel = 1`）
- `minSdk`：**24**（Android 7.0）
- `targetSdk`：36
- Java 源码 / 目标兼容：**VERSION_11**
- `applicationId`：`com.uoko`，`versionCode 1` / `versionName 1.0`
- `buildFeatures.viewBinding = true`

> 说明：JDK 本地使用 21 即可正常构建；源码兼容级别设为 Java 11。

---

## 3. 架构设计

工程按**三层 + 壳**组织，依赖方向严格自上而下，**不允许反向或横向依赖 feature**：

```mermaid
graph TD
    APP[":app 壳工程<br/>启动 / 主页 / 引导 / 依赖初始化"]
    F["feature/*<br/>业务页面（UI + ViewModel）"]
    COREUI[":core:ui<br/>设计系统 / 基类 / 通用控件"]
    COREDATA[":core:data<br/>Repository / DAO / 扫描 / 搜索 / 加密"]
    CORECOMMON[":core:common<br/>路由 / 能力检测结果 / 工具"]
    DS["设备数据源<br/>:feature:media / :feature:applist"]

    APP --> F
    APP --> COREUI
    APP --> COREDATA
    F --> COREUI
    F --> COREDATA
    F --> CORECOMMON
    COREDATA --> CORECOMMON
    COREDATA --> DS
    COREUI --> CORECOMMON
    DS --> CORECOMMON
```

各层职责：

- **`:app`（壳）**：`LingMouApplication` 初始化依赖容器并做启动自举；`SplashActivity` / `OnboardingActivity` / `MainActivity` 负责导航与四个一级 Tab 的装配。
- **`feature/*`**：每个功能模块自带 UI（Activity / Fragment / ViewModel / Adapter）与资源。**feature 之间不互相引用**，跳转统一走 `AppActions` 的 Action。
- **`:core:ui`**：可复用 UI 层——`BaseActivity` / `BaseFragment`（ViewBinding 生命周期与系统栏安全区）、`VmFactory`、`observeState`、设计系统（颜色 / 字体 / 形状 / 通用布局）、自绘控件（`RingProgressView`、`EmptyStateView` 等）、弹层（`ConfirmSheet`、`LingmouResponseSheet`）。
- **`:core:data`**：领域与数据层——模型、7 张表的 DAO、`Repository`、扫描流水线、重复检测、自然语言搜索、加密与保险箱、设置项、`AppContainer` 依赖容器。
- **`:core:common`**：最底层公共能力——跨模块路由 `AppActions`、能力检测结果 `CapabilityResult` / `LaunchResult`、能力检测 `CapabilityDetector` / `CapabilityModels`、日志 / 时间 / 格式化 / 权限工具。
- **设备数据源**：`:feature:media`（`MediaStore` 查询）与 `:feature:applist`（`PackageManager` 查询）作为**适配层**被 `:core:data` 单向依赖，隔离系统 API。

### 关键设计决策（面试 / 评审常问）

- **为什么不用 Hilt？** 依赖关系在 `AppContainer` 构造函数里一目了然，避免注解处理器的编译期成本；ViewModel 通过 `VmFactory` 注入。
- **为什么不用 Room？** 索引数据可随时重建，升级时直接删表重建，手写 SQLite 足够且更轻。
- **为什么不用 WorkManager？** 扫描采用"条件门禁（充电 / Wi-Fi / 存储）+ 手动或页面触发"，不做后台定时任务，省电、少权限。
- **为什么跨模块用隐式 Action？** 保证 feature 之间零横向依赖、可独立编译迁移。`AppActions.open()` 会先用 `PackageManager` 把 Action 解析成应用内明确组件再显式启动——因为纯隐式 Intent 在部分国产 ROM（如 ColorOS）会被系统拦截。
- **为什么 ViewModel 不持有 Context？** 一次性提示统一发**字符串资源 ID**（`SharedFlow<Int>`），由 UI 转成文案，便于测试且避免内存泄漏。

---

## 4. 模块地图

`settings.gradle` 中共 **12 个模块**（1 个壳 + 3 个 core + 8 个 feature）：

| 模块 | 包名 (`namespace`) | 职责 | 关键类 / 入口 |
| :--- | :--- | :--- | :--- |
| `:app` | `com.uoko` | 壳工程：启动、引导、主页、应用类 | `LingMouApplication`、`SplashActivity`、`OnboardingActivity`、`MainActivity` |
| `:core:common` | `com.uoko.core.common` | 路由、能力检测结果、通用工具 | `AppActions`、`CapabilityDetector`、`CapabilityResult`、`LaunchResult`、`AppLogger`、`TimeUtils` |
| `:core:ui` | `com.uoko.core.ui` | UI 基类、设计系统、通用控件、弹层 | `BaseActivity`、`BaseFragment`、`VmFactory`、`observeState`、`ConfirmSheet`、`RingProgressView` |
| `:core:data` | `com.uoko.core.data` | 数据 / 领域层、扫描、搜索、加密、依赖容器 | `AppContainer`、`ServiceLocator`、`ScanCoordinator`、`DuplicateDetector`、`NaturalLanguageParser`、各 `Repository` |
| `:feature:media` | `com.uoko.feature.media` | 设备媒体数据源（`MediaStore` 适配层） | `MediaStoreQueryHelper`、`MediaModels` |
| `:feature:applist` | `com.uoko.feature.applist` | 设备应用数据源（`PackageManager` 适配层） | `AppQueryHelper`、`InstalledAppInfo` |
| `:feature:home` | `com.uoko.feature.home` | 首页：本机状态、入口卡、能力清单 | `HomeFragment`、`HomeViewModel`、`HomeUiState` |
| `:feature:search` | `com.uoko.feature.search` | 全局搜索页 | `SearchActivity`、`SearchViewModel`、`SearchResultAdapter` |
| `:feature:gallery` | `com.uoko.feature.gallery` | 相册 / 媒体详情 / 重复项 / 回收站 / 清理结果 | `GalleryFragment`、`DuplicateReviewActivity`、`RecycleBinActivity`、`MediaDetailActivity` |
| `:feature:appmanager` | `com.uoko.feature.appmanager` | 应用列表与应用详情 | `AppManagerFragment`、`AppDetailActivity` |
| `:feature:privacy` | `com.uoko.feature.privacy` | 隐私中心、安全中心、保险箱、能力中心、操作记录 | `PrivacyFragment`、`SecurityCenterActivity`、`VaultActivity`、`CapabilityCenterActivity` |
| `:feature:settings` | `com.uoko.feature.settings` | 设置页（外观 / 扫描条件 / 本地历史 / 帮助） | `SettingsActivity`、`SettingsViewModel` |

> 依赖详情以各模块 `build.gradle` 为准；`core:ui` 与 `core:data` 对 `core:common` 用 `api` 暴露，feature 对 core 用 `implementation`。

---

## 5. 核心流程

### 5.1 启动与导航

```
SplashActivity（品牌动画，~1s，不请求权限、不读媒体）
   ├─ settings.onboardingDone == true  → MainActivity
   └─ false → OnboardingActivity（仅申请媒体权限，可跳过）→ MainActivity
MainActivity：ViewPager2 + 底部导航，4 个一级 Tab 常驻实例
   首页(Home) / 媒体(Gallery) / 应用(AppManager) / 隐私(Privacy)
```

- `AppActions.OPEN_TAB` + `EXTRA_TAB` 可让外部入口直接切到指定 Tab；`Tabs` 常量在 `core:common` 的 `AppActions` 中定义。
- 各功能页通过 `AppActions.open(context, AppActions.OPEN_xxx)` 跳转，`core:common/route/AppActions.kt` 是**唯一的路由表**，新增页面先在这里加 Action 与 EXTRA 常量。

### 5.2 扫描流水线（`ScanCoordinator`）

四阶段，每阶段可暂停、可从中断处继续，进度通过 `StateFlow<ScanState>` 单向暴露给 UI：

1. **元数据** `METADATA`：从 `MediaSource` 拉取全部媒体，与本地索引比对增删改。
2. **内容哈希** `HASHING`：对候选文件算 MD5，用于完全重复判定。
3. **内容分类** `CLASSIFY`：路径 / 名称规则分类 + 可选画质分析（有单次深度分析预算上限）。
4. **生成建议** `DUPLICATE`：`DuplicateRepository.rebuild()` 生成重复组与清理建议。

- 分块处理（`CHUNK_SIZE=120` 等）并在块间让出线程；默认门禁：充电 + Wi-Fi + 存储充足，判断不了就不拦。
- 状态落在 `scan_state` 表，冷启动 `bootstrap()` 时用 `refreshFromCache()` 恢复。

### 5.3 清理闭环（`TrashRepository`）

```
扫描建议 → 预览（DuplicateReview）→ 用户选择 → 二次确认（ConfirmSheet）
→ 先把文件完整复制到 filesDir/trash → 再请求系统删除授权
→ 拒绝则回滚副本 → 结果页可撤销 restoreBatch → 保留期到期 purgeExpired
```

### 5.4 状态管理机制

- **状态**：`MutableStateFlow` → 只读 `StateFlow`，UI 通过 `observeState()` 在 `STARTED` 生命周期收集。
- **事件**：`MutableSharedFlow<Int>`（资源 ID）→ UI 通过 `collectEvents()` 显示 Toast / 触发跳转。
- **能力 / 启动失败语义**：`core:common` 的 `CapabilityResult`（含 `CapabilityStatus`、`detail`、`alternatives`）与 `LaunchResult`（含 `LaunchOutcome`）显式表达"系统未提供 / 需要授权 / 设备受限"，弹层据此显示诚实文案——不靠通用猜测话术，也不用异常做常规控制流。`core:common/result/Outcome.kt` 是预留的通用领域结果抽象（`Success` / `Failure` + `AppError`），当前业务主要通过上面两个专用类型承载失败语义。

### 5.5 依赖容器（`AppContainer` / `ServiceLocator`）

`LingMouApplication.onCreate()` 调 `ServiceLocator.init(this)` 创建单例 `AppContainer`，里面集中实例化数据库、DAO、数据源、Repository 与协调器。所有 ViewModel 通过 `VmFactory { XxxViewModel(ServiceLocator.require()) }` 拿到所需依赖。启动的 `bootstrap()` 负责恢复扫描状态与清理过期回收站。

---

## 6. 快速开始

### 环境要求

- **Android Studio**（支持 AGP 9.x 的版本）
- **Android SDK**：compileSdk 36，并安装 Android 7.0（API 24）以上平台
- **JDK 21**（本地已验证可用；源码兼容 Java 11）
-  Gradle 会自动下载 9.5.0（首次较慢）

### 配置与构建

1. 在项目根目录创建 / 修改 `local.properties`，指向本机 SDK：

   ```properties
   sdk.dir=/你的/Android/SDK/路径
   ```

   > Windows 路径用转义，例如 `sdk.dir=D\:\\adownloads\\else\\androidSDK`。此文件已被 `.gitignore` 忽略，请勿提交。

2. 构建 Debug APK：

   ```bash
   ./gradlew assembleDebug          # Windows: gradlew.bat assembleDebug
   ```

   产物：`app/build/outputs/apk/debug/app-debug.apk`

3. 安装到已连接设备：

   ```bash
   adb install app/build/outputs/apk/debug/app-debug.apk
   ```

4. 常用命令：

   ```bash
   ./gradlew clean                  # 清理构建产物
   ./gradlew :app:assembleDebug     # 只构建壳工程
   ./gradlew test                   # 运行本地单元测试
   ```

### 常见问题

- **依赖下载慢 / 失败**：`gradle/libs.versions.toml` 集中管理版本；仓库在 `settings.gradle` 统一声明为 Google Maven + Maven Central，且设为 `FAIL_ON_PROJECT_REPOS`，不要在子模块另加仓库。
- **`service uoko not bound` / 页面点开没反应**：跨模块跳转走 `AppActions.open()`，它会在应用内解析目标组件；新增页面务必在对应模块 `AndroidManifest.xml` 注册 intent-filter。
- **首次进入某页显示"需要授权"**：产品刻意不在启动时索取全部权限，按需到对应页面或隐私中心授予即可。

---

## 7. 代码导航：我要改的东西在哪

| 我想…… | 去这里 |
| :--- | :--- |
| 改启动动画 / 首帧 | `app/.../SplashActivity.kt`、`core/ui/.../SplashLogoView.kt`、`values-v31/themes.xml` |
| 改首页卡片 / 文案 / 能力入口 | `feature/home/.../HomeFragment.kt`、`HomeViewModel.kt`、`res/values/strings.xml` |
| 改四个 Tab 的装配 / 横滑 | `app/.../MainActivity.kt`、`core/common/.../AppActions.kt`（Tabs 常量） |
| 改媒体查询 / 相册聚合 | `feature/media/.../MediaStoreQueryHelper.kt`、`feature/gallery/...` |
| 改扫描阶段 / 门禁 / 进度 | `core/data/.../scan/ScanCoordinator.kt` |
| 改重复判定规则 | `core/data/.../scan/DuplicateDetector.kt`、`repository/DuplicateRepository.kt` |
| 改搜索解析 / 结果 | `core/data/.../search/NaturalLanguageParser.kt`、`feature/search/...` |
| 改删除 / 回收站 | `core/data/.../repository/TrashRepository.kt`、`feature/gallery/.../RecycleBinActivity.kt` |
| 改加密 / 保险箱 | `core/data/.../crypto/CryptoBox.kt`、`repository/VaultRepository.kt`、`feature/privacy/.../VaultActivity.kt` |
| 改能力检测 / 状态徽标 | `core/common/.../capability/CapabilityDetector.kt`、`core/ui/.../widget/CapabilityBadge.kt` |
| 加跨模块跳转 | `core/common/.../route/AppActions.kt` + 目标模块 `AndroidManifest.xml` |
| 改全局颜色 / 字体 / 圆角 / 间距 | `core/ui/src/main/res/values/`（`colors.xml` / `themes.xml` / `dimens.xml` / `attrs.xml`） |
| 改公共弹层 / Toast / 空态 | `core/ui/.../dialog/`、`widget/AppToast.kt`、`widget/EmptyStateView.kt` |
| 加数据库表 / 字段 | `core/data/.../db/DatabaseContract.kt`、`AppDatabase.kt`、对应 DAO |
| 改设置项 | `core/data/.../settings/AppSettings.kt`（`SettingsSnapshot` + `SharedPreferences`） |

---

## 8. 编码约定与设计原则

1. **分层与依赖**：feature 不依赖 feature；跨页面跳转只用 `AppActions` 的 Action，不直接 `import` 别的 feature 的 Activity 类。
2. **单向数据流**：UI 只读 `StateFlow`、只调用 ViewModel 的方法；不把状态写回 ViewModel，也不在 Fragment 里做查询 / 评分。
3. **ViewModel 不持 Context**：用 `SharedFlow<Int>` 发字符串资源 ID，UI 负责 `getString()` 与跳转。
4. **生命周期安全订阅**：统一用 `core:ui` 的 `observeState()` / `collectEvents()`，内部基于 `repeatOnLifecycle(STARTED)`，避免页面不可见时仍刷新或视图销毁后回调。
5. **文案诚实**：拿不到的数据显示"系统未提供" / "无法确定"，不填 0、不骗人；任何"删除 / 清空 / 不可逆"操作都要二次确认并说明边界。
6. **资源命名**：core/ui 的公共资源统一 `core_ui_` 前缀，避免模块合并时冲突；字符串优先放对应模块的 `values/strings.xml`，公共的放 core/ui。
7. **线程**：数据库 / 文件 / `MediaStore` 查询在一 IO 线程执行（`withContext(Dispatchers.IO)` 或 `AppContainer.applicationScope`）；UI 更新在主线程。
8. **无障碍**：可点击图标控件要有 `contentDescription`；触控热区 ≥ 48dp；文本用 `sp`，尺寸用 `dp`。
9. **依赖版本**：只在 `gradle/libs.versions.toml` 改版本，各模块用 `libs.xxx` 引用；不要在模块 build.gradle 里写死版本号。

---

## 9. 数据库与权限

### 本地数据库 `lingmou_index.db`（`DatabaseContract.kt`）

只存"索引"，**不存原始媒体文件**；用户删除索引时直接清表，相册里的照片视频不受影响。共 7 张表：

| 表 | 用途 |
| :--- | :--- |
| `media_index` | 媒体索引（元数据、哈希、分类、画质、敏感标记等，含 5 个索引） |
| `duplicate_group` | 重复 / 相似候选组与推荐保留策略 |
| `app_snapshot` | 应用快照（版本 / 存储 / 权限 / 使用情况 / 风险提示等） |
| `operation_log` | 操作记录（类型、摘要、影响数量、可撤销标记等） |
| `trash_item` | 回收站条目（原路径、回收站路径、过期时间、批次） |
| `search_history` | 最近搜索关键词（只存关键词，不存结果） |
| `scan_state` | 扫描状态键值（支持断点续扫） |

### 权限清单（见 `app/src/main/AndroidManifest.xml`）

| 权限 | 用途 | 申请时机 |
| :--- | :--- | :--- |
| `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` | 建立媒体索引 | 首次引导，可跳过，后续在相册页补授权 |
| `READ_MEDIA_VISUAL_USER_SELECTED` | Android 14+ 用户"仅选部分照片"授权场景（在 `feature/media` 清单声明） | 同媒体授权流程 |
| `READ_EXTERNAL_STORAGE` | 同上（Android 12 及以下，`maxSdkVersion=32`） | 同上 |
| `ACCESS_NETWORK_STATE` | **仅**判断当前是否 Wi-Fi（扫描门禁），不联网 | 安装即声明，无运行时弹窗 |
| `PACKAGE_USAGE_STATS` | 应用使用情况统计 | 需用户在系统设置手动授予，未授权显示"系统未提供" |
| `QUERY_ALL_PACKAGES` | 应用管家与权限盘点读取应用清单 | 安装即声明 |

另注册 `FileProvider`（`${applicationId}.fileprovider`）用于"仅分享副本"——只暴露私有缓存的只读副本，不含原始路径。

---

## 10. 常见开发任务

**新增一个功能页（Activity）**

1. 在 `core/common/route/AppActions.kt` 增加 `OPEN_xxx` Action 与所需 EXTRA 常量。
2. 新建 `:feature:xxx` 模块（或放进已有 feature），在其 `build.gradle` 声明依赖 `core:common` / `core:ui` / `core:data`。
3. 在该模块 `AndroidManifest.xml` 注册 Activity 并加 intent-filter（action 用上一步常量，`exported` 按需）。
4. UI 继承 `BaseActivity<XxxBinding>`，在 `onViewReady()` 里装配；ViewModel 通过 `VmFactory { XxxViewModel(ServiceLocator.require()) }` 获取。
5. 调用方用 `AppActions.open(context, AppActions.OPEN_xxx)` 跳转。

**新增一个一级 Tab**

1. 在 `AppActions.Tabs` 加索引常量；在 `MainActivity` 的 `tabOf()` / `itemIdOf()` / `MainPagerAdapter` 补齐映射与 Fragment。
2. 在 `res/menu/menu_main.xml` 加菜单项；更新 `offscreenPageLimit`。

**新增一个数据库字段**

1. 在 `DatabaseContract` 对应表加列常量与 `CREATE` 语句；因为索引可重建，`onUpgrade` 会删表重建，通常无需写迁移脚本。
2. 在对应 DAO 的查询 / `ContentValues` 里补上该列。

**新增一个 Repository**

1. 在 `:core:data/repository/` 新建类，构造函数只接收 DAO / 数据源 / 其他 Repository。
2. 在 `AppContainer` 中实例化并暴露 `val`，供 ViewModel 通过 `ServiceLocator.require()` 取用。

---

## 11. 已知取舍与边界

- **无云端**：设置中不提供云端内容处理 / OCR / 上传开关；相关入口按"不假装能用"原则收敛。
- **F08–F12 能力中心**：只提供用户自有规则 / 偏好管理（排除名单、域名规则、场景规则、来源开关、分享前检查），**不**建立真实多源索引、不读取通知内容、不创建后台任务。界面会如实标注真实边界。
- **保险箱密钥不可导出**：卸载应用 / 清除数据 / 换机 / 重置设备凭据后密钥销毁，不承诺"忘记凭据可恢复"。
- **视频播放**：调用系统播放器（`ACTION_VIEW`），不自建播放器。
- **测试覆盖**：目前仅有示例单元测试，核心逻辑依赖真机回归；改动核心流程后请在真机验证。

> 更深入的模块职责与数据流说明见 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)；本轮代码整理与优化的记录见 [`docs/CHANGELOG-CLEANUP.md`](docs/CHANGELOG-CLEANUP.md)。产品规则代号（SSRD V3 / V4.2、UI V2 / V3.2 / V3.3）来自配套产品文档，代码注释中大量引用其章节号，便于追溯设计依据。
