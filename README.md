# 米车助手（Android APK）

面向小米汽车车主的本地数据台账 App。参考 Cloudflare Workers 网页版 `xiaomiev-cf`，采用 **原生 UI + 直连小米** 方案：App 内完成小米账号扫码登录、ICCC 接口同步、本地 Room 原始数据归档、统计计算与地图展示，不依赖网页版后端。

- 包名：`com.ldstudio.micarassistant`
- 技术栈：Kotlin + Jetpack Compose + Material 3 + Room + OkHttp + WorkManager + osmdroid / 高德 SDK
- 当前版本：`1.0.24`
- 已验证可登录基线：`v1.0.21`（commit `270773b`，用户真机确认可登录、选择本机后不与小米汽车 App 挤登录、可正常同步数据）
- 当前范围：只读数据展示；单车辆（数据层与设置已预留 `vid` 字段，便于后续多车切换）
- 项目目录：`/workspace/micar-assistant-android`

> 本应用为非官方个人工具，与小米公司无任何关联。小米汽车接口非公开协议，存在变更或失效风险。

## 功能

- **扫码绑定**：小米 Passport 二维码登录、长轮询、`passToken` 静默续期、登录态失效提示。扫码优先复用上次设备号（仅首次无历史设备号时自动生成一次并保存），续期只使用本次登录设备号，不占用小米汽车 App 的设备号；不读取本机设备信息，避免同机登录与小米汽车 App 互相顶掉。业务请求默认对齐网页版最小请求（`Runner` UA + 仅 `serviceToken`/`cUserId`），遇到 401 时自动切换为成套的 Android 设备头（`okhttp` UA + 固定模拟机型）并注册本会话设备；两套配置的 UA 与设备信息各自保持一致。登录态失效或退出登录后保留本地数据，可继续离线查看历史记录，重新扫码后恢复同步。扫码界面支持将二维码保存到相册；无法扫码时可打开登录链接或复制链接到其他设备打开。登录页与设置页提供「调试信息」入口，可一键复制或分享脱敏后的登录态摘要、诊断日志，以及本地字段快照（车辆状态 iid、统计字段与行程详情字段，用于核对指标口径）。扫码成功后优先列出账号常用设备供选择（可选当前登录小米汽车 App 的那台手机，以同一 deviceId 绑定避免互相挤登录）；未带出设备时可手动填写 deviceId；留空或点「沿用上次设备」则复用上次设备号（仅首次无历史设备号时自动生成），不改动已有显式配置；设置页「手动配置设备」两项留空保存仅清除显式配置并保留上次设备号、不发送 EUI，非扫码手动配置需同时填写 deviceId 与 EUI。
- **同步**：复刻网页版 9 阶段游标同步（车辆 → 月份 → 月度统计 → 总览/停车位 → 充电月份 → 充电记录 → 实时车况 → 行程列表 → 行程详情/轨迹）；支持手动同步、WorkManager 周期同步（默认 1 小时，可选 15 分钟~6 小时）、中断续跑与幂等去重；401 恢复与超时均有明确状态提示（单次同步上限 4 分钟）。
- **总览**：电量/续航/累计里程/平均电耗/充电次数 KPI（等高网格，平均电耗一行显示御电高手与排名）、辅助驾驶与人驾里程/占比条、绑定天数与日均里程、车辆与同步信息、行车速览；累计里程曲线（含横竖网格参考线、当月虚线尾段、双指缩放/平移与双击重置；手势即时跟手，纵向滑动仍可滚动页面，放大后单指平移、点击查看数值）及月度里程柱状图置于页面最下方。核心量化数字统一用强调色，状态与语义色分离。
- **行程**：年/月/日与长途/短途筛选；每张行程卡片直接展示用时、平均车速、最高车速、能耗与 NOA 里程，能耗明细一行，右侧圆形按钮点击展开/收起评分；轨迹地图（支持全屏、点击起终点在地图内气泡显示地点）与平滑轨迹回放（播放/暂停/继续/重播 + 进度条）。
- **足迹**：按日期筛选、统计与每日行程勾选（限高滚动）、轨迹地图（位于每日行程上方，可全屏）、常去地点统计（全量限高滚动）。
- **充电**：快充/慢充筛选、月度充电量柱状图（可左右滑动）、充电记录列表。
- **统计**（底部「统计」tab）：月度统计卡片、月度里程趋势（可左右滑动）、行程之最 17 项（里程/时长、出发/抵达、速度与能耗、单次能耗与百公里电耗、安全/节能/智能评分；点击跳转对应行程并自动定位当天筛选）。
- **车况**：门舱锁闭（车锁 2.1.3、前备箱 2.7.1、后备箱 2.8.1/2.8.3、充电口 8.1.1、车窗）优先，其次空调座舱（7.1.1/7.2.1/7.2.3/7.1.4、后档加热 12.1.2、极速制冷制热）、远程与定时（远程启动 13.11.4/13.11.5、哨兵 10.1.1、定时充电 17.1.5~17.1.7）、电量续航（电量 4.4.1、CLTC 4.4.18、WLTC 4.4.3、累计里程/车速/挡位）、胎压；请求包含全部 33 项 iid，胎压统一 kPa 并在 `<230` 告警。
- **原始记录**：按 source 分页浏览小米原始 JSON；展开长内容自动截断保护，并可一键复制完整 JSON。
- **备份**：导出时把与网页版兼容的 JSON 压缩为 zip，可输入解压密码使用 AES-256 加密（留空仅普通压缩）；导入支持 zip（检测到加密包会弹出密码输入框）与旧版 JSON，按 `(source, biz_key)` 幂等合并。
- **地图**：默认高德公开瓦片（免 Key）；可在设置中切换高德官方 Android SDK + Key（需同意隐私合规并配置 Key）。地图配色随外观主题切换：暗色主题下公开瓦片自动压暗、高德 SDK 使用夜间模式，亮色主题保持标准配色。普通与全屏地图右下角统一提供放大、缩小、重置视图、回当前位置（一次性定位，需授权）与全屏/退出按钮。
- **设置**：账号绑定（含登录调试信息）、同步频率、备份导出（zip 可选密码加密）/导入（支持加密包）、地图（全屏/起终点气泡提示）、轨迹回放、主题（跟随系统/深色/浅色）、清空本地数据（需输入确认文字）；接口记录数默认折叠。关于页展示应用介绍、隐私说明、版本信息与免责声明，更新日志位于页面最下方、默认收起，点击后展开并在卡片内限高滚动。
- **分享安装包**：设置页与关于页提供「分享米车助手 APK」，将当前安装包复制为 `米车助手-v<版本号>.apk` 并通过系统标准分享面板发送给其他设备。
- **导航**：底部五个标签按「总览、车况、行程、统计、充电」排列，顶部标题栏仅保留一个刷新按钮与设置入口；设置页提供「立即同步」。
- **系统适配**：适配 Android 15+ 边到边显示与刘海/手势条安全区，深浅色系统栏图标自动切换。

## 构建

环境要求：JDK 17、Android SDK（platform 36、build-tools 36.0.0）、Gradle wrapper（8.14.3）。

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export GRADLE_USER_HOME=/opt/gradle-home   # 本沙箱用于避开损坏的 /root/.gradle/init.gradle

# 单元测试
./gradlew :app:testDebugUnitTest

# Debug APK
./gradlew :app:assembleDebug

# Release APK（需要 keystore.properties，见下）
./gradlew :app:assembleRelease
```

`local.properties` 中的 `sdk.dir` 指向本机 Android SDK，已被 `.gitignore` 排除。

### 正式签名

`keystore.properties` 与 `keystore/` 不入 git。格式：

```properties
storeFile=keystore/micar-release.jks
storePassword=***
keyAlias=micar
keyPassword=***
```

没有该文件时 Release 构建会产出未签名包；请妥善备份 `keystore/micar-release.jks` 与密码，否则无法覆盖安装后续版本。

## 高德官方 SDK + Key

1. 在高德开放平台创建 Android 平台 Key，绑定：
   - 包名：`com.ldstudio.micarassistant`
   - SHA1：设置页「地图设置」中显示的签名 SHA1（正式版为 release keystore 的 SHA1）
2. 设置 → 地图设置 → 选择「高德官方 SDK + Key」→ 填写 Key → 打开「同意高德 SDK 隐私合规声明」→ 保存 Key。
3. 未配置 Key 或未同意隐私合规时自动回退到高德公开瓦片。

## 目录结构

```text
app/src/main/java/com/ldstudio/micarassistant/
├── MicarApp.kt / MainActivity.kt
├── core/           常量、时间（Asia/Shanghai）、JSON 扩展、AppContainer、AppInfo
├── data/
│   ├── remote/     XiaomiClient（Passport + ICCC）、模型与异常
│   ├── secure/     Keystore AES-GCM 凭据存储
│   ├── local/      Room 实体、DAO、数据库
│   ├── settings/   DataStore 设置
│   ├── sync/       9 阶段同步引擎、WorkManager Worker/调度
│   └── repo/       DataRepository、导入导出
├── domain/         车况/里程曲线/行程之最/轨迹计算
└── ui/             登录、总览、行程、充电、统计、车况、记录、设置、关于；地图与图表
```

## 文档

- [需求文档](docs/requirements.md)
- [开发进度与交接](docs/progress.md)

## 安全与隐私

- 登录凭据使用 Android Keystore AES-GCM 加密后保存在应用私有目录；`allowBackup=false`，备份/导入 JSON 不包含凭据。
- 不包含统计/广告 SDK、云端账号或遥测。
- 卸载 App 会清除本地数据，请提前导出备份。
- 本应用当前只读，不包含任何控车或写操作。

## 版本与更新日志

每次发布需同步更新：

1. `app/build.gradle.kts` 的 `versionCode`（+1）与 `versionName`；
2. `core/AppInfo.kt` 的 `changelog`（版本、commit id、简洁更新内容）与 `VERSION_NAME`；
3. `docs/progress.md`；
4. 构建正式签名 APK 并放到 `/workspace` 或 `dist/` 供安装。
