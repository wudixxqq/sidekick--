# Third-party notices

sidekick-tool 当前直接依赖：

- [libxposed API](https://github.com/libxposed/api) 与 [libxposed service](https://github.com/libxposed/service)，Apache License 2.0。
- [DexKit](https://github.com/LuckyPray/DexKit)。除其 `Core/` 外采用 Apache License 2.0；`Core/` 采用 LGPL-3.0-or-later。发布二进制时请保留对应许可证与可替换/调试所需权利。
- JUnit 4，Eclipse Public License 1.0。

仅测试期依赖（**不进入 APK**）：

- [android-json](https://mvnrepository.com/artifact/com.vaadin.external.google/android-json)（`com.vaadin.external.google:android-json`），Apache License 2.0。它是 Android SDK 中 `org.json` 实现的重新打包；单元测试用它替代 mockable `android.jar` 里的桩实现，否则解析缓存与描述符的序列化路径无法测试。该构件在打包阶段被排除，不随 APK 分发。

依赖版本记录在 `gradle/libs.versions.toml`，最终分发者有责任复核对应版本的完整许可证文本与义务。
