# Changelog

## 1.0.4

> **本版把两批改动合并到一起。** 版本号用 `1.0.4`——它是 1.0.3 之后的下一个号（1.0.4 此前只有内部构建、未对外发布），这样 GitHub 上不会出现 1.0.3 → 1.0.5 的跳号：地图选点与「启用自建地图选点」开关这两批都收在这一版里。`versionCode` 为 24（内部单调递增，装过内部构建的用户也能直接覆盖安装）。

### 地图选点加开关（含行为变更）

- **「启用自建地图选点」开关**：选点页顶部新增开关，决定企业微信里的「地图选点」按钮走哪条路。开启 → 打开模块 App 里的地图；关闭（或还没填 Key）→ 仍然打开企业微信自带的地图选点页。第一次填好 Key 自动开启，之后可随时关掉，改完立即生效，不需要重启企业微信。
- 开关状态与「Key 是否填好」在模块 App 内折算成一个布尔量，发布到远程偏好 `map.pick.enabled`；快捷菜单只读它，读不到就按「未启用」处理（回退到内置地图），因为目标进程读不到模块 App 的私有存储。该键与请求键一样只存在于远程偏好，避免被目标进程自己的持久化值遮住。
- 升级后由新增的 `PackageReplacedReceiver`（`MY_PACKAGE_REPLACED`，未导出）重新发布一次该标志；模块 App 控制台与选点页每次打开也会重发，避免沿用上一版本留下的旧值。
- 打开哪条路会记进诊断日志（`Location`）：点「地图选点」后能在「诊断中心」里看到是打开了模块 App 的地图，还是回退到了自带选点页。
- 单测 139 → 140（新增 `MapPickValueTest.thePickerIsReadyOnlyWhenTheSwitchIsOnAndAKeyExists`）。

### 地图选点（主体功能，含清单变更）

本批主题是「地图选点」：打卡位置从只能手填坐标，变成可以在真实地图上选点，同时不让地图、Key 和地图请求进入企业微信进程。更早几批（1.0.2～1.0.3）的记录仍在下方 "Unreleased" 标题内。

- **选点界面放在模块 App 里。** 新增 `MapPickerActivity`：在模块 App 自己的 WebView 中打开腾讯 H5 选点页（`apis.map.qq.com/tools/locpicker`），把选中的点回传。企业微信进程既不加载地图 SDK，也不发这些请求，更拿不到 Key。
- **跨进程回传走远程偏好。** 新增 `MapPickValue`（回调与请求共用同一个查询串格式，纯 Java，带单测）、`MapPickClient`（模块 App 侧写入）、`hook/MapPickReceiver`（目标进程侧落库）。请求只使用远程键 `map.pick.request`：按 key 读取时进程内存储优先于远程存储，如果把请求也持久化在目标进程里，旧坐标会把新选的点遮掉。已应用的请求戳记写在目标进程自己的存储（`map.pick.applied`），否则每次重启都会重复应用同一次选点并多写一条历史。
- **选点回传与手填走同一条事务**：`RemoteSettingsBridge.update` 负责落库、写历史、刷新已打开的快捷菜单（`refreshLocationFromStorage`），所以两种入口的结果完全一致。
- **`INTERNET` 权限（本版之前为零权限）。** 这是本批唯一新增的清单权限，只为选点页联网；请求只发往 `apis.map.qq.com`、`mapapi.qq.com` 与腾讯地图瓦片域名。没有遥测，不上传日志，不自动导出。
- **Key 由使用者自填**，保存在模块 App 私有存储 `map_picker.xml`；仓库与 APK 都不含 Key（CI 的 Key 扫描规则不变）。控制台新增「地图选点（腾讯地图 Key 设置）」入口用于首次配置，选点页里也带了同一套说明。
- **`MapPickerActivity` 导出**（`exported="true"`、独立 task、不进最近任务）：快捷菜单在目标进程内，要拉起模块 App 的界面必须导出。它能做的只有显示地图并写 `map.pick.request` 这一个键，已记入 `SECURITY.md` 的已知边界。
- **企业微信自带选点页降级为回退路径**：仅当模块 App 拉不起来时才尝试，原有 `MapPicker` 候选列表与 `onActivityResult` 读取逻辑保留不动。
- 真机验证（Redmi K90 Pro Max / HyperOS 3 / Android 16 / 企业微信 5.0.11）：选点页正常出图、可搜索、可点选，回调带回 `name` / `latng` / `addr` / `city`，落库后位置卡片即时刷新。验证用的 Key 为使用者本人所有，未进入仓库。

### 文档

- `README.md`：新增「地图选点（需要你自己的腾讯地图 Key）」一节；「零权限」表述改为「除地图选点的联网权限外无其它权限」。
- `SECURITY.md`：首段改为如实说明唯一的 `INTERNET` 权限及其流量去向；「已知边界」新增第 4 条，说明导出的选点 Activity 的能力边界。

## Unreleased

尚未发布的维护性改动。前一批只有文档与测试改动；**本批含行为变更**，见"降低在目标进程内留下的可发现痕迹"。

### 降低在目标进程内留下的可发现痕迹（含行为变更）

目标应用的私有目录对目标进程自身是可枚举的，所以这里的每一项都是它随时能读到的东西。本批把模块自己的痕迹从"命名直白 + 落盘 + 跨应用投递"改成"通用命名 + 只留内存"：

- **运行时诊断改为内存持有**，不再写入宿主私有存储。用户点「查看诊断」时由快捷菜单直接渲染 JSON，并提供「复制」按钮复制到剪贴板。诊断字段随之调整：`transferredAtEpochMs` / `configurationAtTransfer` → `renderedAtEpochMs` / `configurationAtRender`，`schema` 由 4 提升到 5。
- **删除跨应用投递**：原先由企业微信进程启动模块的 `MainActivity` 并携带诊断 extra，该链路已整体移除。
- **删除主清单的 `android:forceQueryable="true"`**。它此前是上面那条投递链路的必要前提（Android 11+ 包可见性），而目标应用恰好是 `targetSdk 31` 且未声明 `QUERY_ALL_PACKAGES` —— 也就是说，它让本模块 App 成为目标包查询结果里唯一能被看见的例外。清单中已加注释说明不要再加回来。
- **模块 App 移除诊断接收与导出**：删除 `EXTRA_DIAGNOSTIC_REPORT`、schema/`targetPackage` 校验、CREATE_DOCUMENT 导出流程与 `LocalDataStore`。控制台现在只保留自动兼容扫描开关、企业微信快捷菜单开关、框架连接状态与项目地址。
- **目标私有目录内的存储改名并做一次性迁移**：`sidekick-tool.target-feature-state.v1` → `local.feature_state.v2`、`sidekick-tool.target-runtime-state.v1` → `local.media_state.v1`、`sidekick-tool.resolver.cache.v10` → `local.resolver_cache.v10`、`sidekick-tool.apk.content-digests.v1` → `local.apk_digests.v1`、`sidekick-tool/attendance-photo.bin` → `local_media/photo.bin`、`sidekick-tool-camera/` → `local_capture/`。启动时一次性迁移：功能开关、位置与 Wi‑Fi 资料、历史记录和所选照片会搬到新名并删除旧条目；两个缓存（解析缓存、APK 摘要缓存）直接删除而不迁移，代价是升级后多扫一次。
- **回调徽标的 View tag**：`sidekick-tool.revoke.badge` → `app.revoke.badge`。它挂在目标自己的视图树上，`View#getTag()` 可读。

**未消除的部分**（说明清楚，避免误解）：模块包名 `io.github.lqb9.sidekicktool` 与框架侧 hook id（`sidekick-tool.bootstrap` 等）仍含模块名。前者改名等于更换应用身份；后者只存在于 LSPosed 的记账里，目标进程枚举不到。迁移用的 `LEGACY_*` 常量保留了旧名，可在各安装都迁移过一次后的后续版本删除。


### 文档更正

- `docs/architecture.md`：预期 HookHandle 总数更正为 **45**（原写 38，那是 1.0.0 的数字 —— 当时照片替换的期望值还是默认的 1，1.0.1 提到 8 之后未同步）。
- `docs/architecture.md`：语音转发一节删去已不存在的约束（"13、36、147、154 四个数字常量"、`IMessageObserver`、字段/方法数量区间）。这三条在 1.0.1 已随解析器改写移除，现在候选方法只要求"声明在 `getMessageItem()` 返回类型上、无参实例 boolean、`final`、调用撤回状态判定、调用两个名片判定、使用 int 字段"。
- `docs/compatibility.md`：证据维度列表更正为与离线验证器输出的 7 个 `evidence_dimensions` 一致，并明确**数字常量不是当前生效的证据维度**（原列表仍含"数字常量"）。
- `docs/compatibility.md`：补录一份实测过的 5.0.11 渠道构建（`B062597D6AF8…`，versionCode 81206）：十项合同同样全部唯一命中，说明解析契约不依赖单一构建指纹。
- `docs/architecture.md`：照片管线一节澄清 `BitmapFactory.decode*` 与 `Bitmap.getWidth/getHeight` **只作为诊断证据记录，不参与候选通过与否决**；只有 `ImageView.setImageBitmap` 是硬条件。
- `SECURITY.md`：删除"模块的导出 Provider 在运行时核对 Binder UID"这一与代码不符的表述 —— 模块源码与整个 APK 中均无任何 `Binder.getCallingUid()` 校验。改为如实列出三条已知边界：`XposedProvider`（来自 `io.github.libxposed:service` 依赖的 manifest 合并，本仓库清单不含该组件）不校验调用方身份；`MainActivity` 为启动器入口必须导出，其诊断入参只能做格式校验；以及"清单零权限"不等于"无权限能力"（Hook 回调以目标应用 UID 执行）。
- `README.md`：解析器概述与语音转发描述中删除已不适用的"数字常量"说法。

### 新增

- `scripts/check-release-provenance.ps1`：发布前校验 APK 内嵌 revision 是否等于 `HEAD`、且构建时工作树干净。1.0.1 曾发布一份"内容来自 1.0.1 工作树、内嵌 revision 却指向 1.0.0 提交"的 APK，会使按 revision 取源码的复核流程拿到错误的树。README 的构建章节已说明用法；注意该元数据只在 release 构建中存在（debug APK 被 `packaging.resources.excludes` 剥离）。
- 单元测试从 11 个增加到 **73 个**，覆盖此前无测试的纯逻辑面：
  - `DescriptorContractTest`：全部基本类型、void、对象、数组与嵌套数组参数到 JVM 描述符的映射，以及每个描述符经 `TypeNames` 回载到同一成员。描述符是跨 base/split 的去重键，也被 `invokesDescriptor` 逐字比较，映射错误会静默破坏候选匹配。
  - `CanonicalKeyTest`：`canonicalKey()` 与角色插入顺序无关（同一候选跨 APK 来源必须收敛），并会随 feature 名、角色名或描述符变化而改变（不同候选不得碰撞）。
  - `HookContractTest`：逐功能 Hook 预算与 45 的总数（防止文档数字再次漂移），以及 `HookInstallResult.successful()` 的判据。
  - `PreferenceFallbackTest`（+ `testing/FakeSharedPreferences`）：`PreferenceChecks` 在来源缺失或抛异常时必须返回"关闭"；`LivePreferences` 的三层读取优先级、来源失效时回落到调用方默认值、远程监听保持注册、重挂载时换绑监听，以及 `edit()` 必须拒绝。
  - `ApkIdentityCacheKeyTest`：缓存命名空间（`包名:versionCode:指纹`）与条目键布局（`10.` 前缀 + 命名空间 + `.feature`）；`ResolutionCache` 的存取往返、**存储的 feature 名与请求不一致时拒绝**、以及无法解析的条目被**驱逐**而非反复重读。
  - `ResolvedDescriptorJsonTest`：描述符与角色的 JSON 往返；以及缓存命中的**再校验** —— 成员仍在但返回类型或 static 标志改变时，必须分别抛出 `Cached return type changed for …` / `Cached static flag changed for …`，参数列表变化则在成员查找阶段失败。

### 测试基础设施

- 新增**仅测试期**依赖 `com.vaadin.external.google:android-json`（Apache License 2.0；Android SDK 中 `org.json` 实现的重新打包）。单元测试运行时 `org.json` 由 mockable `android.jar` 提供，其方法体抛 `Stub!`，导致解析缓存与描述符的序列化完全无法测试。已确认该构件**只出现在 `debugUnitTestRuntimeClasspath`，不在 `releaseRuntimeClasspath`**，不进入 APK。曾尝试在测试源集自写 `org.json` 替身，但 AGP 把该包归入 `java.base` 模块、构成分片包而无法编译，故改用此依赖。

### 内部改动

- `CompatibilityCoordinator.expectedHookCount` 由 `private` 放宽为包内可见，以便测试锁定 Hook 预算（无行为变更）。
- `CompatibilityCoordinator` 新增**停滞告警**：解析线程启动后由一个看门狗线程等待，超过 `RESOLVER_STALL_WARNING_MS`（90 秒）仍未结束就记一条 WARN。**不中断、不抢占**解析过程 —— 越过该时间点的解析已经装入了部分 Hook，中途放弃等于把"启动慢"换成"功能只装了一半"；而本地诊断只在解析结束后才写盘，因此没有这条告警时，卡住的解析是完全静默的。阈值取得远高于实测的摘要+扫描耗时，避免在慢设备上误报。
- 删除 `DiscoveryContext.filterUsingNumbers`：1.0.1 已无任何调用点，且它是多份文档误称"数字常量匹配仍生效"的根源。
- 在 `CompatibilityCoordinator.resolverEnabled` 补写文档注释，说明它与 `PreferenceChecks.enabled` 的**有意不对称**（来源不可用时此处返回"启用"：此时所有功能守卫都读 false、扫描不可能改变目标行为，而跑完仍能填出本地诊断；若返回 false，"来源不可用"与"用户手动关闭扫描"将无法区分）。

## 1.0.1

- 避免小米相机把额外拍照中转文件登记进相册：外部相机现在只写入企业微信自身内部目录中的一次性捕获文件，回调前再把所选替换图写入企微原上传 URI，回调结束后精确删除私有捕获文件。
- 私有捕获重定向失败时自动退回原相机路径；若拍照期间关闭替换或所选图片失效，则先把真实拍照结果还原给企微再继续，避免因防相册残留而破坏正常打卡。
- 诊断新增构建 versionCode、私有捕获重定向、回退及精确删除计数；显示版本仍统一为 `1.0.1`。
- H5 打卡调用相机时，仅跟踪本次 `EXTRA_OUTPUT` 指向的企业微信自有 FileProvider 文件或精确 MediaStore 图片条目；FileProvider 图片目录加入 `.nomedia`，MediaStore 条目标记为待处理，企业微信完成读取后再于下次拍照或进程启动时精确删除，且不触碰“其他方式”选择的原图。
- 已知原生行为：企业微信每次拍照本来就会创建并保留 1 个本地上传文件；开启替换后该文件内容会成为所选图片，因此连续拍照会在相册中看到多张相同图片。1.0.1 不额外产生第二份中转照片，也不会在异步上传完成前冒险删除企微原文件。
- 照片诊断新增相机输出 URI 的 scheme/authority（不记录完整路径）以及临时媒体隐藏、待清理、删除和失败计数。
- 修正运行时 DexKit 规则中的 protobuf 内部类二进制名，消除防撤回与语音转发在真机扫描时共同 `NOT_FOUND` 的根因；解析缓存升级到 v10。
- H5 相机路径会在实际发起选择器的 Activity 类上动态安装结果回调 Hook，在 WebView 消费照片 URI 前完成替换；页面恢复阶段仍作为安全回退。
- 针对企业微信 H5 上传选择器新增系统相机 Intent、Activity 结果与恢复阶段的 URI 回写；不影响“其他方式”选择的普通相册图片，并增加对应本地诊断计数。
- 已读回执、防撤回和语音转发取消容易因混淆类依赖缺失而失败的整类反射枚举，改为对已发现方法、稳定视图 getter 与模型关系逐项验证；解析缓存升级到 v9。
- 通用 CameraX/H5 拍照流程新增“拍照完成”和“相机结果返回”双边界替换，同时保留水印管线与原生考勤上传路径；5.0.10/5.0.11 均离线验证为唯一命中。
- 已读回执、防撤回和语音转发的发现阶段改用语义字符串、签名、正向调用链、字段与 `final` 方法结构，不再依赖运行时不稳定的反向调用者和类元数据查询；安装前仍执行反射复核。
- 照片诊断增加 CameraX 调用、文件/位图替换和失败计数，便于直接判断拍照是否经过目标边界；诊断默认只保存在本机。
- 控制台适配系统栏边距并修复诊断导出反馈；解析缓存升级到 v8，安装后会强制重新扫描企业微信。
- 版本名称统一为 `1.0.1`，加入原创的 sidekick-tool 自适应启动图标及各密度回退图标。

## 1.0.0

- 首个正式版本；版本名称由测试阶段的 `0.1.0-alpha.*-debug` 调整为 `1.0.0`，成品 APK 统一命名为 `sidekick-tool.apk`。
- 包含 alpha.9 的渠道包结构回退修复、v4 自动兼容缓存、1.9.9 风格紧凑设置布局以及独立本地诊断。

## 0.1.0-alpha.9

- 修复部分渠道版企业微信 5.0.11 中打卡照片替换、已读回执、防撤回和语音转发同时显示 `NOT_FOUND`：空的 DexKit 批量字符串结果现在会自动回退到单组搜索。
- 为照片管线增加 `BitmapFactory.decodeFile` 调用、签名和参数字段结构发现；为消息功能增加从稳定 `ConversationService.SendAck` 边界沿调用者反向发现，不再要求渠道包保留同一组诊断字符串。
- 解析缓存升级到 v4，安装后会对同一企业微信 APK 重新扫描，避免沿用旧版部分结果。

## 0.1.0-alpha.8

- 企业微信快捷菜单标题改为 `sidekick-tool`，聊天与界面分组展开时显示 `⌄`，收起时显示 `›`。
- 在不改变 1.9.9 功能层级与文案的前提下，将快捷设置和独立控制台统一为紧凑圆角卡片、状态色、版本徽标与高辨识度开关样式。
- 独立应用的 GitHub 项目地址上移到诊断导出按钮之前，并改为高对比度可点击卡片。
- 背景模糊改为对企业微信 Activity 内容层应用 Android 12+ `RenderEffect`，关闭开关或设置对话框时立即清理，同时保留对话框遮罩。
- 重新验证 5.0.10/5.0.11：聊天水印、防撤回、已读回执、语音转发和平板模式均唯一定位；聊天水印改为先执行原方法再覆盖返回值，与 1.9.9 行为一致。

## 0.1.0-alpha.7

- 移除跨应用 `ContentProvider` 设置/照片桥；位置、Wi-Fi、历史记录和替换照片改为直接保存在企业微信自身私有目录，避免 `Unknown authority`，重启进程后仍可读取。
- 企业微信快捷菜单按 1.9.9 的紧凑结构重排：定位、打卡照片替换和 Wi-Fi 各自独立，开启对应开关后才展开摘要和三个操作入口。
- 恢复 1.9.9 的标题、按钮、编辑框、历史记录及聊天/界面功能文字；聊天功能增强和界面兼容设置改为带启用数量的独立折叠组。
- 运行时诊断保存在企业微信本地，仅在用户点击“查看诊断”时显式传给 sidekick-tool 控制台，不自动上传。

## 0.1.0-alpha.6

- 项目、Android 包/模块入口、代码命名、诊断文件、APK 与 GitHub 仓库统一改名为 `sidekick-tool`；仓库改为私有。
- 企业微信快捷菜单的位置区改为接近 1.9.9 的折叠结构：关闭位置模拟时隐藏详情，开启后只显示原生地图选点、历史位置和修改经纬度三个入口。
- 移除快捷菜单内“长按右上角按钮打开本菜单”这一自指开关；入口总开关仍保留在独立 sidekick-tool 控制台。
- 将“保存当前位置”和经纬度输入合并为“修改经纬度”弹窗，并明确它保存的是模拟目标坐标，不读取或保存手机真实位置。
- 位置/Wi-Fi 资料与最多 7 条历史改为同一次远程偏好事务提交；当前进程同步维护历史，并可恢复 alpha.5 已保存但没有历史项的位置。
- 将模块标记为可被目标进程发现，解决 Android 11+ 下目标应用无法在自身清单声明 sidekick-tool Provider 可见性而导致的位置持久化和图片导入失败；Provider 仍只接受企业微信作用域 UID。
- 地图持久化和图片导入/校验错误改为完整对话框，不再被短 Toast 截断。

## 0.1.0-alpha.5

- 独立 APK 首页沿用 sidekick-tool 视觉风格并改为接近 1.9.9 的纵向信息布局，只保留自动扫描、企业微信快捷菜单和诊断导出，底部加入可点击 GitHub 地址。
- 修复企业微信内设置可能一直读取启动时远程偏好快照的问题；注册强监听并让已接受的快捷设置立即作用于当前进程。
- 快捷菜单各开关改为切换即保存；位置/Wi‑Fi 资料保存也会同步对应开关，并显示持久化失败的具体原因。
- Wi‑Fi 从三个 getter 扩展为 `getConnectionInfo()` 返回对象与 getter 双层 Hook；Android 11+ 使用公开 Builder，不依赖 ROM 私有字段。
- 诊断 schema 3 新增远程设置可用性、实时监听注册状态和脱敏的功能/资料完整性快照。

## 0.1.0-alpha.4

- 恢复企业微信内长按右上角快捷菜单，按钮查询方法由运行时调用关系得出。
- 新增系统/腾讯双通道位置模拟、企业微信原生地图选点、手动坐标及 7 条历史。
- 新增基于公开 `WifiInfo` getter 的 SSID/BSSID/MAC 模拟、真实 Wi‑Fi 读取及历史。
- 新增关闭聊天水印和双路径平板模式。
- 已读回执由 3 个 Hook 扩展到 7 个，覆盖能力判定和两条位置 ACK。
- 防撤回事务新增可见“已撤回”徽标绑定，并从调用链发现模型标志 getter 作为 protobuf 标志的安全回退，共 4 个 Hook。
- 离线验证扩展为 10 项独立功能合同；修改型功能仍默认关闭。

## 0.1.0-alpha.3

- 将解析器重构为 DexKit 批量语义种子与六维结构验证。
- 新增照片替换、完整回执保护、防撤回和语音转发四个独立功能。
- 缓存改用 versionCode 与 base/split APK 实际内容 SHA-256。
- 新增逐功能原子 Hook 安装、HookHandle 数量/描述符核验和失败回滚。
- 新增仅限作用域 UID 的本地图片/诊断桥与诊断 JSON 导出。
- 扩展离线验证器；5.0.10、5.0.11 四项功能均唯一命中。
- 明确自动兼容为安全的尽力匹配，未来重大改写时会单项停用。

## 0.1.0-alpha.2

- 添加可重复执行的跨版本离线解析验证器。
- 收紧已读回执与图片链路的语义证据组合。
- 将 base APK 和 split APK 作为一个完整、失败即关闭的候选集合扫描。

## 0.1.0-alpha.1

- 建立 sidekick-tool 品牌与现代 LSPosed API 102 工程。
- 添加基于 DexKit 的语义解析、唯一候选策略、反射复核及 APK 身份缓存。
- 添加默认关闭的实验性已读回执开关。
- 添加图片处理链只读定位器与兼容性文档。
- 添加 GitHub Actions、Dependabot 和二进制/敏感文件防误提交检查。
