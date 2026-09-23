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
- Wi‑Fi Hook 同时处理 `WifiManager.getConnectionInfo()` 与 `WifiInfo` 的 SSID/BSSID/MAC 公开 getter；Android 11+ 优先用公开 `WifiInfo.Builder` 返回一致对象，始终不写 `mWifiSsid` 等私有 ROM 字段。读取真实 Wi‑Fi 时使用线程内旁路。
- 水印验证企业管理 API 的无参 boolean 边界。
- 平板模式要求 Application 静态判定和服务实例判定同时存在，作为两次 Hook 的单项事务。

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

声明类还必须满足小型类的字段/方法范围、父类和接口结构。模型侧撤回标志 getter 从实例判定的调用链唯一推导，仅用于徽标复核、不额外 Hook；可见“已撤回”徽标入口则从 `getMessageItem()` 返回模型和视图绑定方法对模型的调用数量推导。四个 Hook 必须完整唯一。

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

功能配置只在企业微信进程内生产和消费，因此不再通过跨应用 ContentProvider 往返模块进程：

- 自动扫描与快捷菜单总开关仍来自 Modern API 远程偏好；
- 位置、Wi-Fi、功能开关及最多 7 条历史写入企业微信自身的私有 SharedPreferences，并由宿主实时读取；
- 企业微信内选图写入宿主私有暂存文件，只有大小与 Bitmap 边界校验通过后才替换正式照片；
- 运行时诊断只在内存中持有，用户点击“查看诊断”时由快捷菜单直接渲染并可复制到剪贴板，既不写盘也不投递到模块进程；
- 目标私有目录内的存储名一律不含模块标识（`local.feature_state.v2`、`local.media_state.v1`、`local.resolver_cache.v10`、`local.apk_digests.v1`、`local_media/`、`local_capture/`），因为该目录对目标进程自身是可枚举的；升级时做一次性迁移并删除旧名条目；
- 所有设置键、历史和诊断都有白名单或大小限制；
- 无网络权限、无上传代码。

诊断包含目标版本、完整 APK 指纹、候选状态、方法描述符、证据摘要和实际/预期 Hook 数，不含消息、联系人、账号、路径或公司数据。诊断字段变化时同步提升 `schema`（当前 5）。

## 扩展准则

- 新功能必须有独立 resolver、反射验证、Hook 事务和诊断结果。
- 新规则至少覆盖两个发生过混淆迁移的本地样本。
- 仓库只保留规则与验证器，不保留样本或生成报告。
- 上游结构重大变化时应安全停用并通过本地报告收集新证据，而不是添加宽松猜测。
