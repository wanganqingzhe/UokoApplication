# 灵眸 · 架构与数据流详解

> 本文是 [`README.md`](../README.md) 的深入补充，面向需要修改核心逻辑或新增模块的开发者。先读 README 的第 3、4、5 节再看本文。

## 1. 分层与依赖规则

```
┌─────────────────────────────────────────────────────────────┐
│  :app  壳工程                                               │
│  LingMouApplication · SplashActivity · OnboardingActivity    │
│  MainActivity（ViewPager2 装配 4 个一级 Tab）                │
└───────────────┬─────────────────────────────────────────────┘
                │ 依赖
┌───────────────▼─────────────────────────────────────────────┐
│  feature/*  业务层（UI + ViewModel + Adapter + res）         │
│  home / search / gallery / appmanager / privacy / settings   │
│  设备数据源适配：media（MediaStore）/ applist（PackageManager）│
└───────┬──────────────────────────────┬──────────────────────┘
        │ 依赖                          │ 依赖
┌───────▼──────────────┐    ┌──────────▼──────────────────────┐
│  :core:ui            │    │  :core:data                      │
│  BaseActivity/       │    │  model · db(DAO) · source        │
│  BaseFragment        │    │  repository · scan · search      │
│  VmFactory/observe   │    │  crypto · settings               │
│  设计系统/自绘控件    │    │  AppContainer / ServiceLocator   │
└───────┬──────────────┘    └──────────┬──────────────────────┘
        │ api                           │ api
        └────────────┬───────────────────┘
              ┌──────▼──────────────────────┐
              │  :core:common（最底层）      │
              │  route · result · capability│
              │  util（log/time/format/权限）│
              └─────────────────────────────┘
```

**铁律**

- 依赖只能向下：`:app` → `feature` → `core:data` / `core:ui` → `core:common`。
- feature 之间**零横向依赖**，页面跳转只认 Action（`AppActions`），不认对方的类名。
- `:core:data` 可以依赖 `:feature:media` / `:feature:applist`（它们是"设备数据源适配层"，被反向复用的特例），但这两个模块**只依赖 `core:common`**，不会回指 `core:data`。
- 所有第三方依赖通过 `libs.*` Version Catalog 引用；仓库只在 `settings.gradle` 顶层声明。

## 2. 一次冷启动发生了什么

1. `LingMouApplication.onCreate()` → `ServiceLocator.init(this)`：
   - 创建 `AppContainer`，按依赖顺序实例化：`AppDatabase` → 各 DAO → `MediaSource` / `AppSource` → 各 Repository → `ScanCoordinator`。
   - `applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)`，供长生命周期后台任务使用。
2. `container.bootstrap()`：
   - `scanner.refreshFromCache()`：读索引数量与上次扫描时间，把扫描状态恢复为 COMPLETED / IDLE。
   - 协程里 `trash.purgeExpired()`：清理过期回收站副本。
3. `SplashActivity`：品牌动画约 1s（`减少动态效果`时退化为 180ms 静态淡入），不读媒体、不请求权限；按 `settings.onboardingDone` 决定去 `OnboardingActivity` 还是 `MainActivity`。
4. `OnboardingActivity`：只申请媒体读取权限一项，允许跳过；完成后 `setOnboardingDone()` 进主页。
5. `MainActivity`：ViewPager2 装配 4 个 Fragment（`offscreenPageLimit=3` 常驻实例，切页不重扫、不丢状态），底部导航与页面位置双向同步；`HomeHost` 接口让首页能请求切 Tab。

## 3. 状态管理：UI 与 ViewModel 的契约

一个页面的典型形态（以首页为例）：

```kotlin
// UI 层：只渲染状态、只调用意图方法
class HomeFragment : BaseFragment<FragmentHomeBinding>() {
    private val vm: HomeViewModel by viewModels {
        VmFactory { HomeViewModel(ServiceLocator.require()) }
    }
    override fun onViewReady(savedInstanceState: Bundle?) {
        observeState(vm.state) { render(it) }        // 状态流
        collectEvents(vm.events) { showToast(it) }   // 一次性事件（资源 ID）
        binding.btn.setOnClickListener { vm.doAction() }
    }
}

// ViewModel 层：持有状态、处理意图、不持有 Context
class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()
    private val _events = MutableSharedFlow<Int>()   // 字符串资源 ID
    val events: SharedFlow<Int> = _events.asSharedFlow()
}
```

约定：

- **状态用 `StateFlow`**（可重复读取、描述"当前是什么样"）；**事件用 `SharedFlow<Int>`**（一次性，如 Toast / 跳转失败提示，值为字符串资源 ID）。
- 订阅统一走 `core:ui` 的 `observeState` / `collectEvents`，内部 `repeatOnLifecycle(STARTED)`，页面退到后台自动停止收集。
- 能力检测与启动结果的失败语义由 `core:common` 的专用类型承载：`CapabilityResult`（`CapabilityStatus` + 真实检测的 `detail` / `impact` / `alternatives`）与 `LaunchResult`（`LaunchOutcome`），UI 据此显示诚实文案。`core:common/result/Outcome.kt`（`Success` / `Failure(AppError)`）是预留的通用领域结果抽象，当前业务尚未使用它。

## 4. 数据层链路

```
ViewModel
   │ 调用
   ▼
Repository ──────┬──→ DAO（SQLiteOpenHelper + 手写 SQL）→ lingmou_index.db
   │             ├──→ Source（MediaStore / PackageManager）→ 系统数据
   │             └──→ 其他 Repository / AppSettings(SharedPreferences)
```

- **DAO**：`core/data/db/dao/`，手写 SQL + `ContentValues`；列名集中在 `DatabaseContract`，`CursorExt` 提供 `cursor.str()` / `cursor.long()` 便捷读取。
- **Source**：`core/data/source/MediaSource.kt`（`MediaStore` 查询、权限判断、URI 转换）、`AppSource.kt`（`PackageManager` 查询、使用情况）。
- **Repository**：一个业务概念一个仓库——`MediaIndexRepository`、`DuplicateRepository`、`TrashRepository`、`AppRepository`、`AppLaunchRepository`、`SearchRepository`、`SecurityRepository`、`VaultRepository`、`PrivacyRepository`、`StorageRepository`、`OperationLogRepository`、`CapabilityRulesRepository`。
- **DAO 线程**：全部同步方法，调用方负责切到 IO 线程（`withContext(Dispatchers.IO)` 或 `applicationScope`）。

## 5. 扫描流水线深入

入口：`HomeViewModel.startScan()` → `ScanCoordinator.start(force)` → `scope.launch(IO) { runPipeline() }`。

| 阶段 | 方法 | 做什么 | 关键常量 |
| :--- | :--- | :--- | :--- |
| 元数据 | `scanMetadata()` | `MediaSource.queryAll()` 与 `mediaDao.existingMeta()` 对比，增删改；分类与画质打分 | `CHUNK_SIZE = 120` |
| 哈希 | `hashContents()` | 对候选文件算 MD5，写回 `content_hash` | `HASH_BATCH_SIZE = 24` |
| 分类 | `classifyContents()` | 路径规则分类 + 可选画质分析（有预算） | `CLASSIFY_BATCH_SIZE = 60`、`MAX_DEEP_ANALYSIS_PER_SCAN = 600` |
| 建议 | `buildSuggestions()` | `DuplicateRepository.rebuild()` 生成重复组 | — |

- **暂停 / 续扫**：`pause()` 置 `paused=true` 并写设置，各块之间 `awaitIfPaused()` 轮询等待；`resume()` 若任务已结束则重新 `start(force=true)`。
- **门禁**：`evaluateGate(force)` 依次判断权限、充电、Wi-Fi、存储（`MIN_FREE_STORAGE = 300MB`）。充电 / Wi-Fi 判断失败时**不拦**（返回 null 视作未知），避免误报。`force=true` 跳过条件门禁但仍有权限 / 存储硬门槛。
- **状态持久化**：每阶段 `MutableStateFlow.update` 推进 `ScanState(status, phase, processed, total, ...)`；完成写 `scan_state` 表和 `operation_log`。
- **错误映射**：`SecurityException → PERMISSION_DENIED`、`IOException → STORAGE_FULL`、`SQLiteException → DATABASE_FAILED`。

## 6. 重复检测与清理闭环

**检测**（`DuplicateDetector`，两类独立依据）：

1. **EXACT 完全重复**：`content_hash`（MD5）一致，不看文件名。
2. **BURST 相似连拍**：同目录、拍摄时间相差 3 秒内、画幅比例接近、体积接近。

推荐保留策略：**分辨率优先 → 体积次之 → 拍摄时间更早优先**，并排除已有编辑记录的文件。结果由 `DuplicateRepository.rebuild()` 持久化到 `duplicate_group`，记录 `keep_media_id`、可释放空间与可解释依据。

**清理**（`TrashRepository`）——安全是第一位：

```
预览(DuplicateReviewActivity) → 二次确认(ConfirmSheet)
→ copy 到 filesDir/trash（先复制成功才继续）
→ MediaStore.createDeleteRequest(API30+) / RecoverableSecurityException(API29) 请求系统授权
→ 用户拒绝 → abortPending 回滚回收站副本
→ 结果页(CleanupResultActivity) 可 restoreBatch 撤销
→ 保留期(trashRetentionDays) 到期 → purgeExpired 永久删除
```

## 7. 搜索链路

`SearchActivity` → `SearchViewModel` → `SearchRepository`：

- `NaturalLanguageParser`（纯规则、离线）把查询拆成时间 / 类型 / 大小 / 方向 / 对象条件，能解释成标签供用户增删；解析不出的词作为普通关键词。
- `SearchRepository` 组合 `MediaIndexRepository` + `AppRepository`，结果分组返回（含"暂未覆盖的来源"说明），并记入 `search_history`（只存关键词）。
- 结果列表 `rvResults` 必须在 XML 配 `app:layoutManager`，否则有数据时也不显示（历史踩坑）。

## 8. 跨模块路由：`AppActions`

- 路由表集中在 `core/common/route/AppActions.kt`：12 个 `OPEN_*` Action + `EXTRA_*` 参数键 + `Tabs` / `Sections` 常量。
- `open(context, action, configure)` 的实现要点：先构造**隐式 Intent**（保留"只认 Action"的解耦），再用 `PackageManager.queryIntentActivities` 在**当前应用内**解析出组件并 `setClassName` 显式启动——规避国产 ROM 对隐式 Intent 的拦截，同时避免 Action 撞名跳到第三方应用。
- 新增页面必须在目标模块 `AndroidManifest.xml` 声明对应 intent-filter，否则 `open()` 返回 false，调用方需要兜底（常见做法：跳转到所属 Tab）。
- `SystemPages`（`core/common/route/SystemPages.kt`）封装跳系统设置页（通知使用权、使用情况、生物识别录入、应用详情等）。

## 9. 能力检测与诚实文案

- `Capability`（枚举）描述一种设备能力；`CapabilityDetector.detect(context, capability)` 返回 `CapabilityResult`，含 `CapabilityStatus`（AVAILABLE / NEEDS_PERMISSION / DEVICE_LIMITED / PROCESSING / UNAVAILABLE）与**来自真实检测**的 `detail` / `impact` / `alternatives`。
- `CapabilityCode` 是弹窗错误码（如 `CAPABILITY_OS_LIMIT`、`CAPABILITY_LOCAL_RULE_ONLY`），弹层 `LingmouResponseSheet` 只负责渲染检测结果，**禁止用通用猜测话术**。
- 首页 13 条能力入口（`HomeFragment.capabilityEntries()`）按状态显示 `CapabilityBadge`；不可用时弹解释层，提供"授权 / 替代方式 / 重新检测 / 关闭"动作，不会循环弹窗。

## 10. 加密与保险箱

- `CryptoBox`（`core/data/crypto/`）：Android Keystore 中的 AES/GCM 密钥，不可导出。
- `VaultRepository`：条目密文 + 加密索引 + 加密操作日志都落在应用私有目录 `filesDir/vault/`；明文文件名不落普通文件。
  - 导入只复制加密副本，不改原文件；移出先写解密副本到用户 SAF 位置。
  - 导出为 LMV1 格式并用同一密钥加密；密钥失效（卸载 / 清数据 / 换机 / 重置凭据）时不可恢复。
- `DeviceAuth`（`core/ui/security/`）：三级降级——`BiometricPrompt` → `KeyguardManager` 系统凭据 → 无锁屏则拒绝。解锁状态只在内存，进程被杀后需重新验证。

## 11. 设计系统与多机型适配

- 主题：Material3 深色沉浸式，页面底色 `@drawable/core_ui_bg_page`（深海蓝渐变 + 紫光晕）。令牌见 `core/ui/res/values/colors.xml`、`dimens.xml`、`themes.xml`。
- 公共布局：`core_ui_top_bar`、`core_ui_section_header`、`core_ui_chip_filter`、`core_ui_text_tab`；自绘控件 `RingProgressView`、`SquareImageView`、`EmptyStateView`、`EdgeReleaseHorizontalScrollView`。
- 安全区：`BaseActivity` 关闭 `decorFitsSystemWindows`，按 `systemBars() | displayCutout()` +（API30+）`ime` 计算内边距，叠加在根布局原始 padding 之上。`MainActivity` 单独重设 insets，只避让系统栏，避免键盘压缩列表。
- 尺寸分档：`values-sw600dp`（平板）、`values-w340dp`（极窄屏）、`values-w370dp`、`values-w430dp`；字号全部 `sp`，自定义 View 一律 dp→px。
- 弹层 / Toast：`ConfirmSheet`（确认 / 危险变体 / 关注块）、`LingmouResponseSheet`（能力解释）、`AppToast`（自绘，同时只留一条）。

## 12. 常见坑（来自真实踩坑记录）

| 现象 | 根因 | 规避 |
| :--- | :--- | :--- |
| 页面点击无反应 | 纯隐式 Intent 被国产 ROM 拦截，或页面未注册 intent-filter | 一律用 `AppActions.open()`；新页面注册 action |
| 跨 Tab 后目标页整页空白 | `setCurrentItem(index, false)` 不走 PageTransformer，目标页停在 `alpha=0` | 统一 `setCurrentItem(index, true)` |
| 键盘弹出后列表被压成 0 高 | `BaseActivity` 把 ime inset 垫给根布局 | 搜索 / 列表页在 `MainActivity` 重设 insets 只避让系统栏 |
| 搜索无结果区始终空白 | `rvResults` 缺 `layoutManager` | XML 加 `app:layoutManager`；检查空态 / 错误态互斥 |
| 冷启动崩溃 `ACCESS_NETWORK_STATE` | 代码读网络状态但清单未声明 | 清单已声明；`isOnWifi()` 返回 `Boolean?`，取不到就不拦 |
| 缺 `layout_height` 运行时崩溃 | 批量把 `layout_height` 替换成 `minHeight` | 改 XML 后做结构审计（有 width 必须有 height） |
| Glide 在 `onDestroy` 抛异常 | `Glide.with(view)` 在销毁阶段调用 | 用 applicationContext 级 RequestManager |
| 横滑标签栏误切页 | 横向滚动与 ViewPager2 抢手势 | `EdgeReleaseHorizontalScrollView` 在边界放行切页手势 |
