# 贡献指南

感谢你关注米车助手。提交 Issue 或 Pull Request 前，请先阅读以下约定。

## 开发环境

- JDK 17、Android SDK Platform 36、Build-Tools 36.0.0
- 构建与测试命令见 [README](README.md#构建与测试)
- 提交前请确保 `./gradlew :app:testDebugUnitTest` 全部通过

## 代码约定

- 遵循 Kotlin 官方代码风格（4 空格缩进），UI 使用 Jetpack Compose + Material 3。
- 界面文案、注释与文档以简体中文为主。
- 业务逻辑尽量放在 `domain/` 或 `data/` 的可测试纯函数中，并为新增逻辑补充单元测试。
- 新增或调整网络请求时，保持现有串行节流、超时、重试与脱敏日志机制。
- 不引入统计、广告或行为追踪 SDK；不新增不必要的系统权限。

## 隐私与提交红线

以下内容**禁止**提交到仓库：

- `keystore/`、`keystore.properties`、任何 `.jks` / `.keystore` / 私钥或密码；
- `local.properties`、`.env`、真实接口 token/cookie；
- 真实车牌、VIN、手机号、地址、定位轨迹及包含这些信息的截图或日志；
- 构建产物（APK/AAB）与本地日志。

测试数据请使用明显虚构的样例值（如测试中的演示车牌与号码）。

## 提交信息

使用 [Conventional Commits](https://www.conventionalcommits.org/) 格式：

```text
<type>(<scope>): <简短说明>
```

常用 type：`feat`、`fix`、`docs`、`refactor`、`test`、`chore`。示例：

- `feat(sync): 增加同步阶段进度与预计剩余时间`
- `fix(auth): 修复续期后 401 未回退旧凭据`
- `docs: 更新构建说明`

一个 PR 尽量只做一件事；涉及界面调整时请附上脱敏后的截图或文字说明。

## 版本规则

版本号采用 `major.minor.patch`，`versionCode` 每次发版递增：

- **不兼容改动（`major`）**：出现会破坏旧版本数据/备份兼容性、需要用户迁移或改变核心使用方式的重大变更时提升第一段，例如 `1.4.1` → `2.0.0`；日常功能开发一般不动第一段。
- **功能迭代（`minor`）**：仅当新增用户可见功能/卡片/模块/设置项，或较大的行为调整（如新的同步或轮询策略、着色规则变化）时提升中间位，第三段归零，例如 `1.6.1` → `1.7.0`。
- **Bug 修复与细节微调（`patch`）**：修复缺陷，以及文案、配色、对齐、时间格式、布局微调等小修小补一律提升第三段，例如 `1.6.1` → `1.6.2`。拿不准时优先用第三段，不要为了小改动升中间位。
- 发版时同步更新 `app/build.gradle.kts`、`core/AppInfo.kt` 顶部更新日志（含真实 commit id）、`CHANGELOG.md` 与 `README.md`。
- **App 内更新日志面向普通用户**：`core/AppInfo.kt` 的 `changelog` 只简洁列举功能与变化（每条一句话、说清改了什么），不要写实现细节、类名/字段名、排查过程或大段技术说明；详细技术与修复记录写在 `CHANGELOG.md` 或提交信息里。
- **开发分支命名**：`feat/日期-方向`（如 `feat/20261231-next`），日期用 `yyyyMMdd`；明确开发特性时在方向处写简短英文名（如 `feat/20261231-widget`），未明确方向用 `next` 或 `dev`。

## 许可证

提交贡献即表示你同意将代码以本项目 [MIT License](LICENSE) 授权。
