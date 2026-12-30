# 米车助手（Android）

面向小米汽车车主的本地数据台账 App：扫码登录后直接同步车辆、行程、充电与车况数据，全部保存在手机本地，离线可查。

- 当前版本：`1.0.59`（versionCode 60）
- 包名：`com.ldstudio.micarassistant`
- 技术栈：Kotlin · Jetpack Compose · Material 3 · Room · OkHttp · WorkManager · osmdroid / 高德 SDK
- 系统要求：Android 8.0+（minSdk 26），targetSdk 36
- 作者：[@wilsonwys](https://github.com/wilsonwys)
- 发布包：[Releases](https://github.com/wilsonwys/micar-assistant-android/releases)

> **免责声明**
> 本项目为非官方个人工具，与小米公司无任何关联或背书。小米汽车接口为非公开协议，存在接口变更、限流或失效风险，使用产生的任何后果由使用者自行承担。当前版本仅做数据读取与展示，不包含任何控车或写操作。

## 界面截图

> 截图使用模拟数据，按应用实际主题与布局生成，仅用于展示主要功能。

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/01-dashboard.png" width="300" alt="总览"><br><sub>总览：核心指标、驾驶方式与行车速览</sub></td>
    <td align="center"><img src="docs/screenshots/02-trips-footprint.png" width="300" alt="行程与足迹"><br><sub>行程与足迹：区域模式点亮省市区县</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/03-charging-monthly.png" width="300" alt="充电"><br><sub>充电：月度充电数据（kWh｜电费）</sub></td>
    <td align="center"><img src="docs/screenshots/04-efficiency-monthly.png" width="300" alt="统计"><br><sub>统计：月度里程趋势与月度统计卡片</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/05-tariff.png" width="300" alt="电价设置"><br><sub>分时电价：跨天时段与 4 位小数电价</sub></td>
    <td align="center"><img src="docs/screenshots/06-settings-icon.png" width="300" alt="应用图标"><br><sub>设置：图标1 / 图标2 切换与备份迁移</sub></td>
  </tr>
</table>

## 功能特性

- **扫码登录**：支持小米 Passport 二维码登录、长轮询、静默续期与登录态失效提示；扫码后优先选择本机常用设备，避免与小米汽车 App 互相挤登录；支持保存二维码到相册、链接登录与手动配置设备。
- **数据同步**：9 阶段游标同步（车辆 → 月份 → 月度统计 → 总览 → 充电月份 → 充电记录 → 实时车况 → 行程列表 → 行程详情/轨迹），支持手动/定时同步、中断续跑、旧版游标自动修复、失败重试与自适应限流；每次同步从上次完整同步日起逐日补探至今天（保留期 365 天内），该日起的行程列表无条件重拉以覆盖退出当天稍后与多天期间新增的行程，空日期缓存 14 天过期后重新探测；开启自动同步时打开 App 若距上次同步超过设定间隔会自动后台补同步；行程详情/轨迹失败保留待补队列并按 1分 → 3分 → 10分 → 30分 → 1时 → 2时 → 4时 退避，到点由后台任务 `micar-trip-retry` 自动补拉；顶栏与设置页展示「第 N/9 阶段」、进度条、阶段计数、已用时间与预计剩余。
- **自定义布局（R2）**：顶栏编辑按钮进入所见即所得编辑模式；卡片支持长按跨卡片组拖动（拖到其他卡片组即移入，原位置虚线框占位；组内实时重排，菜单也可选择目标卡片组）；卡片组支持长按标题在模块内拖拽排序、拖到底部模块按钮上跨模块移动（如车况 → 总览，目标模块高亮提示，菜单也可选择目标模块；行程与充电固定内容模块不接受移入）；底栏模块支持长按拖拽排序（也保留上移/下移菜单）；小卡片可按实例重命名（旧版「车型与车牌」卡片随布局迁移自动拆分为「车型」「车牌」）；可新建自定义模块（标题与图标）、隐藏/显示与排序底栏模块，内置模块不可删除；可对模块内卡片组与卡片增删改排序，同一卡片可加入多个卡片组；总览、车况、统计页卡片全部组件化，行程与充电内容保持固定（仅支持隐藏与排序）；支持一键恢复默认布局。
- **总览**：默认「核心指标」展示电量、续航、累计里程、平均电耗、充电次数、近期行程；行车速览、驾驶方式、车辆信息（车辆、车型、车牌分开展示，另有日均里程、停车位、停车时间、停车地图）、累计里程曲线（缩放/平移/选点）与月度里程柱状图，均可拆分组装。停车地图卡片为静态无注记路网缩略图，显示当前停车位置且不可拖动缩放；点击进入全屏地图，显示地名与车辆位置并提供放大/缩小/重置/退出控制。停车位置取自实时车况接口的 GPS 定位（iid 13.1.8/13.1.9/13.1.10，GCJ-02），卡片与全屏显示「位置更新于 HH:mm」。
- **派生指标卡片**：仅用本地已有数据聚合出 34 张小卡片，分「行车」（今日/昨日/本周/近 7 天/本月里程与行程、今日驾驶时长、平均单次里程/时长、最长单次行程、最高车速、辅助驾驶里程/占比、自动泊车次数、代客泊车次数）、「充电」（今日/本月充电电量与次数、平均单次充电量、累计充电电量、快充/慢充次数、最近充电时长）、「月度」（本月活跃天数、总耗电、平均电耗、单次最远、本月驱动能耗占比、本月空调能耗占比）、「总览」（相伴天数、最佳电耗、上次行程评分），可在编辑模式自由加入任意卡片组。
- **车况**：24 项实时状态（电量与续航、门舱锁闭、空调座舱、胎压、远程与定时），逐项组件化，状态文案与配色对齐官方语义。
- **行程与足迹**：按年/月/日与长/短途筛选，「行程统计」模块、行程卡片与评分、轨迹地图（路线按速度着色：慢→快为深红→浅绿渐变，带速度图例）与平滑回放（控制栏左侧提供播放/暂停与重播图标按钮，全屏可操作；回放位置上方显示实时速度）、每日行程勾选、常去地点、行程之最；足迹地图支持「路线/区域」切换，区域模式按离线行政区划点亮到过的省/市/区县，并随缩放由浅到深逐级展示。
- **充电与统计**：快/慢充筛选、「充电统计」模块（含累计电费、平均电价）、月度充电数据柱状图（柱顶同时标注充电度数 kWh 与电费，实际电费优先）与充电记录；充电页右上角「电价设置」可为慢充/快充分别配置分时时段与电价（＋添加时段，支持跨天时段如 22:00-次日 08:00，电价补齐 4 位小数如 1.0000，内置默认电价，结果精确到分），单条充电记录可设置实际电费，统计优先级实际电费＞估算电费；月度里程趋势、限高可滚动的「月度统计列表」与行程之最。
- **地图**：默认高德公开瓦片免 Key；可选高德官方 SDK + 自有 Key；支持缩放、重置视图、全屏、起终点气泡与深浅色主题适配；双击抬手放大一级，双击按住上滑放大、下滑缩小（按住未离开时不放大）；区域模式内置离线省/市/区县边界（约 5MB）。
- **数据管理**：原始 JSON 记录浏览与复制；在「实时车况（refreshResults）」下提供 iid 探测，可按表达式（如 `13.1.8-13.1.10`）或预设构造器批量探测未知 iid 及返回值（仅请求不落库）；备份导出/导入（兼容网页版 JSON，ZIP 可选 AES-256 密码加密），备份包含全部原始记录与本地设置（外观、地图、同步、分时电价、实际电费、应用图标、自定义布局、登录设备配置等，不含登录凭据），便于跨设备迁移；清空本地数据。
- **应用图标**：默认车身居中三分之二版新车图标；设置页「应用图标」一行两方框可在「图标1」「图标2」之间切换，确认并重启应用生效。
- **隐私保护**：顶栏一键隐私模式，仅脱敏界面展示的车牌、地址、停车位与原始记录；凭据使用 Android Keystore AES-GCM 加密；无广告、无统计 SDK、无云端账号。
- **调试信息**：本地滚动日志（仅保留最近 3 天，单日 512KB / 总量 3MB 上限）、问题速览、接口请求与限流追踪；调试包 ZIP 导出前自动二次脱敏。

## 隐私与安全

- 数据与登录凭据仅保存在本机应用私有目录，`allowBackup=false`；备份文件不包含登录凭据。
- 登录凭据使用 Android Keystore AES-GCM 加密，不写入日志、备份或仓库。
- 隐私模式仅作用于界面展示层，不改变本地数据库与导出备份，也不影响地图底图与轨迹形状。
- 调试日志只保留最近 3 天；调试 ZIP 导出前会脱敏 token/cookie、车牌、手机号、身份证号、地址、坐标、VIN、停车位与地图 Key 等，但 ZIP 未加密，分享前可自行打开检查。
- 卸载 App 会同时清除本地数据与日志，请提前导出备份。

## 环境要求

| 项目 | 版本 |
|---|---|
| JDK | 17 |
| Android SDK | Platform 36，Build-Tools 36.0.0 |
| Gradle | 8.14.3（使用仓库自带 Wrapper） |

`local.properties` 中的 `sdk.dir` 指向本机 Android SDK，已被 `.gitignore` 排除。

## 构建与测试

```bash
# 单元测试
./gradlew :app:testDebugUnitTest

# Debug APK
./gradlew :app:assembleDebug

# Release APK
./gradlew :app:assembleRelease
```

Release 产物位于 `app/build/outputs/apk/release/app-release.apk`。

### 签名配置

发布签名文件与密码不随仓库分发，`keystore.properties` 与 `keystore/` 已在 `.gitignore` 中排除。如需自行构建签名 Release，在项目根目录创建 `keystore.properties`：

```properties
storeFile=keystore/your-release.jks
storePassword=***
keyAlias=***
keyPassword=***
```

未提供该文件时，`assembleRelease` 会产出未签名包。请妥善备份 keystore 与密码，否则无法覆盖升级已安装的旧版本。

### 高德 SDK Key（可选）

1. 在高德开放平台创建 Android Key，绑定包名 `com.ldstudio.micarassistant` 与 release 签名 SHA1（设置 → 地图设置中可查看当前签名 SHA1）。
2. 在 App 的「设置 → 地图设置」选择「高德官方 SDK + Key」，填写 Key 并同意隐私合规声明。
3. 未配置 Key 或未同意合规声明时，自动使用高德公开瓦片。

## 项目结构

```text
app/src/main/java/com/ldstudio/micarassistant/
├── MainActivity.kt / MicarApp.kt / QrSessionService.kt（含应用图标启动器别名切换）
├── core/        常量、时间、AppInfo、自适应节流、诊断日志、调试与备份归档、区域数据加载
├── data/
│   ├── remote/  XiaomiClient（Passport + ICCC）与数据模型
│   ├── secure/  Android Keystore 凭据存储
│   ├── local/   Room 实体、DAO、数据库
│   ├── settings/ DataStore 设置
│   ├── sync/    9 阶段同步引擎、进度计算、WorkManager 调度
│   └── repo/    DataRepository、导入导出
├── domain/      车况、里程曲线、行程之最、轨迹抽稀、隐私脱敏、行政区划索引、分时电价与电费估算、自定义布局配置
└── ui/          登录、总览、车况、行程/足迹、统计、充电、记录、设置、关于；可定制模块与编辑模式、地图与图表
```

## 文档

- [架构与技术说明](docs/ARCHITECTURE.md)
- [路线图](docs/ROADMAP.md)
- [更新日志](CHANGELOG.md)
- [贡献指南](CONTRIBUTING.md)

## 贡献

欢迎提交 Issue 与 Pull Request。提交前请阅读 [CONTRIBUTING.md](CONTRIBUTING.md)，不要提交 keystore、密码、真实车辆数据或含敏感信息的截图。

## 许可证

本项目以 [MIT License](LICENSE) 开源。
