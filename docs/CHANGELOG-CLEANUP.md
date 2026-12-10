# 代码整理与优化记录

> 记录本轮面向"新人友好 + 代码整洁"的整理动作。所有改动均经 `./gradlew assembleDebug` 全量构建验证通过（BUILD SUCCESSFUL）。

## 一、文档（核心交付）

| 文件 | 动作 | 说明 |
| :--- | :--- | :--- |
| `README.md` | 全量重写 | 原文档严重过时（提到已删除的 `:feature:adskip` 模块、只列 5 个模块）。新文档覆盖：项目定位与 9 大功能、技术栈、架构分层图、12 个模块地图、5 条核心流程、快速开始、代码导航表、编码约定、数据库与权限、常见开发任务、已知边界。 |
| `docs/ARCHITECTURE.md` | 新建 | 深入版架构与数据流详解：分层依赖图、冷启动链路、状态管理契约、数据层链路、扫描流水线、清理闭环、搜索、路由、能力检测、加密、设计系统、12 条真实踩坑记录。 |
| `docs/CHANGELOG-CLEANUP.md` | 新建 | 本记录。 |

## 二、Bug 修复

| 位置 | 问题 | 修复 |
| :--- | :--- | :--- |
| `core/data/.../search/NaturalLanguageParser.kt` | `StringBuilder.replace(regex, "")` 的返回值被丢弃，导致 "app/应用/软件" 等词残留为搜索关键词，污染结果 | 用 `cleaned` 接收返回值并 `clear()` + `append()` 写回 |
| `core/common/.../util/TimeUtils.kt` | `summerRange()` 的区间上界未设 `MILLISECOND`，8 月 31 日 23:59:59 之后不足 1 秒的时间点被排除 | 补 `set(Calendar.MILLISECOND, 999)` |
| `core/data/.../AppContainer.kt` | `bootstrap()` 在主线程同步调用 `scanner.refreshFromCache()`（内部多次 SQLite 查询），冷启动有卡顿 / ANR 风险 | 移入 `applicationScope`（IO 协程）执行 |

## 三、死代码清理（均经全局搜索确证零引用）

| 删除项 | 位置 | 说明 |
| :--- | :--- | :--- |
| `AccessibilityUtils.kt` | `core/common/.../util/` | 已删除的 `adskip` 模块遗留的无障碍服务工具类，整文件无调用 |
| `SimpleFragment` | `core/ui/.../base/BaseFragment.kt` | 无子类的简化 Fragment 基类 + 对应 `LayoutRes` import |
| `viewModelFactory()` | `core/ui/.../base/VmFactory.kt` | 无调用的多 ViewModel 工厂扩展函数 |
| `todayLabel()` / `DATE_PATTERN` | `feature/home/.../HomeFragment.kt` | 无调用的私有方法与常量（日期显示由 `setupHeaders()` 用另一格式实现） |
| `databaseFile` / `ServiceLocator.peek()` | `core/data/.../AppContainer.kt` | 无调用的成员与静态方法 |
| `exifinterface` 依赖 | `libs.versions.toml` / `core/data/build.gradle` | 声明但未使用的依赖（图像质量分析基于 `BitmapFactory` 采样，未用 ExifInterface） |
| `STOP_WORDS` 重复元素 | `NaturalLanguageParser.kt` | 重复的 "里面" 一词 |

> 说明：`Outcome` / `AppError`（`core/common/result/Outcome.kt`）虽当前无业务引用，但其语义与产品"系统未提供"原则一致，作为预留的通用领域结果类型**保留**，并在文档中如实标注其当前状态（当前失败语义主要由 `CapabilityResult` / `LaunchResult` 承载）。

## 四、未做的改动（刻意保留，避免风险）

- **构建脚本 convention plugin 抽取**：各模块 `compileSdk` / `compileOptions` 配置重复，但 AGP 9 的编译 SDK DSL 较新，抽取到共享插件风险高于收益，保留原样。
- **K2 编译器显式开启**：`gradle.properties` 未显式开启 K2；当前 Kotlin 编译正常，不为配置项而改动。
- **对外暴露方法的异常吞噬**（`ConfirmationSheet`、`MediaStoreQueryHelper`、`SecurityCenterViewModel` 中部分 `runCatching`）：改动会涉及行为语义，本轮聚焦"整理 + 文档"，不做行为重构。
- **`!!` 非空断言间隙**（`MediaStoreQueryHelper:113-114`）：理论风险，当前查询路径下不会触发，保留。

## 五、验证

- `./gradlew assembleDebug`（全量 377 个任务）：**BUILD SUCCESSFUL**
- 产物：`app/build/outputs/apk/debug/app-debug.apk`
