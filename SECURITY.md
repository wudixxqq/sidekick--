# Security Policy

请通过 GitHub 的 **Private vulnerability reporting** 报告安全问题，不要在公开 Issue 中披露可利用细节、令牌、账号或业务数据。

请勿上传目标应用 APK、设备完整日志或未脱敏的崩溃转储。报告应尽量只包含 sidekick-tool 版本、Android 版本、Xposed 框架/API 版本、目标应用版本和最小脱敏复现步骤。

sidekick-tool 不声明任何 Android 权限（`AndroidManifest.xml` 中无 `uses-permission`），也不包含网络或遥测代码。导出的运行时诊断默认保存在用户选择的位置，包含目标版本、APK 指纹、方法描述符与 Hook 计数，但**不包含消息、联系人、账号、路径或公司数据**（字段集合见 `hook/RuntimeDiagnosticReport.java`，承诺同时见 `docs/architecture.md` 的“宿主本地数据”一节）。

## 已知边界

以下是我们已知、尚未修复的限制。请勿把它们当作已受控的特性：

1. **`XposedProvider` 不校验调用方身份。** 该组件由依赖 `io.github.libxposed:service` 的 manifest 合并注入（本仓库的 `app/src/main/AndroidManifest.xml` **不含任何 `<provider>`**），声明为 `exported="true"` 且无 `android:permission`；其 `call("SendBinder", …, bundle)` 直接接受调用方传入的 Binder 并作为 Xposed 服务代理使用，**没有任何 `Binder.getCallingUid()` 校验**。影响面限于 sidekick-tool 自身进程（远程偏好读写与界面状态），**被 Hook 的目标应用进程不受影响**。该组件来自 Modern API 102 的 service 库，修复需在上游处理或改用带权限校验的自有 Provider。
2. **`MainActivity` 为 `exported="true"`**（启动器入口所需），接受 `io.github.lqb9.sidekicktool.extra.DIAGNOSTIC_REPORT`。它校验长度 ≤ 256 KiB、JSON `schema` ∈ [2,4]、`targetPackage == "com.tencent.wework"`，但本机其它应用仍可提交一份“格式合法”的伪造诊断。
3. **“不声明权限”不等于“无权限能力”。** 模块的 Hook 回调运行在目标应用进程内、以目标应用的 UID 执行，因此其实际能力边界是**目标应用已被授予的权限**加上该进程内的代码执行能力。清单层面的零权限只表示本模块自身不新增权限面。相关代码证据：`WifiIdentityHook` 上的 `@SuppressLint("MissingPermission")`，以及 `HookProcessStorage` 对目标私有目录的直接读写。

发现上述边界的绕过或其它问题时，请使用下方的私密渠道报告。
