# 贡献指南

提交前请运行：

```bash
./scripts/check-repository.sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

兼容性修改应说明使用的语义证据、唯一性条件、安全回退和验证版本。不要提交按版本选择混淆类名的方法映射。

所有贡献都必须符合 [docs/clean-room.md](docs/clean-room.md)。提交即表示你有权按本项目许可证提供该内容。
