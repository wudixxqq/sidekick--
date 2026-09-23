# sidekick-tool

sidekick-tool 是一个 clean-room 编写的现代 LSPosed 模块。它用运行时语义发现代替“版本号 → 混淆类名/方法名”映射，在目标应用升级后安全地重新寻找 Hook 点。

GitHub 仓库为公开仓库；仓库只包含原创 clean-room 源码、规则与测试，不包含企业微信 APK、反编译产物或签名材料。

> 当前正式版本：`1.0.1`。自动兼容是安全的尽力匹配（best effort），不是对所有未来版本的保证；如果目标应用彻底改写实现、语义或调用链，对应功能会保持关闭，不能假装已加载。

## 1.0.1 全功能范围

- 使用 DexKit 2.2.0 的批量字符串搜索，一次取得语义种子，再组合校验参数、返回值、调用链、字段类型和类层级。
- `versionCode` 仅用于缓存命名空间和诊断，不参与功能放行；代码中没有目标版本判断。
- 缓存键为包名、`versionCode` 与 base/split APK 实际内容 SHA-256 的组合。文件元数据只用于复用已计算的内容哈希，不作为 APK 指纹。
- 10 项功能分别发现、验证和安装；任何一项找不到或不唯一，只关闭该项。
- 每项 Hook 以事务方式安装。只有框架返回的 HookHandle 数量、目标方法和预期完全一致才报告成功；中途失败会回滚该功能。
- 本地运行时诊断记录版本、APK 指纹、候选数、方法描述符、证据摘要以及实际/预期 Hook 数，只在内存中生成，可在企业微信快捷菜单内直接查看并复制，不写入磁盘。
- 远程偏好以强监听保持热更新；企业微信快捷菜单中的开关会立即写入并覆盖当前进程快照，不再要求重启才能读取新值。
- 位置资料和历史在同一次事务中写入；会话内也同步更新历史，旧版本留下的现有位置可作为首条历史恢复。
- 功能设置、历史记录和替换照片直接保存在企业微信自身私有目录，不依赖跨应用 Provider；运行时诊断只在内存中生成，既不落盘也不投递给模块进程。
- 运行时诊断不落盘；解析缓存和所选照片保存在企业微信自身的私有目录。应用没有网络权限、遥测或自动上传。
- 使用 LSPosed Modern API 102 和 `META-INF/xposed` 入口、作用域及模块元数据；发现引擎不依赖任何 Xposed Hook API。

独立 sidekick-tool APK 沿用现有视觉风格和 1.9.9 的简洁纵向布局，只保留自动兼容扫描、企业微信快捷菜单开关和运行状态，底部提供项目地址。位置、Wi‑Fi、照片及其他功能配置统一放在企业微信内快捷菜单，避免两套入口状态不一致。

除企业微信内快捷菜单外，修改型功能默认全部关闭：

- 模拟位置：同时覆盖 Android `Location` 和腾讯定位监听器；关闭时折叠详情，开启后提供企业微信原生地图选点、历史位置和修改经纬度三个入口。手动保存的是模拟目标坐标，不采集真实位置。
- 模拟 Wi‑Fi：同时覆盖 `getConnectionInfo()` 返回对象和 SSID/BSSID/MAC 公开 getter，支持宿主进程读取当前 Wi‑Fi 及最多 7 条历史记录，不反射 ROM 私有字段。
- 企业微信内快捷菜单：运行时从 7 个 `setButton` 重载的调用关系推导右按钮查询方法，长按主页右上角“+”打开。
- 关闭聊天水印：验证稳定企业管理 API 后单独安装。
- 打卡照片替换：用户先从系统文件选择器选图；模块分别覆盖 CameraX、原生考勤上传与 H5 系统相机边界。系统相机使用企业微信内部的一次性捕获文件，回调后精确删除；企业微信自身每次拍照创建的 1 个本地上传文件仍按原生行为保留，连续替换会因此出现多张内容相同的图片。
- 隐藏已读回执：保护两个语义入口、两个企业能力判定及 `SendAck`、自动位置 ACK、前台位置 ACK 三条原生下发链。
- 防撤回：从回执调用链反推三种撤回判定，并从消息列表绑定结构推导“已撤回”可见徽标入口。
- 平板模式：同时覆盖 Application 和服务层两条判定。
- 语音转发：从稳定消息列表视图推导消息模型，再以撤回状态调用、`final` 方法与字段结构确定入口。

快捷菜单还提供 Android 12+ 背景模糊选项、直接选择替换照片，以及查看运行诊断并复制到剪贴板的入口。开关切换立即保存；保存位置或 Wi‑Fi 资料时也会同步对应开关。地图只调用目标应用自带的选点页；如果该入口被上游移除，用户仍可手动填坐标，项目不包含网页地图 Key。

## 自动发现流程

```text
目标应用主进程启动
  → 后台计算/复用 base 与 split APK 内容哈希
  → 按 versionCode + 内容指纹读取缓存
  → 缓存无效：DexKit 批量寻找三组语义种子
  → 8 个目标应用功能分别扩展调用链并验证结构
  → 2 个 Android 平台功能验证公开框架方法
  → 每项必须得到唯一候选并通过 ClassLoader 反射复核
  → 事务安装 Hook 并核对实际 HookHandle
  → 将脱敏诊断保留在内存供快捷菜单查看；不写盘、不上传
```

稳定包名、Android 类型和公开业务模型是互操作边界；仓库不保存类似 `某版本 → 某混淆类.某方法` 的映射。具体解析证据见 [架构说明](docs/architecture.md)。

## 构建

要求 JDK 21 和 Android SDK Platform 37.2（运行目标保持 `targetSdk 36`）：

```bash
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug
```

GitHub Actions 还会检查 APK、DEX、反编译目录、日志、签名材料和疑似地图 Key，随后上传 Debug APK artifact。

**发布前**请对 release APK 校验构建来源，避免出现"APK 内嵌 revision 与内容不符"（1.0.1 曾发生：APK 实际内容来自 1.0.1 工作树，内嵌 revision 却指向 1.0.0 的提交）：

```powershell
./scripts/check-release-provenance.ps1 -Apk app/build/outputs/apk/release/sidekick-tool.apk
```

该脚本要求工作树干净，且 APK 的 `META-INF/version-control-info.textproto` 指向 `HEAD`；不满足即失败。注意该文件**只在 release 构建中存在**，debug APK 被 `packaging.resources.excludes` 剥离。

## 离线兼容验证

验证器与运行时使用同一套多维约束，不接收版本到混淆名的映射：

```bash
python -m pip install -r tools/requirements.txt
python tools/validate_resolver.py /path/to/version-a.apk /path/to/version-b.apk \
  --output resolver-validation.local.json
```

只有 10 项功能合同在每份 APK 中都恰好得到一个完整候选时，命令才成功。Android 平台合同验证固定公开 API，另外 8 项会遍历目标 APK 的全部 DEX；这仍不等同于真机运行验证。

## 使用

1. 安装 sidekick-tool APK。
2. 在支持 Modern API 102 的 LSPosed 框架中启用模块，作用域勾选 `com.tencent.wework`。
3. 完全结束并重新启动目标应用，等待首次后台扫描完成。
4. 等待首次扫描完成后，长按企业微信主页右上角“+”，设置位置、Wi‑Fi、照片与其他功能。
5. 在企业微信快捷菜单内点「查看诊断」，确认候选与实际 Hook 数；需要留存时点「复制」把 JSON 复制到剪贴板。

开关可实时读取；更改“自动兼容扫描”后需重启目标应用。建议只在测试账号和可恢复环境中验证。

## 发布与项目边界

- GitHub 仓库公开；APK 文件名、应用显示名和当前源码标识统一使用 `sidekick-tool`。
- 仓库不包含两个目标 APK、旧模块 APK、反编译源码、腾讯资源、扫描缓存、运行日志或签名文件。
- 不内置地图 Key、账号、令牌或公司数据。
- 只发布原创 clean-room 源码、语义匹配规则和测试/验证框架。
- sidekick-tool 是非官方项目，与目标应用厂商无隶属或授权关系。
- 请仅在你拥有或获准测试的设备、账号和数据上使用，并遵守当地法律、组织政策及服务条款。

兼容验证状态见 [docs/compatibility.md](docs/compatibility.md)，clean-room 规则见 [docs/clean-room.md](docs/clean-room.md)。

## 许可证

项目代码采用 Apache License 2.0。第三方依赖及许可证见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
