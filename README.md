# WorkTune

WorkTune 是一个 clean-room 编写的现代 LSPosed 模块工程，重点解决目标应用升级后混淆类名、方法名变化导致 Hook 失效的问题。

> 当前版本：`0.1.0-alpha.1`。这是兼容层与工程基础，不是旧模块的完整复刻，也没有复制旧 APK 的源码、资源或反编译产物。

## 当前状态

- 使用现代 Xposed API 102 与 `META-INF/xposed` 模块元数据。
- 使用 DexKit 2.2.0，根据语义字符串、返回类型和参数结构动态定位方法。
- 匹配结果必须唯一，并在反射层再次校验；找不到或不唯一时单项停用，不冒险 Hook。
- 缓存键包含包名、版本号和 APK/拆分 APK 的文件身份；升级后自动重新扫描。
- 已实现“隐藏已读回执”的实验 Hook，默认关闭。
- 已加入图片处理链的只读定位器，用于验证自动兼容框架；当前不会替换图片。
- 没有联网、遥测、账号系统或远程配置。

## 为什么不维护版本映射表

传统模块通常保存“版本 → 混淆类名/方法名”的映射。WorkTune 改为：

```text
应用启动
  → 校验当前 APK 身份对应的缓存
  → 缓存无效时进行 DexKit 语义扫描
  → 要求唯一候选
  → 用 ClassLoader 反射复核签名
  → 安装单项 Hook；否则安全停用
```

目标包名是模块作用域，属于稳定边界；代码中不保存 `5.0.10 → ag8.a` 这类易碎映射。

## 构建

要求：JDK 21、Android SDK Platform 37.2（运行目标仍保持 `targetSdk 36`）。

```bash
./gradlew :app:assembleDebug
```

生成文件位于 `app/build/outputs/apk/debug/`。GitHub Actions 会执行仓库泄漏检查、单元测试、Lint 和 Debug 构建。

## 使用

1. 安装由本项目构建的 APK。
2. 在支持现代 Xposed API 102 的框架中启用模块。
3. 勾选包 `com.tencent.wework` 并彻底重启目标应用。
4. 打开 WorkTune；连接到框架服务后再启用实验功能。

所有修改型功能默认关闭。建议先在测试账号与可恢复环境中验证。

## 项目边界

- 本仓库不接受目标应用 APK、反编译源码、签名文件、账号信息或公司数据。
- 初始版本不包含定位/考勤模拟、打卡图片替换等实现。
- WorkTune 是非官方项目，与目标应用厂商无隶属或授权关系。
- 请仅在你拥有或获准测试的设备、账号和数据上使用，并遵守当地法律、组织政策及服务条款。

设计说明见 [docs/architecture.md](docs/architecture.md)，兼容验证状态见 [docs/compatibility.md](docs/compatibility.md)。

## 许可证

项目代码采用 Apache License 2.0。第三方依赖及许可证见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
