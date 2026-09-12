# Security Policy

请通过 GitHub 的 **Private vulnerability reporting** 报告安全问题，不要在公开 Issue 中披露可利用细节、令牌、账号或业务数据。

请勿上传目标应用 APK、设备完整日志或未脱敏的崩溃转储。报告应尽量只包含 sidekick-tool 版本、Android 版本、Xposed 框架/API 版本、目标应用版本和最小脱敏复现步骤。

sidekick-tool 不声明网络权限。导出的运行时诊断默认保存在用户选择的位置，包含方法描述符和 APK 指纹，但不应包含消息或账号数据。模块的导出 Provider 在运行时核对 Binder UID，仅接受模块自身与配置的唯一作用域包；发现绕过时请使用私密报告。
