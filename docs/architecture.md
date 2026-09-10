# 自动兼容架构

## 不变量

WorkTune 把发现引擎与 Hook 行为完全分开。解析包不导入 libxposed；Hook 包只消费经过验证的 `ResolvedFeature`。任何错误都必须满足：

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

## 一次批量搜索，四条独立链

每个 APK 来源只创建一个 `DexKitBridge`。引擎先用 `batchFindMethodUsingStrings` 同时查找：

- 照片后处理语义；
- 回执主入口语义；
- 回执编排语义。

如果某设备上的批量 API 自身失败，单组精确字符串查询只作为等价降级路径；后续结构验证不放宽。功能解析器分别运行并分别记录异常。

### 照片

要求静态 `Bitmap(Bitmap, object)`，并同时满足 Bitmap 解码、宽高调用以及第二参数对象含 Bitmap、String、至少三个 int 字段。最终只 Hook 该唯一入口。

### 回执

两个 `boolean(Message)` 方法必须属于同一大型 Handler.Callback 类；编排方法调用主入口，主入口调用稳定的 `ConversationService.SendAck(Message)`。三个角色作为一个安装事务。

### 防撤回

不搜索混淆名称。解析器从回执编排方法的调用列表中找到：

1. 调用 `Message.getInfo()` 的静态 Message 判定；
2. 同类中读取 protobuf Message int 字段并调用 int 判定的 protobuf 判定；
3. 同类中调用至少两个 protobuf 判定和一个 int 判定的实例方法。

声明类还必须满足小型类的字段/方法范围、父类和接口结构。三个目标必须完整唯一。

### 语音转发

解析器从稳定的 `MessageListBaseItemView.getMessageItem()` 返回类型推导消息模型，并验证该视图存在把同一模型作为第二参数且调用其多个方法的绑定入口。候选方法还必须：

- 为无参实例 boolean；
- 调用已发现的撤回状态实例判定；
- 调用两个稳定的名片消息判定；
- 使用 int 字段；
- 同时包含 13、36、147、154 四个数字常量；
- 所在类实现稳定 IMessageObserver，并处于宽松但有限的字段/方法数量范围。

## 唯一性、反射和 Hook 回执

同一功能跨 base/split 汇总后的完整角色集合必须只有一个。任一 APK 来源无法扫描时，不利用不完整搜索空间判定唯一。随后再次检查：

- 方法是否真实存在；
- 返回值、参数和 static 标志；
- 多角色是否属于应有的同一声明类；
- 接口、父类、字段数和方法数；
- 语音模型的稳定 getter 与继承方法。

Hook 层逐功能创建事务。每次 `intercept` 返回的 HookHandle 必须指向请求方法；只有所有角色都成功时才保留 handles。失败会反向 unhook 已安装角色，最终报告实际数量为 0。

## 本地数据桥

注入进程不能写模块私有文件，因此模块提供一个最小的导出 ContentProvider：

- Binder 调用 UID 必须属于模块自身或唯一作用域包；
- `call` 只接收大小受限、结构校验过的诊断 JSON；
- `openFile` 只读暴露用户选择并复制到模块私有目录的单个图片；
- 不提供 query/insert/update/delete；
- 无网络权限、无上传代码。

诊断包含目标版本、完整 APK 指纹、候选状态、方法描述符、证据摘要和实际/预期 Hook 数，不含消息、联系人、账号、路径或公司数据。

## 扩展准则

- 新功能必须有独立 resolver、反射验证、Hook 事务和诊断结果。
- 新规则至少覆盖两个发生过混淆迁移的本地样本。
- 公开仓库只保留规则与验证器，不保留样本或生成报告。
- 上游结构重大变化时应安全停用并通过本地报告收集新证据，而不是添加宽松猜测。
