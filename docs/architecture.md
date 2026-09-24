# 自动兼容架构

## 不变量

sidekick-tool 把发现引擎与 Hook 行为完全分开。解析包不导入 libxposed；Hook 包只消费经过验证的 `ResolvedFeature`。任何错误都必须满足：

- 不阻止目标应用启动；
- 不把第一个候选当答案；
- 不因一项失败停用其他独立功能；
- 不在候选不存在时显示“已加载”；
- 不用 `versionCode`、版本名或混淆名决定兼容性。

## 启动与缓存

1. Modern API 模块只在作用域包主进程 Hook 稳定的 `Application.attach(Context)`。
2. 后台线程读取 base APK 和全部 split APK。
3. `ApkIdentity` 流式计算每个 APK 文件的实际 SHA-256；Android 安装文件不可变，因此路径、长度和 mtime 只作为内容哈希的本地复用键。
4. 最终缓存命名空间由包名、`versionCode` 和全部 APK 内容摘要构成。升级、降级、拆分包或同版本重打包都会进入新命名空间。
5. 缓存内容保存各角色方法的描述符、签名和静态标志；使用前由目标 ClassLoader 在不初始化类的前提下复核。

`versionCode` 只出现在缓存键和诊断字段中，没有兼容放行分支。

## 平台合同与八条目标解析链

每个 APK 来源只创建一个 `DexKitBridge`。引擎先用 `batchFindMethodUsingStrings` 同时查找：

- 照片后处理语义；
- 回执主入口语义；
- 回执编排语义。

如果某设备上的批量 API 自身失败，单组精确字符串查询只作为等价降级路径；后续结构验证不放宽。系统定位和 Wi‑Fi 使用 Android 公开 API 合同，其余八项功能均有独立目标解析器并分别记录异常。

### 系统定位与腾讯定位

系统定位只验证并 Hook `LocationManager.getLastKnownLocation`、`Location.getLatitude` 与 `Location.getLongitude` 三个公开平台方法。坐标必须为有限数且处于合法范围，否则即使开关打开也保持原结果。

腾讯定位解析器验证 SDK 管理器中的四个请求重载、`removeUpdates` 和最后位置结果。它以 Java 动态代理包装监听器和位置接口，保持注册/移除时的对象对应关系；POI 支持时一并替换名称与地址。生产源码不保存定位实现类名。

### 快捷菜单、Wi‑Fi、水印与平板模式

- 快捷菜单验证 TopBar 的全部七个 `setButton` 重载、布局完成回调和主界面结果回调；右按钮查询方法由 setter 调用图中的 `(int) -> TextView` 唯一关系得出。逻辑按钮号 8 是稳定 UI 协议常量，不是混淆名称。
- 地图选点默认打开**模块 App 自己的选点页**（`MapPickerActivity`，在模块 App 进程内用 WebView 加载腾讯 H5 选点页），但**是否接管由使用者决定**：模块 App 把「启用开关」与「Key 是否填好」折算成一个布尔量发布到远程偏好（`map.pick.enabled`），快捷菜单的按钮只读这个值——旋钮开着就打开模块 App 的选点页，关着（或读不到）就照旧打开目标自带的选点页，模块 App 拉不起来时同样回退。目标进程读不到模块 App 的私有存储，也不该去猜。地图、网络请求与使用者自填的 Key 全部留在模块 App 进程：目标进程不加载地图 SDK、不发这些请求、也拿不到 Key。选中的点写成一条远程偏好请求（`map.pick.request`），由 `hook/MapPickReceiver` 在目标进程内按与手填完全相同的事务落库并记入历史，随后刷新已打开的快捷菜单；已应用的请求戳记写在目标进程自己的存储（`map.pick.applied`），否则每次重启都会重复应用同一次选点。请求键**必须只存在于远程偏好**：按键读取时目标进程自己的存储优先于远程存储，若请求也被持久化在目标进程内，旧坐标会把新选的点遮住；`map.pick.enabled` 同理。目标自带的选点页因此既是回退路径，也是开关关闭时的唯一路径，组件是**候选列表**而不是一个常量：先试历史已知的 `ShareLocationActivity`，再试目标清单里声明、且名字同时含 "location" 与 share/pick/select/choose 的 Activity（`hook/MapPicker.java`）。清单枚举用的是自身包名，不需要任何权限；过滤条件刻意收窄，因为猜错会在目标里打开无关界面。全部失败时不静默：提示改用「手动编辑」录入坐标。
- Wi‑Fi Hook 同时处理 `WifiManager.getConnectionInfo()` 与 `WifiInfo` 的 SSID/BSSID/MAC 公开 getter；Android 11+ 优先用公开 `WifiInfo.Builder` 返回一致对象，始终不写 `mWifiSsid` 等私有 ROM 字段。读取真实 Wi‑Fi 时使用线程内旁路。为消除"连得上、搜不到"这一现实里不可能的自我矛盾，同一功能还接管 `WifiManager.getScanResults()`：若扫描列表里没有配置的 BSSID，就补一条与连接对象同源（共享平台 SSID 持有对象、频率与信号强度取自连接）的条目；构造不出完全一致的条目时**不注入**，只记录原因。
- `WifiInfo.Builder` 只能设置 SSID、BSSID、网络号、信号强度、安全类型与订阅号，其余字段会保持默认值（无 supplicant 状态、链路速率 0、地址 0），这本身就是未改动设备不可能出现的样子。因此替换对象构造完后由 `hook/WifiInfoFidelity.java` 逐字段把原对象其余状态搬过去，每个字段独立 try/catch：隐藏 API 策略拒绝的字段记为"受限"并显示在诊断面板，而不是用猜测值填补。
- 水印验证企业管理 API 的无参 boolean 边界。
- 平板模式要求 Application 静态判定和服务实例判定同时存在，作为两次 Hook 的单项事务。
- 背景模糊走 Android 12+ 的**跨窗口模糊**：在模块自己那个弹窗的窗口上设 `FLAG_BLUR_BEHIND` 加模糊半径（`setBlurBehindRadius`，单位是**像素**，官方建议后向模糊 20 px、上限 150 px，这里用 48 px），由系统合成器负责，模糊的是**窗口背后的整个屏幕**。模块的界面是它唯一描述的对象 —— 目标 Activity、它的 decor view 和视图树都不被触碰，因此开关打开期间没有任何东西可供遍历视图树的人发现，关闭弹窗后也不留残留，不需要清理代码。是否真的模糊不由本模块决定：低端 GPU 的机型可能整体不支持，省电模式等系统状态也会临时停用，所以先查 `WindowManager.isCrossWindowBlurEnabled()` 再决定是否设标志；不可用时由暗淡度承担拉开层次的作用，并把结论写进内存诊断日志（面板的"最近诊断日志"里会直接说明是"已生效"还是"不可用"）。1.0.2 早期实现曾用 `decorView.setRenderEffect()` 直接给宿主挂模糊效果，已按上述方式重做。

### 照片

要求静态 `Bitmap(Bitmap, object)`，且第二参数类型含至少 1 个 Bitmap 字段、1 个 String 字段与 3 个 int 字段；`camera_capture` 角色另要求声明类调用 `ImageView.setImageBitmap`。

`BitmapFactory.decode*` 与 `Bitmap.getWidth/getHeight` 只被记录为诊断证据（写入 `evidence`），**不参与候选的通过与否决**。最终只 Hook 该唯一入口。

### 回执

两个 `boolean(Message)` 方法必须属于同一大型 Handler.Callback 类；编排方法调用主入口，主入口调用稳定的 `ConversationService.SendAck(Message)`。解析器还从稳定企业能力 API 的调用关系寻找其运行时模型判定，并验证自动位置 ACK 与前台位置 ACK。七个 Hook 作为一个安装事务。

### 防撤回

不搜索混淆名称。解析器从回执编排方法的调用列表中找到：

1. 调用 `Message.getInfo()` 的静态 Message 判定；
2. 同类中读取 protobuf Message int 字段并调用 int 判定的 protobuf 判定；
3. 同类中调用至少两个 protobuf 判定和一个 int 判定的实例方法。

声明类还必须满足小型类的字段/方法范围、父类和接口结构。模型侧撤回标志 getter 从实例判定的调用链唯一推导，仅用于复核候选、不额外 Hook。三个 Hook 必须完整唯一。

> 历史说明：1.0.2 之前该功能还有第四个 Hook，往消息列表项里插入一个带 `app.revoke.badge` 标签、"已撤回"文案和橙色圆角背景的 `TextView`。它是模块自己造出来的视图——标签、颜色、字符串目标应用都不会产生——任何遍历视图树的东西都能一眼找到保留下来的撤回消息，而这个功能的要点只是"消息还在"。徽标与它的 Hook 已一并删除，功能不再改动目标的视图树。

### 语音转发

解析器从稳定的 `MessageListBaseItemView.getMessageItem()` 返回类型推导消息模型，并验证该视图存在把同一模型作为第二参数且调用其多个方法的绑定入口。候选方法还必须：

- 声明在 `getMessageItem()` 的返回类型上；
- 为无参实例 boolean 且为 `final`；
- 调用已发现的撤回状态实例判定；
- 调用两个稳定的名片消息判定（`isNameCardLinkMessage` / `isNameCardStackLinkMessage`）；
- 使用 int 字段。

安装前的反射复核额外要求：`getMessageItem` 的声明类等于 `MessageListBaseItemView`、撤回状态判定为无参 boolean，且其声明类是候选方法声明类的父类型。

> 历史说明：1.0.0 曾额外要求候选方法"同时包含 13、36、147、154 四个数字常量"、所在类实现 `IMessageObserver`、并落在特定字段/方法数量区间。这三条约束在 1.0.1 已全部移除，请勿据旧描述推断当前行为。**数字常量匹配现已在代码中彻底不存在**（相关的 `DiscoveryContext.filterUsingNumbers` 已删除）；`DiscoveryRules.MESSAGE_OBSERVER` 仍保留为互操作边界常量，但当前无任何解析器引用它。

## 唯一性、反射和 Hook 回执

同一功能跨 base/split 汇总后的完整角色集合必须只有一个。任一 APK 来源无法扫描时，不利用不完整搜索空间判定唯一。10 项功能当前请求 **45** 个 HookHandle（逐项期望值见 [兼容性状态](compatibility.md) 与 `hook/CompatibilityCoordinator.java` 的 `expectedHookCount`）；随后再次检查：

- 方法是否真实存在；
- 返回值、参数和 static 标志；
- 多角色是否属于应有的同一声明类；
- 接口、父类、字段数和方法数；
- 语音模型的稳定 getter 与继承方法。

Hook 层逐功能创建事务。每次 `intercept` 返回的 HookHandle 必须指向请求方法；只有所有角色都成功时才保留 handles。失败会反向 unhook 已安装角色，最终报告实际数量为 0。

## 宿主本地数据

功能配置只在企业微信进程内生产和消费，不再通过跨应用 ContentProvider 往返模块进程。**唯一例外是地图选点**：模块 App 写不了目标进程的私有存储，所以选点结果以一条远程偏好请求（`map.pick.request`）进入目标进程，再由目标进程自己按同一事务落库；落库之后，数据仍然只存在于目标进程内。

- 自动扫描与快捷菜单总开关仍来自 Modern API 远程偏好；
- 位置、Wi-Fi、功能开关及最多 7 条历史写入企业微信自身的私有 SharedPreferences，并由宿主实时读取；
- 企业微信内选图写入宿主私有暂存文件，只有大小与 Bitmap 边界校验通过后才替换正式照片；
- 运行时诊断只在内存中持有，用户点击“诊断中心”时由快捷菜单直接渲染；**同一份数据有两种呈现**：屏幕上是由 `hook/DiagnosticCenterView.java` 画的状态卡与分节卡片（绿/黄/红状态片，一屏内先看到"是否正常"），`导出日志` 写出的则是 `hook/DiagnosticPanel.java` 渲染的行式文本加完整 JSON（可 grep、可 diff）。两者都不自己做判定：安装状态、坐标一致性、扫描列表结论等规则集中在 `hook/DiagnosticSummary.java`，另有单测钉住"两边的坐标一致性结论必须一致"，避免屏幕与文件各说一套；
- 面板上的「导出日志」是**唯一一处由用户主动触发的写盘**，写出面板文本加底层 JSON，依次尝试 MediaStore 下载集合（Android 10+，不需要权限）、公共下载目录、宿主外部私有目录，三处都失败才回退到剪贴板；
- 诊断本身从不自动落盘，也不投递给模块进程；导出的文件在用户自己选定的位置，删不删由用户决定；
- 诊断日志同样只在内存中，固定容量环形缓冲（`hook/DiagnosticLog.java`，96 条），超出丢弃最旧一条，只保留字符串；
- 目标私有目录内的存储名一律不含模块标识（`local.feature_state.v2`、`local.media_state.v1`、`local.resolver_cache.v10`、`local.apk_digests.v1`、`local_media/`、`local_capture/`），因为该目录对目标进程自身是可枚举的；升级时做一次性迁移并删除旧名条目；
- 所有设置键、历史和诊断都有白名单或大小限制；
- 目标进程内没有任何网络调用，也没有上传代码。唯一的 `INTERNET` 权限属于模块 App，且只为地图选点页联网（请求只发往 `apis.map.qq.com`、`mapapi.qq.com` 与腾讯地图瓦片域名）；地图 Key 由使用者自填，只保存在模块 App 私有存储里，仓库与 APK 都不含 Key。

诊断包含目标版本、完整 APK 指纹、候选状态、方法描述符、证据摘要、实际/预期 Hook 数，以及**每项功能的运行期命中次数**（`hook/RuntimeTally.java`）——已安装只说明 Hook 挂上了，命中次数才说明替换分支真的被走到过。面板上的"重新检测"只重跑解析（缓存描述符会对着实时类加载器重新加载与校验），不会二次安装 Hook：首次安装的 Hook 仍在生效，重复安装会在同一方法上叠一层。诊断不含消息、联系人、账号、路径或公司数据。诊断字段变化时同步提升 `schema`（当前 6）。

## 扩展准则

- 新功能必须有独立 resolver、反射验证、Hook 事务和诊断结果。
- 新规则至少覆盖两个发生过混淆迁移的本地样本。
- 仓库只保留规则与验证器，不保留样本或生成报告。
- 上游结构重大变化时应安全停用并通过本地报告收集新证据，而不是添加宽松猜测。
