# Security Policy

请通过 GitHub 的 **Private vulnerability reporting** 报告安全问题，不要在公开 Issue 中披露可利用细节、令牌、账号或业务数据。

请勿上传目标应用 APK、设备完整日志或未脱敏的崩溃转储。报告应尽量只包含 sidekick-tool 版本、Android 版本、Xposed 框架/API 版本、目标应用版本和最小脱敏复现步骤。

sidekick-tool 只声明一个 Android 权限：`INTERNET`，且它只为「地图选点」存在。选点在模块 App 自己的 WebView 里打开腾讯 H5 选点页，请求只发往 `apis.map.qq.com`、`mapapi.qq.com` 与腾讯地图瓦片域名；被 Hook 的目标进程不加载地图 SDK，也不发这些请求。地图 Key 由使用者自己在模块 App 内填写，只保存在模块 App 的私有存储，仓库与 APK 都不含 Key。除此之外没有遥测、不上传日志、不自动导出。1.0.4 及更早版本声明零权限；需要强调的是，那只表示模块自身不新增权限面，不等于「无权限能力」（见下方第 3 条）。运行时诊断**只在内存中生成**，可由用户在企业微信快捷菜单内查看；它包含目标版本、APK 指纹、方法描述符、Hook 计数与每项功能的运行期命中次数，但**不包含消息、联系人、账号、路径或公司数据**（字段集合见 `hook/RuntimeDiagnosticReport.java`，承诺同时见 `docs/architecture.md` 的“宿主本地数据”一节）。诊断面板下方的"最近诊断日志"同样只在内存中，是一个 96 条的定长环形缓冲（`hook/DiagnosticLog.java`）：内容只有模块自己写下的启动/解析/安装结论，不含文件路径、消息内容或联系人。**唯一会写盘的动作是用户按下「导出日志」**：`hook/DiagnosticExport.java` 把面板文本与完整 JSON 写成一个带时间戳的文件，按 MediaStore 下载集合、公共下载目录、宿主外部私有目录的顺序尝试，三处都失败才回退到剪贴板；模块自身不会自动导出、上传或保留该文件，是否删除由用户决定。

## 已知边界

以下是我们已知、尚未修复的限制。请勿把它们当作已受控的特性：

1. **`XposedProvider` 不校验调用方身份。** 该组件由依赖 `io.github.libxposed:service` 的 manifest 合并注入（本仓库的 `app/src/main/AndroidManifest.xml` **不含任何 `<provider>`**），声明为 `exported="true"` 且无 `android:permission`；其 `call("SendBinder", …, bundle)` 直接接受调用方传入的 Binder 并作为 Xposed 服务代理使用，**没有任何 `Binder.getCallingUid()` 校验**。影响面限于 sidekick-tool 自身进程（远程偏好读写与界面状态），**被 Hook 的目标应用进程不受影响**。该组件来自 Modern API 102 的 service 库，修复需在上游处理或改用带权限校验的自有 Provider。
2. **本模块不再接受任何外部传入的诊断数据。** 早期版本通过 `io.github.lqb9.sidekicktool.extra.DIAGNOSTIC_REPORT` 接收目标进程投递的报告，该入口已随诊断改为内存渲染而删除，`MainActivity` 现在只是一个不含外部入参的控制台界面。本轮同时删除了 `android:forceQueryable`，因此本模块 App 不再出现在目标应用的包查询结果里。
3. **“不声明权限”不等于“无权限能力”。** 模块的 Hook 回调运行在目标应用进程内、以目标应用的 UID 执行，因此其实际能力边界是**目标应用已被授予的权限**加上该进程内的代码执行能力。清单层面的零权限只表示本模块自身不新增权限面。相关代码证据：`WifiIdentityHook` 上的 `@SuppressLint("MissingPermission")`，以及 `HookProcessStorage` 对目标私有目录的直接读写。
4. **`MapPickerActivity` 是 `exported="true"`。** 企业微信快捷菜单在目标进程里，要拉起模块 App 的选点页就必须导出它；任何本机应用都能启动这个界面。它能做的事仅限：显示地图、把选到的点写进 `map.pick.request` 这一个远程偏好键。该键只有本模块的 App 与 Hook 进程会读，写入不会执行任何代码、不读取联系人/消息/文件，也不持有特权。若你更在意这一点，可以不给它联网权限的环境使用（此时选点页只会显示加载失败，其它功能不受影响）。

发现上述边界的绕过或其它问题时，请使用下方的私密渠道报告。
