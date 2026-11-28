# XAPK 安装器 · 产品与设计规格 v2

> 负责人：总指挥（Claude，规划 / 前端实现 / 视觉 / 验收）。后端实现：Codex。平台评审：另一个 Codex 会话。
> 本文件是验收依据。实现与本文不一致时，以本文为准；要偏离先在回执里说明理由。

## 0. v2 修订（2026-11-28，优先于下文冲突条文）

依据平台评审（AOSP 源码与官方文档），总监采纳以下改动：

1. **输入一次性缓存**：首次打开 Uri 时流式复制到私有缓存，之后用 `ZipFile` 读同一份文件；不再二次打开 Uri（§4.1）。
2. **格式范围**：APK、XAPK v1/v2、SAI 导出的 APKS、明文 APKM、内含单一一套 APK 的 ZIP。bundletool 多变体 APKS（含 `toc.pb`）暂不支持，明确提示。安装身份以 APK 本体为准（§2）。
3. **默认拆分**：保留全部非 ABI split，只剔除不兼容的 ABI，base 与各 feature 用同一 ABI。v1 的拆分明细只读，不提供手动增减（§5.2、§7.3）。
4. **会话可恢复**：持久化会话记录；确认 Intent 只由可见 Activity 启动；离开后回来显示「继续安装」；提交后不能本地取消，返回键直接离开（§4、§7.4）。
5. **不请求免确认安装**（不设 `USER_ACTION_NOT_REQUIRED`）；`openWrite` 传长度，`fsync` 并关闭后再提交。
6. **OBB**：去掉 `MANAGE_EXTERNAL_STORAGE`。≤ API 29 申请存储权限直写；≥ API 30 直接尝试，失败导出到 `Download/XAPK-OBB/<pkg>/` 并在结果页说明（§6）。
7. **预检**：签名不同只警告，由系统裁定；新增目标 SDK 过低阻断（本机 ≥ 34 且目标 < 23，或本机 ≥ 35 且目标 < 24）。主按钮不再出现「卸载旧版」「降级安装」，改为「仍要安装」（§5.3）。
8. **结果页**：只有系统返回签名不兼容（`INSTALL_FAILED_UPDATE_INCOMPATIBLE` / `SHARED_USER_INCOMPATIBLE`）时才提供「卸载旧版」，并先弹窗说明会清除数据。`STATUS_FAILURE_ABORTED` 显示「安装已中止」（§5.4）。
9. **端到端安装测试是发布验收**：API 34 真 split XAPK、API 24 单 APK、提交后离开再回来续装（§8）。

## 1. 目标

一个手机端 App，打开 `.xapk` 文件后直接完成安装，不需要电脑、不需要 root、不需要 adb。

- 用户路径：文件管理器 / 浏览器下载完成 → 点文件 → 选「XAPK 安装器」→ 看到应用信息 → 点「安装」→ 系统确认 → 完成 → 「打开」。
- 也能从 App 内「选择安装包」进入同一流程。
- App 本身不申请网络权限（不联网，作为卖点写进 README 和关于页）。

## 2. 支持的格式

| 格式 | 结构 | 处理 |
| --- | --- | --- |
| `.xapk` v2 | zip：`manifest.json`（`split_apks: [{file,id}]`、`package_name`、`name`、`version_code`、`version_name`、`min_sdk_version`、`target_sdk_version`、`expansions`）、`icon.png`、若干 apk、可选 `Android/obb/...` | 按 manifest 选择 split，PackageInstaller 会话安装；OBB 见 §6 |
| `.xapk` v1 | zip：manifest 无 `split_apks`，只有一个 `<package>.apk`，可能带 `expansions` | 单 apk 会话安装 + OBB |
| `.apks` | zip：`base.apk` + `split_*.apk` / `splits/*.apk`，可能有 `meta.sai_v*.json` 或 `toc.pb` | 收集全部 `.apk` 条目，按文件名分类 |
| `.apkm` | zip：`info.json` + 若干 apk | 同上；不是 zip（加密）时报「不支持加密的 APKM」 |
| `.zip` | 内含 apk | 同 `.apks` |
| `.apk` | 单个 apk | 单 apk 会话安装 |

manifest 缺失或字段缺失时，信息一律从 base apk 读（`PackageManager.getPackageArchiveInfo`，设置 `sourceDir/publicSourceDir` 后取 label 和 icon）。
判定 base：manifest 中 id 为 `base` 的条目 > 文件名 `base.apk` > `<package>.apk` > 唯一不带 `split` / `config.` 的 apk。

## 3. 技术约束

- Kotlin、Jetpack Compose、Material 3，单 `app` 模块，Gradle Kotlin DSL + version catalog。
- `minSdk 24`，`targetSdk`/`compileSdk` 用当前稳定的最高版本（35 或 36），JDK 17 工具链。
- applicationId：`io.github.kazewwk.xapkinstaller`。
- 依赖只用 AndroidX / Compose / kotlinx-coroutines / kotlinx-serialization（解析 manifest）以及测试库和截图测试库。不加 DI 框架、不加网络库、不加分析/广告 SDK。
- 权限：`REQUEST_INSTALL_PACKAGES`、`QUERY_ALL_PACKAGES`、`REQUEST_DELETE_PACKAGES`（签名冲突时卸载旧版）、`READ/WRITE_EXTERNAL_STORAGE`（`maxSdkVersion=29`，仅 OBB）、`MANAGE_EXTERNAL_STORAGE`（仅 Android 11+ 且安装包含 OBB 时才去申请）。不申请 `INTERNET`。
- 包可见性：申请 `QUERY_ALL_PACKAGES`。本 App 不上架 Google Play，需要它来判断目标包是否已安装、版本高低和签名是否一致（§5.3）。只在预检时按包名调用 `getPackageInfo`，不枚举、不上传任何已安装应用列表。

## 4. 架构

```
app/src/main/java/io/github/kazewwk/xapkinstaller/
  MainActivity.kt              单 Activity，处理 VIEW/SEND intent 与 SAF 结果
  InstallStatusReceiver.kt     PackageInstaller 回调（exported=false，显式 Intent，PendingIntent FLAG_MUTABLE）
  core/archive/                ArchiveReader：流式枚举 zip 条目、读 manifest/icon、抽取 base apk
  core/manifest/               XapkManifest 解析（v1/v2，容错）
  core/split/                  SplitClassifier（base/feature/abi/density/lang/unknown）、SplitSelector（默认选择）
  core/install/                InstallSession（写入、进度、取消、提交）、InstallStatus 映射、ObbCopier
  core/device/                 DeviceSpec（SUPPORTED_ABIS、densityDpi、LocaleList、SDK_INT）、InstalledAppInspector
  ui/theme/  ui/home/  ui/pkg/  ui/components/
```

- 纯逻辑（manifest、分类、选择、状态映射、版本比较）不依赖 Android 框架类，放在可 JVM 单测的代码里；`DeviceSpec` 作为参数传入。
- ViewModel + `StateFlow<UiState>`，屏幕旋转与进程内配置变更不丢状态。安装结果从 Receiver 经进程内单例 `InstallEvents`（`SharedFlow`）回到 ViewModel。
- 同一时间只允许一个安装任务。App 启动时 `abandon` 本应用遗留的旧会话（`packageInstaller.mySessions`）。

### 4.1 读取与安装流程（必须流式，不得把整个 apk 读进内存）

1. **解析**：`ContentResolver.openInputStream(uri)` → `ZipInputStream` 单遍枚举条目：记录每个条目的名称与（可得时的）大小；读 `manifest.json`、`icon.png`；把 base apk 抽到 `cacheDir/session/<uuid>/base.apk`（用于 label/icon/版本/签名）。显示确定进度（总字节数来自 `OpenableColumns.SIZE`，未知时用不确定进度）。
2. **预检**（§5.3）。
3. **写入**：再次打开 uri，`ZipInputStream` 遍历，命中已选 split 时 `session.openWrite(name, 0, sizeOrMinus1)` 拷贝，`session.setStagingProgress()` 并上报进度；不再落地中间文件。如果 uri 无法二次打开，回退为先复制整个文件到 cache（复制前检查剩余空间）。
4. **提交**：`session.commit(pendingIntent.intentSender)`。`STATUS_PENDING_USER_ACTION` → 由前台 Activity 启动 `EXTRA_INTENT`（不要在 Receiver 里直接后台启动 Activity）。
5. **OBB**（如有）：安装成功后执行 §6。
6. **清理**：任何结束路径（成功/失败/取消/异常）都删除 `cacheDir/session/<uuid>`，失败时 `abandon` 会话。

SessionParams：`MODE_FULL_INSTALL`、`setAppPackageName`、`setSize(所选总大小)`、`setInstallReason(INSTALL_REASON_USER)`；API 31+ `setRequireUserAction(USER_ACTION_NOT_REQUIRED)`；API 33+ `setPackageSource(PACKAGE_SOURCE_LOCAL_FILE)`。

## 5. 规则

### 5.1 split 分类（按 manifest id，没有 id 时按文件名去掉 `split_` 前缀和 `.apk`）

- `base`：见 §2。
- ABI：`config.armeabi_v7a`、`config.arm64_v8a`、`config.x86`、`config.x86_64`、`config.armeabi`、`config.mips`、`config.mips64`（下划线对应 ABI 名中的 `-`）。
- 密度：`config.ldpi/mdpi/tvdpi/hdpi/xhdpi/xxhdpi/xxxhdpi/nodpi`。
- 语言：`config.<2–3 位语言码>`，可带地区（`config.zh_CN`、`config.pt_BR`）。
- feature：不以 `config.` 开头的非 base split（含 `<feature>.config.xxx` 形式的 feature 配置 split，按其后缀再分类并跟随 feature）。
- 其他 `config.*`：unknown。

### 5.2 默认选择（推荐选择）

- base 必选，不可取消。
- feature 全选。
- ABI：按 `Build.SUPPORTED_ABIS` 顺序取第一个存在的 split，只选一个。存在 ABI split 但无一匹配 → 阻断安装，提示「此安装包不支持本机架构（本机：arm64-v8a）」。
- 密度：选与本机 `densityDpi` 最接近且 ≥ 本机的；没有则选最高的；只选一个（另含 `nodpi` 时一并选）。
- 语言：选与设备 `LocaleList` 任一语言匹配的（`zh_CN` 匹配 `zh`），外加 `en`；一个都没匹配时全选。
- unknown：全选。
- 「高级」里允许手动勾选/取消非 base split；有「恢复推荐选择」。

### 5.3 预检（显示在详情页的状态横幅，按优先级只显示最严重的一条，其余放进信息卡）

| 条件 | 级别 | 文案（zh） | 安装按钮 |
| --- | --- | --- | --- |
| `minSdk > SDK_INT` | 阻断 | 需要 Android {x} 及以上，本机是 Android {y} | 禁用 |
| ABI 不匹配 | 阻断 | 此安装包不支持本机架构（本机：{abi}） | 禁用 |
| 已安装且签名不同 | 阻断 | 签名与已安装的版本不同，需要先卸载旧版（会清除该应用数据） | 换成「卸载旧版」 |
| 已安装且版本更高 | 警告 | 将降级：已安装 {old}，安装包 {new}。系统可能拒绝 | 「降级安装」 |
| 剩余空间不足（所选 split 总大小 × 2 + OBB） | 警告 | 存储空间可能不足：需要约 {n}，可用 {m} | 可点 |
| 已安装且版本更低 | 信息 | 更新：{old} → {new} | 「更新」 |
| 已安装同版本 | 信息 | 已安装相同版本，将重新安装 | 「重新安装」 |
| 未安装 / 无法确认 | 信息 | 新安装 / 无法确认是否已安装 | 「安装」 |
| 未授予安装未知应用权限 | 警告（单独卡片，与上面并存） | 需要允许「安装未知应用」 | 「去开启」，返回 App 后自动重新检查 |

### 5.4 安装结果映射（`EXTRA_STATUS`）

| 状态 | 标题 | 说明 | 建议操作 |
| --- | --- | --- | --- |
| `STATUS_SUCCESS` | 安装完成 | {app} {version} | 「打开」（有启动入口时）、「完成」 |
| `STATUS_FAILURE_ABORTED` | 已取消安装 | 你在系统确认时取消了安装 | 「重试」 |
| `STATUS_FAILURE_BLOCKED` | 安装被阻止 | 系统或设备管理策略阻止了安装 | — |
| `STATUS_FAILURE_CONFLICT` | 与已安装应用冲突 | 通常是签名不同或包名冲突 | 「卸载旧版」 |
| `STATUS_FAILURE_INCOMPATIBLE` | 与本机不兼容 | 系统版本、架构或拆分组合不匹配 | — |
| `STATUS_FAILURE_INVALID` | 安装包无效 | 文件损坏或拆分不完整 | — |
| `STATUS_FAILURE_STORAGE` | 存储空间不足 | 清理空间后重试 | 「打开存储设置」 |
| `STATUS_FAILURE_TIMEOUT`（API 34+） | 安装超时 | — | 「重试」 |
| `STATUS_FAILURE` / 其他 | 安装失败 | 显示 `EXTRA_STATUS_MESSAGE` | 「复制错误详情」 |

所有失败页都有可折叠的「错误详情」（等宽、可选中复制，含状态码、系统消息、所选 split 列表、设备 SDK/ABI）。

## 6. OBB（尽力而为，不得影响 APK 安装）

- 来源：manifest `expansions[]`（`file`、`install_path`），或 zip 中 `Android/obb/<pkg>/*.obb`。
- 目标：`<外部存储根>/Android/obb/<package>/<文件名>`，在 APK 安装成功后复制，单独显示进度步骤。
- Android ≤ 10：申请 `WRITE_EXTERNAL_STORAGE`。Android 11+：先直接尝试；失败再引导开启「所有文件访问权限」并重试（实现方核实 AOSP 对持有 `REQUEST_INSTALL_PACKAGES` 的应用访问 `Android/obb` 的规则，并在回执说明依据和实际行为）。
- 仍失败：复制到 `Download/XAPK-OBB/<package>/`，结果页说明「APK 已安装，但数据包需要手动移动到 Android/obb/<package>/」并给出路径。

## 7. 视觉与交互规格

### 7.1 主题

- Material 3；Android 12+ 使用动态取色，可在设置里关闭（默认开）；低版本或关闭时使用下方品牌色。跟随系统深浅色。
- 品牌色（seed ≈ #2F6FED 蓝）：

| 角色 | 浅色 | 深色 |
| --- | --- | --- |
| primary / onPrimary | #1F5FD1 / #FFFFFF | #B3C5FF / #002B75 |
| primaryContainer / on | #DBE4FF / #001849 | #0E45A8 / #DBE4FF |
| secondary / onSecondary | #575E71 / #FFFFFF | #C0C6DC / #293041 |
| secondaryContainer / on | #DCE2F9 / #141B2C | #404659 / #DCE2F9 |
| tertiary / onTertiary（成功） | #006B5E / #FFFFFF | #82D5C4 / #003731 |
| tertiaryContainer / on | #9EF2E0 / #00201B | #005047 / #9EF2E0 |
| error / onError | #BA1A1A / #FFFFFF | #FFB4AB / #690005 |
| errorContainer / on | #FFDAD6 / #410002 | #93000A / #FFDAD6 |
| surface / onSurface | #F9F9FF / #1A1B21 | #121318 / #E2E2E9 |
| onSurfaceVariant | #44464F | #C5C6D0 |
| outline / outlineVariant | #757780 / #C5C6D0 | #8F9099 / #44464F |
| surfaceContainerLowest…Highest | #FFFFFF #F3F3FA #EDEDF4 #E8E7EF #E2E2E9 | #0C0E13 #1A1B21 #1E1F25 #282A2F #33353A |

- 警告色（M3 没有，自定义扩展色，浅/深）：warning #7A5900 / #F5BF48，warningContainer #FFDEA6 / #5C4200，onWarningContainer #261900 / #FFDEA6。动态取色开启时警告色仍用这一组。
- 字体：M3 默认字阶，系统字体。包名、文件名、错误详情用等宽（`FontFamily.Monospace`）。
- 形状：卡片 16dp 圆角；主拖放区 28dp；应用图标 16dp 圆角（自适应图标照常裁剪）。
- 间距只用 4 / 8 / 12 / 16 / 24 / 32dp。屏幕水平边距 16dp；内容最大宽度 600dp 居中（平板、横屏）。

### 7.2 首页（未选择文件）

自上而下：
1. 顶栏：标题「XAPK 安装器」，右侧溢出菜单：「清理缓存」「关于」。
2. 权限卡（仅在未授予「安装未知应用」时显示）：warningContainer 底色，左侧 24dp 盾牌图标，标题 titleSmall「需要允许安装未知应用」，正文 bodySmall「Android 要求为安装器单独开启这项权限」，右侧 FilledTonalButton「去开启」。
3. 主区域卡（整卡可点）：surfaceContainerLow 底色、28dp 圆角、1.5dp 虚线描边 outlineVariant、最小高度 220dp、内容居中：56dp 圆形 primaryContainer 内 28dp 安装图标 → 16dp → titleLarge「选择安装包」 → 4dp → bodyMedium onSurfaceVariant「支持 XAPK · APKS · APKM · APK」 → 16dp → Button「浏览文件」。
4. 提示行：bodySmall onSurfaceVariant，左侧 18dp 信息图标：「也可以在文件管理器或浏览器里点击安装包，选择用「XAPK 安装器」打开」。
5. 「最近安装」（有记录才显示，最多 10 条，存本地）：标题 titleSmall；每行 ListItem：40dp 图标（应用已卸载时用首字母占位）、应用名、`版本 · 相对时间`、尾部结果标签（成功 tertiary / 失败 error）。

### 7.3 详情页（已读取安装包）

- 读取中：顶部文件名（等宽 bodyMedium，单行省略）+ 线性进度条 + 「正在读取安装包…」。读取失败直接显示失败页样式（§7.5），标题「无法读取安装包」。
- 头部：64dp 图标；右侧 应用名 titleLarge（最多 2 行）、包名 labelMedium 等宽 onSurfaceVariant（单行省略，长按复制并 Toast「已复制包名」）、一行小标签：`v{versionName} ({versionCode})`、格式（XAPK/APKS/…）、有 OBB 时「含数据包」。
- 状态横幅：§5.3 中最严重的一条。颜色：阻断 errorContainer、警告 warningContainer、信息（更新）tertiaryContainer、信息（其他）surfaceContainerHigh。左侧图标 + 文案，阻断/警告带操作按钮时放在横幅内右侧或下方。
- 信息卡「安装包信息」（两列 label/value，label 用 bodyMedium onSurfaceVariant，value 用 bodyMedium onSurface 右对齐）：文件大小、所选拆分大小、拆分 APK（`共 6 个，已选 4 个`）、最低系统（`Android 8.0 · API 26`）、目标系统、本机架构 / 所选架构、OBB 数据包（大小）。
- 「拆分 APK」可展开区（默认收起，标题行右侧显示 `已选 4/6` 和展开箭头）：每行 复选框 + split id（等宽）+ 类型标签（基础/功能/架构/屏幕密度/语言/其他）+ 大小；base 复选框禁用且勾选；区尾 TextButton「恢复推荐选择」。
- 底部固定操作区（surface 底色，顶部 1dp outlineVariant 分隔，内边距 16dp，适配导航栏 inset）：主按钮全宽 56dp 高，文案随状态：「安装 / 更新 / 重新安装 / 降级安装 / 卸载旧版」；缺安装权限时文案「允许安装未知应用」并跳设置。主按钮上方一行 bodySmall 说明总写入大小。

### 7.4 安装中

- 详情页头部保留；横幅、信息卡、拆分区替换为纵向步骤列表（AnimatedContent 交叉淡入 220ms）：
  `准备` → `写入安装包`（线性进度 + `123 MB / 456 MB`）→ `等待系统确认`（提示「请在系统弹窗中点击安装」）→ `复制数据包`（仅有 OBB 时）→ `完成`。
- 步骤样式：已完成 = 20dp tertiary 对勾 + bodyLarge onSurface；进行中 = 20dp 圆形进度 + bodyLarge 加粗 primary；未开始 = 20dp 空心圆 outlineVariant + bodyLarge onSurfaceVariant。
- 底部操作区：写入阶段显示 OutlinedButton「取消」（abandon 会话），其他阶段隐藏。返回键在安装中弹确认对话框「取消安装？」。

### 7.5 结果页

- 成功：72dp 圆形 tertiaryContainer 内 40dp 对勾；headlineSmall「安装完成」；bodyMedium「{app} {version}」；按钮：主按钮「打开」（无启动入口时不显示）、OutlinedButton「完成」（回首页）。OBB 回退到 Download 时，在下方加 warningContainer 卡说明路径。
- 失败：72dp 圆形 errorContainer 内 40dp 叹号；headlineSmall 标题与 bodyMedium 说明见 §5.4；建议操作按钮；TextButton「复制错误详情」；可折叠「错误详情」等宽框（surfaceContainerHighest 底，12dp 圆角，最大高度 240dp 可滚动）。
- 取消：72dp 圆形 surfaceContainerHigh 内 40dp 关闭图标；「已取消安装」；主按钮「重试」、OutlinedButton「完成」。

### 7.6 可访问性与适配

- 触控目标 ≥ 48dp；所有图标按钮有 contentDescription；文字对比度 ≥ 4.5:1。
- 字号放大到 200% 时内容可滚动、不裁切、不重叠（截图测试覆盖一张）。
- 用 start/end，不写死 left/right；支持横屏和平板（最大宽度 600dp 居中）。
- edge-to-edge，正确处理状态栏和导航栏 inset。

### 7.7 文案

- 所有文案进资源文件：`values/strings.xml` 英文、`values-zh-rCN/strings.xml`（及 `values-zh`）简体中文。截图以简体中文为准。
- 语气：简短、直接、不用感叹号、不用「亲」之类口语；数字与单位之间有空格（`123 MB`）。

### 7.8 v2 视觉（已实现，截图见 `docs/screenshots/`）

- **环境光**：每页顶部一束柔和的径向光。详情页、安装中取应用图标的主色（高饱和像素加权平均，再收敛到适合发光的明度和饱和度），结果页取成功/错误色，首页用主色加一束 tertiary 侧光。浅色强度 0.20，深色 0.26。顶栏透明，滚动后切到 surfaceContainer。
- **首页**：顶栏左侧品牌标（启动图标字形放在 #3B7BFF→#1A4FBF 渐变方块上）。主卡片 28dp 圆角、半透明 surfaceContainerLow、主色 35% 虚线描边，中心 64dp 主色圆形按钮外套两圈 7%/10% 主色光环；标题 headlineSmall；格式用四个 Accent 标签；「浏览文件」按钮带文件夹图标。权限提示为警告横幅，按钮单独一行靠右，用警告色实心按钮。最近安装用 44dp 图标、相对时间（「12 分钟前」）和带图标的成功/失败标签。
- **详情页**：居中英雄区：96dp 带阴影的图标、headlineSmall 名称、可点按复制的等宽包名、三个固定高度标签。其下三格统计（写入大小 / 拆分 已选/总数 / 最低系统），然后是状态横幅（更新用成功色和上箭头，新版本号加粗）、信息卡、可展开的只读拆分区（按 功能/架构/屏幕密度/语言/其他 分组的标签，语言显示本地化名称；跳过的拆分置灰并带 × 图标）。底部操作区带 28dp 渐隐，内容从下面滑过。
- **安装中**：176dp 进度环包围 100dp 应用图标；下方应用名、当前步骤（主色）与「205 MB / 456 MB · 45%」（等宽数字）；确认阶段显示 Accent 提示横幅；步骤卡用实心对勾 / 进行中小圆环 / 空心圆。
- **结果页**：104dp 应用图标右下角叠加状态徽章（成功对勾 / 错误叹号 / 中止叉），无图标时用大号圆形状态图形；主按钮与「完成」全宽堆叠；错误详情卡可展开，右上角复制按钮。
- **测试标签**：根布局开启 `testTagsAsResourceId`。主按钮 `primary_action`，结果标题 `result_title`，结果主按钮 `result_action`，完成 `result_done`，继续安装 `continue_install`。

## 8. 质量与发布

- 单元测试：manifest v1/v2/缺字段/非法 JSON；split 分类（`config.arm64_v8a`、`split_config.arm64_v8a.apk`、`config.zh_CN`、feature 与 feature 配置）；默认选择（arm64 设备、armv7 设备、x86_64 模拟器、440dpi→xxhdpi、无匹配密度、语言 zh-CN/en/全不匹配）；状态映射；版本比较；用合成 zip 测 ArchiveReader 的条目枚举与 base 判定。
- 截图测试（JVM，Paparazzi 或 Roborazzi，393×851dp、density 2.75、zh-CN）：首页（缺权限/已授权 × 浅/深）、详情（更新 + 含 OBB，浅）、详情（拆分区展开，深）、详情（阻断：架构不匹配）、安装中（写入 45%）、成功、失败（签名冲突，详情展开）、首页 200% 字号。PNG 输出到 `docs/screenshots/`。
- 命令：`./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`，截图测试命令写进 README。
- CI（GitHub Actions）：push/PR 跑单测 + lint + assembleDebug 并上传 debug APK；推 `v*` 标签时用仓库 Secrets（`SIGNING_KEYSTORE_BASE64`、`SIGNING_STORE_PASSWORD`、`SIGNING_KEY_ALIAS`、`SIGNING_KEY_PASSWORD`）构建签名 release，创建 GitHub Release，附 `XAPK-Installer-v{version}.apk` 与 `SHA256SUMS.txt`。缺 Secrets 时 release 任务失败，不发布未签名或 debug 签名的包。
- 端到端（加分项，第二阶段）：CI 启动 API 34 x86_64 模拟器，安装本 App，`appops` 授权安装权限，推入一个由 CI 现场构建的样例 XAPK（独立 sample 模块的 AAB → bundletool 生成 splits → 打包 manifest.json），UiAutomator 点「安装」和系统确认，最后用 `pm list packages` 验证安装成功。
