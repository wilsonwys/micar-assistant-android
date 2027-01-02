# 架构与技术说明

## 总体架构

米车助手采用 **原生 UI + 直连接口** 架构：App 内完成小米账号扫码登录、直接访问小米汽车业务接口、将原始 JSON 归档到本地 Room 数据库，并在本地完成统计与地图展示，不依赖自建后端或云端账号。

- 语言与 UI：Kotlin、Jetpack Compose、Material 3
- 本地存储：Room（SQLite）、DataStore、Android Keystore（AES-GCM）
- 网络：OkHttp；业务接口串行请求并经过自适应节流与重试
- 后台：WorkManager 周期同步与续跑；应用内协程实时状态轮询；可选前台保活服务
- 地图：osmdroid（高德公开瓦片，免 Key）或高德官方 Android SDK
- 最低系统：Android 8.0（API 26）

## 模块划分

| 目录 | 职责 |
|---|---|
| `core/` | 常量、时间工具、`AppInfo`、`AppContainer`、自适应节流 `RequestPacer`、诊断日志 `Diag` / `LogStore`、请求追踪 `ApiTrace`、调试/备份归档、崩溃记录、离线区域数据 `RegionAssets`、通知与保活支持 `VehicleNotifications` / `KeepAliveSupport` |
| `data/remote/` | `XiaomiClient` 登录与业务接口请求、模型、异常与限流信号识别 |
| `data/secure/` | `CredentialStore` 使用 Android Keystore AES-GCM 加密保存登录凭据 |
| `data/local/` | Room 实体（`raw_records`、`vehicles`、`sync_state`）、DAO 与数据库 |
| `data/settings/` | DataStore 设置：主题、隐私模式、地图、自动同步、设备配置、分时电价与实际电费、自定义布局等 |
| `data/sync/` | `SyncEngine` 9 阶段游标同步、`SyncProgress` 进度模型、`SyncScheduler` Worker 调度 |
| `data/realtime/` | `RealtimeStatusPoller` 实时状态轮询、iid 合并、异常监测通知与联动补同步 |
| `data/repo/` | `DataRepository` 数据读取、统计聚合、备份导入导出 |
| `domain/` | 车况解析、累计里程曲线、行程之最、轨迹抽稀/回放、隐私脱敏纯函数、行政区划索引 `RegionIndex`、分时电价与电费估算 `Tariff`、自定义布局 `LayoutConfig`、速览派生指标 `DashboardInsights`、实时周期与联动策略 `RealtimePolicy`、状态合并 `StatusMerge`、异常监测 `AbnormalMonitor` |
| `ui/` | 登录、可定制模块（总览/统计/自定义模块，原车况已并入总览）、行程/足迹、充电、原始记录、设置、关于，以及卡片渲染、布局编辑、图表、地图与进度组件 |

## 登录与鉴权

- 使用小米 Passport 二维码登录：生成二维码 → 长轮询登录结果 → 获取 `passToken` / `serviceToken` / `cUserId`。
- 扫码等待期间由前台服务 `QrSessionService` 保活，扫码会话由进程级控制器持有，避免切到小米汽车 App 扫码时会话失效。
- 支持选择账号常用设备（复用以同一 `deviceId` 绑定）或手动填写 `deviceId` / `EUI`；续期只使用本次登录设备号，避免与官方 App 互相挤登录。
- 凭据使用 Android Keystore AES-GCM 加密存储，不写入日志、备份或仓库。
- 业务请求默认使用与网页版一致的最小请求配置；遇到 401 时按阶梯恢复：切换另一套请求配置 → 静默续期 → 逐个尝试备用 `cUserId` 候选。全部候选因网络或接口异常失败时按可重试错误处理，不清除本地数据与登录态。
- 登录态失效或退出登录后仍可离线查看本地历史数据，重新扫码后恢复同步。

## 同步引擎

9 阶段游标同步，顺序固定：

`cars → months → month_stats → data_page → charge_months → charges → status → trip_days → details`

- 游标以 JSON 保存在 Room `sync_state` 表，每个阶段完成后落盘；数据按 `(source, biz_key)` 幂等 UPSERT。
- 中断恢复：断网或进程被杀后从最近检查点继续，最多回退一批重新拉取；Worker 未完成时返回 `Result.retry()` 由 WorkManager 退避续跑；App 启动检测到未完成游标会自动续跑；已完成的游标会重置阶段索引，避免下次启动误判为未完成。
- 旧版游标：`repairVersion` 低于当前版本时自动重置为完整巡检，并清理陈旧的 `emptyDays`、待补队列与跳过记录；版本升级时旧版 24 小时冷却跳过记录会自动并入待补队列并立即到期。
- 实时车况（`refreshResults`）：`REFRESH_IIDS` 在原有 iid 末尾追加实时位置 `13.1.8`（坐标系类型）、`13.1.9`（经度字符串）、`13.1.10`（纬度字符串）；`StatusCalculator` 按每个 iid 自身的 `timestamp` 记录时间，`StatusInfo` 新增 `vehicleLat` / `vehicleLng` / `gpsType` / `gpsTime`，用于停车位置与「位置更新于 HH:mm」。
- 数据刷新：月度统计每次同步刷新并主动探测最近 45 天，同时从上次完整同步日（`lastDone`）起逐日补探至今天（上限 365 天保留期）；充电月份每次全部刷新；上次完整同步当天（含）起的行程列表无条件重拉并按 `dayStr` 覆盖当天记录（旧 `yyyy-MM-dd` 记录自动清理迁移），覆盖退出当天稍后与多天未打开期间新增的行程，新出现的行程立即补拉详情与轨迹；更早日期沿用「已存在即跳过」与空日期缓存（14 天过期后重新探测）；每轮结束扫描行程列表补漏。开启自动同步时，App 启动若距上次同步尝试超过设定间隔会自动入队一次后台增量同步。
- 行程失败退避：详情/轨迹失败不再丢弃、不冷却 24 小时，保留在待补队列中，按失败次数退避 `1分 → 3分 → 10分 → 30分 → 1时 → 2时 → 4时`（封顶 4 小时）；单条失败不阻塞其他行程，连续多条失败时保留队列并由 WorkManager 退避续跑；到点由一次性任务 `micar-trip-retry` 仅处理到期行程，每次补拉结束后按最近到期时间链式安排下一次。
- 超时与错误：单次同步上限 10 分钟；HTTP 200 但业务 `code` 非 0 识别为失败并记录诊断日志，不再当作空数据；HTTP 408/5xx 归类为可重试错误，限流与普通错误的重试次数独立计数。

### 自适应限流

`AdaptiveRequestPacer` 对所有业务接口请求串行节流：

- 最小请求间隔 80ms；初始每累计 60 次请求主动暂停约 2.5 秒。
- 识别到限流/系统繁忙信号（HTTP 429/503、业务 code 429/503，或文案含限流、频繁、繁忙、稍后再试等）时，批量阈值逐次减半（60 → 30 → 15 → 7 → 4），冷却时间翻倍（约 5 → 10 → 20 → 30 秒，封顶 30 秒，并参考 `Retry-After`），下一次请求先等待再重试，单接口最多尝试 5 次。
- 连续成功 120 次且距上次限流超过 5 分钟后，批量阈值恢复一档。
- 最近 120 条接口调用的结果、耗时、节流等待与重试记录在 `ApiTrace` 中，供调试包使用。

### 同步进度

`SyncProgress` 根据游标计算当前阶段序号、阶段内完成数/总数与整体百分比（9 阶段等权）。顶栏副标题、主界面横幅与设置页同步卡片统一展示「第 N/9 阶段 · 阶段名 · 百分比」、进度条、阶段计数、已用时间与预计剩余；耗时超过 20 秒或进度超过 35% 时提示可切到后台等待。

## 实时状态、异常提醒与保活

- 周期设置：全量同步由 WorkManager 周期任务执行，间隔 15 分钟–24 小时（预设 15/30 分钟、1/2/3/6/12/24 小时 + 自定义分钟，`RealtimePolicy.normalizeSyncIntervalMinutes` 归一化）；实时状态轮询由 `MicarApp` 中的应用级协程循环执行，间隔 1–3600 秒（预设 1/5/10/30 秒、1/5/10 分钟 + 自定义秒数，`normalizeIntervalSeconds` 归一化，最低 1 秒）。设置变化通过 `collectLatest` 取消并重启轮询循环；未登录时每 2 秒检查登录态。`core/AppLifecycleMonitor` 基于 `ProcessLifecycleOwner`（ON_START 前台 / ON_STOP 后台）检测应用前后台，设置与前后台状态组合变化后重启轮询：`RealtimePolicy.effectiveIntervalSeconds(setting, inBackground)` 在前台返回设置值，在后台返回 `maxOf(设置值, 60 秒)`；`RealtimeUiState.effectiveIntervalSeconds/inBackground` 同步给设置页「生效周期」展示。设置页的周期标题实时显示当前生效数值（如「刷新间隔 3秒」），自定义输入框以当前值为初值并在设置或备份导入变化时同步回显，右侧固定显示单位（秒 / 分钟）。
- 轮询请求：`RealtimeStatusPoller` 请求 `Constants.REALTIME_IIDS`（与 `Constants.REFRESH_IIDS` 完全一致，单次请求覆盖全部 35 个车况 iid：电量 4.4.1、CLTC 续航 4.4.18、动态续航 4.4.3、总里程 13.2.1、车速 13.3.1、档位 13.6.1、空调/座舱 7.x/12.1.2、车锁 2.1.3、门舱 2.7.1/2.8.1/2.8.3、充电口 8.1.1、哨兵 10.1.1、车窗 5.1.1~5.4.1、胎压 9.1.1~9.4.1/9.5.1、远程启动 13.11.4/13.11.5、定时充电 17.1.5~17.1.7、定位 13.1.8/13.1.9/13.1.10），不触发全量同步；失败按至少 5 秒退避，登录态失效等待 60 秒，错误日志 60 秒去重。
- 状态合并：`StatusMerge.merge` 按 iid 将实时返回合并进已有 `refreshResults` 记录，接口偶发缺项时保留已有字段原值与时间戳；数据无变化时最多每 30 秒落库一次。`MainViewModel` 收到轮询结果后立即更新 `state.status`、`dashboard.status` 与停车位置，无需等待全量同步。
- 联动刷新：`RealtimePolicy` 判断档位 D(3)→P(0)（行程结束）或充电口 1→2（充电结束），命中时通过 `SyncScheduler.enqueueBackfill` 入队后台全量补同步，完成后界面自动刷新已加载页面。
- 卡片标记：`KpiCard` / `InfoCard` 支持 `live` 参数，在标题左侧绘制绿色小圆点；总览内的电量/续航/累计里程与全部 `status.*` 卡片启用标记。
- 异常提醒：`AbnormalMonitor` 为纯逻辑，按绝对时间累计异常持续时间：未锁车（驻车解锁 5 分钟）、车门/舱盖未关（3 分钟）、车窗未关（驻车 5 分钟）、胎压异常（低于 230 kPa 持续 10 秒）。同一异常仅在首次达到阈值时提醒一次，恢复后返回撤销；总开关/分类开关/通知权限关闭时不提醒并撤销已有通知（无权限时保留首次异常时间，授权恢复后若仍超阈值立即补发）。`VehicleNotifications` 创建 `vehicle_alerts` 高优先级（悬浮）渠道与 `vehicle_alerts_normal` 普通渠道；发送前用 `headsUpAllowed` 检查通知已开启且悬浮渠道重要级别仍为 HIGH，满足则走悬浮渠道（PRIORITY_HIGH），否则降级普通渠道（PRIORITY_DEFAULT），按分类使用固定通知 ID（7201+），点击回到主界面。设置页「车辆异常提醒」提供悬浮通知权限状态与申请入口：未授予 POST_NOTIFICATIONS 时先申请运行时权限，已授权后通过 `KeepAliveSupport.openHeadsUpSettings` 打开该渠道的系统通知设置。
- 后台保活：`KeepAliveService` 为 `specialUse` 前台服务（常驻低优先级通知渠道 `keep_alive`），用户开启「后台保活」且已登录时启动，退出登录/关闭开关时停止；`BootReceiver` 监听 `BOOT_COMPLETED` 在开机后按设置恢复。`KeepAliveSupport` 封装通知权限检查、`isIgnoringBatteryOptimizations`、请求忽略电池优化、异常提醒渠道通知设置页（`openHeadsUpSettings`）以及小米等厂商自启动页跳转（无匹配入口回退应用详情）。
- 同步提示弱化：主界面不再显示顶栏下方的 `SyncProgressBanner` 与阶段百分比，顶栏副标题同步中仅显示「正在同步…」，右上角同步按钮显示转圈；完整阶段、进度条、计数与预计剩余仍保留在设置页同步卡片。

## 数据存储与备份

- Room 三表：`raw_records`（原始 JSON，按 `(source, biz_key)` 唯一）、`vehicles`（车辆快照）、`sync_state`（同步游标等键值）。
- 设置使用 DataStore 持久化；凭据单独由 Keystore AES-GCM 加密。分时电价配置（`tariff_config`）与单条充电记录实际电费（`charge_actual_fees`）以 JSON 存入 DataStore，解析失败回退空配置。
- **分时电价与电费估算**：`TariffConfig` 按慢充/快充分别保存 `TariffSlot`（分钟范围 0..1440 与元/kWh 电价，结束 1440 表示 24:00；结束时间不晚于开始时间时视为次日，开始与结束相同视为跨天 24 小时），入口位于充电页右上角；未配置或配置损坏时回退 `TariffConfig.default()`（慢充 08:00-22:00 0.6153、22:00-次日 08:00 0.3353，快充 00:00-24:00 1.00），显式保存空列表则保持为空。电价输入最多 4 位小数（`sanitizeTariffPriceInput` / `formatTariffPrice`），`hasTariffOverlap` 按分钟标记检测同日与跨天重叠；`ChargeCostCalculator.resolve` 优先取实际电费，否则按充电起止时段逐分钟匹配电价（`covers` 支持跨天）加权平均后乘以充电电量估算，结果与平均电价经 `roundToCents` 精确到 2 位小数，未配置或未覆盖时段返回无电费。
- **原始记录与 iid 探测**：设置页「原始记录浏览器」按接口来源浏览本地 `raw_records`；在实时车况（`refreshResults`）来源下提供 iid 探测面板：支持表达式（单值 `13.1.8`、末段范围 `13.1.8-13.1.10`、同前缀多段范围 `7.1.1-7.1.10`，逗号/空格/分号分隔，去重保序，单次上限 80）与预设构造器（定位、车速与里程、电量续航、空调座舱、胎压、远程定时）。探测仅调用 `getRefreshResults` 传入自定义 iid 列表并展示结果（未知且有值标记「新」），不写入 `raw_records`，结果可复制为 JSON，隐私模式下隐藏。
- 备份导出：生成与网页版兼容的 JSON（`exportedAt`、`app`、`records[]`、`settings`），压缩为 ZIP；可选输入密码使用 AES-256 加密，留空则普通压缩。导出时可选择是否脱敏：默认不脱敏，保留完整数据可再次导入恢复；脱敏导出由 `data/settings/BackupSanitizer` 处理，在根节点写入 `sanitized: true` 与说明，车牌保留省份字母、VIN/encodeVin/昵称/高德 Key 替换为 `****`、地址保留省市区前缀、停车位与实时 GPS（iid 13.1.9/13.1.10）隐藏、轨迹与行程起终点坐标平移为相对坐标（保留形状与速度分析）、车辆/用户/行程/充电/设备标识统一替换为稳定匿名 ID（`id_` + SHA-256 前 8 位，同值一致以保留关联）、设置中设备号/EUI 与 `actualFees` 键匿名化，里程/时长/速度/能耗/评分等分析字段不变。导入支持加密/普通 ZIP 与旧版纯 JSON，按 `(source, biz_key)` 幂等合并，不包含登录凭据；`MainViewModel.importFrom`、`DataRepository.importJson` 与 `SettingsRepository.importBackupJson` 均会识别 `sanitized: true` 并拒绝导入，避免脱敏数据覆盖真实记录。
- `allowBackup=false`，不使用云备份。

## 隐私与脱敏

- **隐私模式**：顶栏眼睛按钮切换，状态持久化。仅作用于界面显示层：车牌保留省份简称与字母 + 6 个星号（如 `皖A******`）；地址保留到省市区县 + 4 个星号；无法识别行政区划的地点与停车位显示 `****`；原始记录在隐私模式下隐藏。不改变本地数据、默认导出备份与地图轨迹形状。提供给开发者分析时可在导出对话框开启「脱敏导出」，生成不可导入的脱敏分析备份。
- **调试日志**：按天写入应用私有目录 `diag/logs/diag-yyyy-MM-dd.log`，仅保留最近 3 天；单日超过 512KB 轮转一份，目录总量上限 3MB，超限自动清理最旧文件；读写异常静默处理。
- **调试 ZIP**：包含问题速览 `diagnosis.txt`、调试报告、运行环境、同步状态与进度、节流状态、请求追踪 `request-trace.txt`、设置摘要、字段快照、持久化日志、异常摘要与上次崩溃记录。导出前统一经 `DebugArchive.scrub` 二次脱敏：token/cookie 仅保留长度或前缀、长随机串折叠、车牌保留前两位、手机号/身份证号隐藏，地址、坐标、VIN、停车位、地图 Key 等替换为 `****`。ZIP 为普通 DEFLATE 压缩、未加密。

## 自定义布局（R2）

- **模型**：`LayoutConfig` 由底栏模块 `LayoutModule` 组成，模块内含卡片组 `LayoutGroup`，卡片组内含卡片实例 `LayoutCard`（`id` + 卡片目录 `key` + 可选自定义标题 `title`）。卡片目录 `CardCatalog` 统一登记总览、车况、统计的可组件化卡片及尺寸（两列小卡片 / 整行卡片）；`LayoutDefaults` 的默认布局：底栏顺序为总览、行程、统计、充电；总览合并了原「车况」的卡片组，含车辆信息（车速、档位、车锁、空调、车辆/车型/车牌、最近行程、停车时间、车位号、停车地图）、核心指标（动态/CLTC 续航、电量、累计里程、平均电耗、充电次数）、驾驶方式、近30天能耗、行车速览、累计里程曲线、门舱与锁闭、空调与座舱、胎压、远程与定时；统计含月度里程趋势、月度统计列表、行程之最；共 62 张卡片，全部为自适应尺寸，卡片实例 id 与自定义标题（车位号、上次远程启动时间）与备份一致。
- **模块规则**：内置模块 `dashboard / trips / efficiency / charging` 不可删除，可隐藏与排序；行程 `trips` 与充电 `charging` 内容固定（`isFixedContent`，不支持增删卡片组/卡片）；总览、统计内容可自由编辑。自定义模块可新建（标题 + 图标）、重命名、隐藏、排序与删除。原 `status` 车况模块已取消并合并进总览：`normalize` 会将该模块的卡片组并入总览（无总览时把车况升级为总览）后移除；`schema < 4` 时内置模块顺序统一为总览、行程、统计、充电，自定义模块保持原位。
- **卡片规则**：同一张卡片（相同 `key`）可加入不同卡片组，各自拥有独立实例 id 与独立标题；同一卡片组内自动去重；未知卡片 key 与损坏数据在 `LayoutOps.normalize` 中过滤，缺失的内置模块自动补齐，且始终至少保留一个可见模块。`LayoutConfig.schema` 记录布局结构版本：低于 2 时 `normalize` 会把旧版「车型与车牌」卡片原位拆分为「车型」+「车牌」（保留原卡片 id 与自定义标题）；低于 4 时合入旧「车况」模块并统一内置模块顺序；迁移后写回当前 schema。卡片目录（`CardCatalog`）按数据来源划分为「实时状态」「行车」「充电」「月度」「车辆与停车」「图表与统计」六类，全部实时 iid 卡片（电量/续航/累计里程与所有 `status.*`）集中归入「实时状态」，与界面绿点标记一一对应；派生指标统一由 `DashboardInsights.of(dashboard, today)` 计算（按北京时间自然日聚合，行程摘要缺失的日期用月度统计每日里程补齐，本月里程取官方月度统计与行程汇总较大值），页面级 `remember` 后通过 `LayoutCardEnv.insights` 共享给各卡片（含最近行程结束时间即停车时间）。停车位置 `DashboardData.parkingPosition` 改为取实时车况 `refreshResults` 的实时 GPS 定位（iid 13.1.8 坐标系类型、13.1.9 经度、13.1.10 纬度；`13.1.8 == 0` 视为 WGS-84 并由 `CoordTransform.wgs84ToGcj02` 转换，其余按 GCJ-02 直接使用），过滤空值、越界与 0,0 后生成，不再回退行程终点；位置时间取 GPS 自身时间戳（`StatusInfo.gpsTime`），停车地图卡片与全屏左上角显示「位置更新于 HH:mm」。卡片目录另有自动泊车次数、代客泊车次数、本月驱动/空调能耗占比、相伴天数、最佳电耗、上次行程评分等派生卡片（分别来自月度 `noaStats`/`energyStats`、车辆绑定时间、`trip/dataPage` 最佳电耗与最近行程 `drivingPerformance` 评分）；停车地图卡片用无注记公开瓦片（`AMapRoadNoLabelTileSource`）渲染不可交互缩略图，点击后复用全屏地图画布与右下角控制栏显示地名、车辆位置箭头标记（`parkingPoint` 参数，与小卡片一致的蓝底白边导航箭头）与放大/缩小/定位/重置/退出。 卡片实例宽高默认均为「自适应」（`CardWidth.Auto` / `CardHeight.Auto`），也可手动指定 `Half / Full` 与 `Low / High / Tall`；整行图表卡片固定宽且不可调整。纯函数 `CardGridPlanner.plan` 负责排布：整行卡片与手动「宽」卡片独占一行；自适应宽度与相邻小卡片成对时半宽、独占一行时铺满全宽；自适应高度与同一行最高卡片对齐（自然高度 KPI 与停车地图为高 3 行、其余为低 2 行；全宽 KPI 合并第二、三行后自然高度按低 2 行，手动高度保持固定），同行网格高度为低 66dp / 高 88dp / 超高 176dp（停车地图双倍 3 行），卡片网格间距 6dp。小卡片视觉统一：`KpiCard` 与 `InfoCard` 标题均为 `labelSmall`（10.5sp）、说明与单位为 `labelSmall`（10.5sp）、主数值统一为 `headlineSmall`（19sp，半粗）；`InfoCard` 通过压缩上下内边距保持单行默认高度不变。数值颜色统一为主文字色 `c.text`（`InfoTone.Data` 与 `KpiCard.dataAccent` 不再使用橙色），仅 `InfoTone.Ok/Warn/Danger` 使用绿/琥珀/红三种语义色，减少颜色数量并保留状态区分度；`InfoCard` 数值与单位按基线对齐；单行数值使用 `TextAutoSize.StepBased` 在 12–19sp 间自动缩小字号，长文本（如跨年日期时间）完整显示而不截断；卡片内时间由 `fmtShortDateTime` 统一格式（当年 `MM-dd HH:mm`、跨年 `yyyy-MM-dd HH:mm`），仅实时状态「最近刷新」使用 `fmtShortDateTimeWithSeconds` 精确到秒（`MM-dd HH:mm:ss`）。`LayoutCardContent` 接收解析后的宽度与内容高度传入 `KpiCard`（全宽时把数值与说明合并到同一行并按文字基线对齐，低高度也保留说明；仅窄且低高度隐藏第 3 行说明）与 `InfoCard`；卡片内容统一垂直居中、保持自然行间距，固定或拉伸高度产生的多余空间在上下均分，不再使用 `SpaceBetween` 拉伸行距。重复卡片在 schema 3 中合并：`status.battery`/`status.total_mileage` 迁移为信息更丰富的 `dash.battery`/`dash.total_mileage`，`eff.monthly_mileage` 迁移为 `dash.monthly_mileage`，同组已有新卡时丢弃旧卡并保留新卡实例；`LayoutOps.setCardSize` 校验并写入档位，`normalize` 清理整行卡片覆盖与非法档位（回退自适应）。
- **编辑交互**：模块页顶栏编辑按钮进入全局编辑模式，页面保持真实卡片预览（所见即所得）：长按卡片可跨卡片组拖动——拖到其他组的卡片上插入到该位置、落在其他组空白区域则追加到该组末尾（`moveCardToGroup`，拖动中由页面级 `cardBounds`/`groupBounds` 统一做命中判断，原位置虚线框占位）；卡片组标题左侧拖拽把手支持模块内重排（`reorderGroup`），拖到底部编辑栏的模块按钮上可跨模块移动整个卡片组（`moveGroupToModule`，模块按钮通过 `chipBounds` 上报窗口坐标，悬停时目标模块高亮并显示落点提示；行程/充电等固定内容模块不接受移入）；卡片菜单与卡片组菜单同时提供「移动到卡片组…」「移动到模块…」作为跨屏兜底；点击卡片弹出重命名/调整尺寸/上移/下移/移除菜单（整行卡片无调整尺寸），「调整尺寸」对话框以宽度「窄 / 宽」、高度「低 / 高」（停车地图低为标准 3 行、高为双倍 3 行）选择档位；分组标题菜单支持重命名/排序/删除，分组底部可添加卡片（选择器按来源分组、以两列真实卡片样式预览，点击卡片在「将添加 / 卡组已添加 / 将移除」间切换，再点一次取消添加；「取消」不保存任何改动，「完成」调用 `LayoutOps.applyCardSelection` 统一应用增删）与新增卡片组；底栏切换为模块管理栏，支持长按拖拽排序模块（虚线框占位、自动重排）、模块切换、新建、隐藏/显示、上移/下移、重命名与删除；顶栏提供重置、取消与完成，进入编辑模式时记录布局快照，点「取消」或返回键通过 `saveLayout` 恢复快照并丢弃本次全部改动。编辑模式下卡片自身点击交互被透明层拦截。
- **持久化与迁移**：布局以 JSON 存入 DataStore（`layout_config`），纳入 `UserSettings.layout`；备份 `settings.layout` 节点随导出/导入一并迁移，旧备份缺失或字段非法时回退本地布局；`MainViewModel.saveLayout` 乐观更新界面并在写入失败时回滚。

## 一人多车（v1.10.0）

- 数据隔离：`raw_records` 唯一键 `(source, vid, biz_key)`（DB v2，`MIGRATION_1_2` 重建表并将空 `vid` 回填为出现次数最多的车辆）；`DataRepository.activeVid()` = 同步游标 `vid`，为空时取数据最多的 `vid`；所有页面读取走 `bySourceVid*` / `byKey(source, vid, …)`，同一账号多辆车的同名键（`summary`、`catalog`、月度统计、车辆状态）各存一份。
- 选车与游标：`CARS` 阶段更新 `vehicles`（`deleteNotIn` 清理已解绑车）并用 `CarSelection.choose`（显式选择 → `currentCar` → `defaultCarMark` → 游标 → 首辆）确定目标车，写入 `sync_state.selected_car_vid`；切换目标时把旧车游标存到 `sync_state.sync_cursor_car_<vid>`、载入新车游标（无则从头同步）。`switchCar(vid)` 供界面切换，互斥锁保护（同步中返回 null）。
- 解绑恢复：非 `CARS` 阶段因业务错误（含详情阶段连续失败透传的 `SyncRetryableException.cause` 为 `ApiBusinessException`）失败时，游标 phase 重置回 `CARS`，下次同步重新确认车辆归属并切换，避免卡在已解绑车辆上。
- 界面：总览顶部 `DashboardHero` 显示动态续航与电量条，背景为压缩后的车辆实拍图（`hero_car.webp`，1440×900 WebP）；大框本体高 270dp 并从屏幕顶（含状态栏）开始绘制，顶栏透明叠入大框顶部并随滚动渐隐回常规配色；大框底部渐隐到页面背景色，内容区上沿向上羽化 40dp 融合；大框固定在底层，内容区上滑时逐渐遮挡，滚动停止时由 `HeroSnap` 按 20%（收起）/ 50%（展开）阈值自动吸附；滚动进度在 `graphicsLayer` 绘制阶段读取；切换车辆后清空上一辆车的页面与实时状态并按新车重载、立即同步。
- 顶栏（`MicarRoot.kt` 的 `MicarTopBar`）：以根布局浮层绘制在页面之上。各模块页左上角标题为当前车辆名（`VehicleInfo.displayName`，多车时右侧有切换芯片，弹窗 `VehicleSwitchDialog` 选择），副标题为同步状态/时间；工具页保留功能标题。右侧为透明质感长条胶囊：收起时仅「向左展开箭头 + 设置」，展开后向左拉长显示编辑布局/同步/隐私模式/深浅色切换；展开时全屏透明遮罩拦截外部点击并收起，胶囊层级高于标题与更新时间；总览页顶栏随大框滚动进度在白色与常规配色间渐变。
- 应用更新提醒（v1.13.0）：`data/update/UpdateChecker` 请求 GitHub `releases/latest`，`domain/UpdateModels` 负责版本比较（`VersionCompare`）、提醒策略（`UpdatePolicy`）与 Release 解析；`MicarRoot` 在首次组合与 `ON_RESUME` 调 `onAppForegrounded()`，按本地日期每天最多检查一次，发现新版本且未忽略/未当天延后时由 `core/UpdateNotifier` 发独立渠道通知（无通知权限时直接弹框）；通知点击经 `MainActivity` 写入 `core/UpdateOpenRouter`，界面消费后弹出 `ui/UpdateDialog`；「忽略本次更新」记录版本、「下次提醒」记录当天日期，次日自动检查会重新请求并提醒；手动检查位于设置页「关于」卡片的「分享米车助手 APK」下方。全应用提示统一走 `core/ToastRouter` + `ui/AppToastHost`（约 1.8 秒即时替换式提示条，新消息直接顶掉旧消息、无系统 Toast 队列；v1.13.3 起采用与页面卡片一致的渐变与细描边、跟随深浅色主题，固定位于底部导航上方，左侧带应用小图标，内容单行省略显示；v1.13.4 改用当前 APP 车辆轮廓图标（移除旧绿色 `ic_launcher_foreground` 资源），宽度按文字实际长度自适应并居中，深色/浅色分别使用浅色/深色反差外框）。App 内更新日志由 `core/AppInfo.changelog` 提供精简摘要（每版两三句话），详细版本记录见根目录 `CHANGELOG.md`；打包顺序为「提交功能代码 → 回填真实 commit → 构建签名 APK」，避免 APK 内最新版本 commit 显示 `PENDING`。v1.13.1 起移除应用图标切换（`AppIconManager` / `AppIconPicker` / 启动器 `activity-alias`），Manifest 仅保留唯一 `MainActivity` 启动入口；后台保活通知文案为「米车助手 / 持续为您监测爱车状态」。
- 开发者调试（v1.11.0）：设置页关于卡片版本号 1.5 秒内连点 5 次进入 `DevToolsScreen`；`DevSimCars` 生成模拟第 2/3 辆车的车辆信息与状态、总览、月度、行程、充电 JSON，`DataRepository.addSimVehicle/deleteSimVehicle` 直接读写本地表（删除当前模拟车时切换到真实车辆游标）；界面支持写入当前状态快照到 `Diag`、实时订阅 `Diag.lines` 展示/复制/清空日志，并可通过「模拟更新弹框」以 `UpdateInfo(simulated = true)` 预览更新框（不写入忽略/延后状态、不跳转外部页面）。模拟车辆（`sim-dev-` 前缀）不参与同步与实时轮询：`SyncEngine.runSync` 在游标/选中车为模拟车时直接返回、`CARS` 阶段清理已解绑车辆时保留模拟车、`RealtimeStatusPoller` 跳过模拟车，只能从调试界面手动删除。

## 行程加载

- 行程页首屏只解析最近 60 条行程详情（`loadTripDetailsPage`），其余详情按 200 条分批解析合并（`tripsDetailsLoadingMore`），打开页面无需等待全量解析；列表页地图仅用选中行程自身的轨迹（`loadTripDetail`）。
- 完整轨迹点仅在足迹页与轨迹预热需要：进入足迹页按需加载（`loadTracks`），行程页在详情加载完成后空闲预热（延迟 800ms）；加载中足迹地图标注「正在加载轨迹…」。
- 足迹着色与 v1.4.2 行程详情修复一致：`GeoUtils.buildTrackLines` 先在完整轨迹上调用 `TrackSpeed.build(pts, maxSegments = (n-1)/FOOTPRINT_TRACK_STEP)` 计算逐段速度与 95 分位基准最高速度，再抽稀并把区间内原始段速度取均值；结果通过 `TrackLine.speedTrack` 传给地图复用，`TrackLine.points` 为抽稀后的轻量几何（无时间戳轨迹回退 `DataParsers.slimTrack`），区域模式仍按抽稀点计算。避免先抽稀使长行程相邻点间隔超过 60 秒、有效段不足一半而整条回退单色。
- `TimeUtil.parseTime` 正则预编译，并为最常见的 `yyyy-MM-dd HH:mm:ss` 提供无正则快速路径。
- 同步/导入后 `refreshTripsLoaded` 按 `raw_records.updated_at` 增量读取变化的详情与轨迹（`loadTripDetailsSince` / `loadTracksSince`）并按 `tripId` 合并覆盖，不整包重解析；加载进行中收到刷新请求时在任务收尾补一次增量。
- 行程筛选：行程页顶部卡片支持年份/月份/日期与距离筛选；距离默认 10km，滑块范围 5–500km、步长 5km，可在「长途 ≥ 阈值」与「短途 < 阈值」间切换（「全部行程」时拖动滑块自动切到长途 ≥），chip 文案与统计随阈值实时更新；从「行程之最」跳转时重置为全部行程。

## 地图

- 统一入口 `ui/map/MicarMap.kt`：默认 osmdroid + 高德公开瓦片；当设置中选择高德官方 SDK、Key 非空且同意隐私合规声明时，使用高德 SDK。
- 行程列表卡片展示用时、均速、最高、能耗与 NOA 里程，其中 NOA 里程为空（≤0）时隐藏 NOA 项。
- 地图首次显示与全屏打开时自动适配轨迹范围；支持放大、缩小、定位到我的位置、重置视图与全屏；起终点用蓝/红圆点标记，点击显示地点气泡。控制栏按钮顺序为：行程轨迹地图专属的播放/暂停、重播回放按钮（`ReplayControls`，其余地图不显示），随后是放大、缩小、定位（我的位置）、重置（车辆图标，回到车辆位置/完整路线视图）、全屏。
- 双击缩放手势：`DoubleTapZoomController` 通过 `GestureDetector.onDoubleTap` 激活，自定义 `ZoomGestureOsmMapView` / `ZoomGestureAMapView` 在 `dispatchTouchEvent` 中优先消费触摸。触发双击的第二次 `ACTION_DOWN` 即被控制器消费（不再传给地图库，避免地图库自带双击放大先执行一次）；手指未离开时不放大，抬手且未滑动才放大一级；双击后按住上滑放大、下滑缩小（每 80dp 一级），移动超过 touchSlop 即视为滑动，松开不再额外放大。
- 我的位置：`ui/map/MyLocation.kt` 的 `MyLocationTracker` 通过系统 `LocationManager`（GPS + NETWORK）约每秒更新经纬度，并注册 `TYPE_ROTATION_VECTOR` 方向传感器输出朝向（0° 正北、顺时针，低通滤波防抖），经 `rememberMyLocationTracker(autoStart)` 在 Compose 中共享（停车全屏自动启动并请求权限，其余地图在点击定位按钮时按需请求）。定位过滤：拒绝精度 > 200m 的定位；已有高精度 GPS 时忽略短时间内的网络定位；位移小于定位精度范围时保持原点不动，真实移动时平滑过渡，避免静止时原地跳动。坐标系：Android 系统定位与小米 `trip/detail` 终点经纬度为 WGS-84，高德底图/高德 SDK 与 `trip/track` 轨迹点为 GCJ-02；实时车况 `13.1.8/13.1.9/13.1.10` 按 `13.1.8` 坐标系类型处理（0=WGS-84 经 `domain/CoordTransform.wgs84ToGcj02` 转换，2=GCJ-02 直接使用）。图标：`myLocationBitmap` 绘制蓝底白边圆点 + 柔和光晕，并按朝向旋转绘制半透明渐变方向指示扇形；地图以该图标实时渲染「我的位置」标记（zIndex 210，点击可弹出气泡），朝向变化 ≥ 3° 时更新图标；定位按钮将视图切到当前位置（缩放不足时放大到 16 级）。
- 速度着色轨迹：`domain/TrackSpeed.kt` 由 `trip/track` 的坐标与 `times`（解析为 `TrackPoint.timeMs`）计算相邻点速度（km/h，过滤 dt≤0 或 >60s 的无效段并用邻值填充，±2 段滑动平均去抖）；颜色按本次行程最高速度归一化：最高速度取 95 分位并封顶 120 km/h（超过 120 时按 120 作为基准），归一化比例 0→1 映射六档色带 深红 `#B71C1C`、红 `#E53935`、橙 `#FB8C00`、黄 `#FDD835`、浅绿 `#8BC34A`、亮绿 `#7ED957`（0 / 0.22 / 0.45 / 0.68 / 0.86 / 1.0 停靠点间线性插值），逐点取相邻两段颜色均值实现平滑渐变。能力核实：高德 Android 3D 地图 SDK key 仅用于底图渲染，无法查询轨迹点的道路等级或速度；高德 Web 服务中驾车路径规划只返回规划路线与耗时、交通态势仅返回实时路况且需要 Web 服务 key，猎鹰轨迹道路属性为需另行申请的高阶服务，均无法用于历史轨迹点的道路等级着色，因此统一采用最高速度归一化。先在全量轨迹上计算逐段速度与 95 分位最高速度，点数超过 161 时再均匀抽稀并把抽稀区间内的原始段速度取均值，避免抽稀后相邻点间隔超过 60 秒使有效段不足一半而回退单色。osmdroid 用 `SpeedTrackOverlay` 逐小段 `drawLine`（圆头衔接形成渐变）；高德 SDK 用单条 `PolylineOptions.useGradient(true).colorValues(...)` 渐变线；无时间戳的轨迹回退原橙色单色线。地图下方显示「通畅 → 拥堵」六色图例与归一化最高速度（封顶时标注「最高 120 km/h（封顶）」），不再显示下方文字注释。
- 轨迹回放：`ReplayPath` 将轨迹抽稀到最多 240 点并按累计里程插值；播放/暂停与重播以图标按钮放在地图控制栏左侧（`ReplayControls`，嵌入与全屏地图共用，其他地图不显示），地图下方不再有回放按钮行与进度条，全屏也不显示「轨迹回放中」标签；`speedAt(progress)` 返回当前段速度（km/h），回放标记用「上方速度气泡 + 下方圆点」图标（`replaySpeedBitmap` 按速度文本缓存），随进度同步显示速度；无速度数据时回退普通圆点标记。
- 近30天能耗：直接读取 `data_page.energyStat`（与小米汽车 App 同源）：平均电耗 `avyEnergyConsumption`、最佳电耗 `bestEnergyConsumption`、超越百分比 `rank`、省份 `province`，存入 `DataPageSummary`（新增 `energyProvince`）。卡片圆环按 `EnergyShare.percent(rank)` 绘制绿色弧长，圆心显示百分比，下方文案 `EnergyShare.subtitle(province)` →「超越{省份}车友」（无省份回退「超越同城车友」）。不再从本地行程详情聚合，`RecentEnergyCalculator` 已移除。布局 `schema` 5 的迁移会为旧总览在「驾驶方式」分组后补入 `dash_energy` 卡片组（卡片 key `dash.energy30`）。
- 续航字段：`4.4.3` 为动态续航（按近期能耗估算）、`4.4.18` 为 CLTC；`StatusInfo.dynamicRange` 与 `wltcRange` 均取 `4.4.3`，`cltcRange` 取 `4.4.18`，`remainingRange` 优先动态续航、缺失时回退 CLTC；`dash.range`（动态续航）展示 `remainingRange`，`status.wltc_range`（「续航(WLTC)」）展示 `wltcRange`。
- 深浅色主题：高德 SDK 切换 `MAP_TYPE_NIGHT` 夜间模式（使用高德自带夜间配色）；osmdroid 复用原生瓦片源与缓存，通过 `TintedTilesOverlay` 在绘制瓦片层时应用 `ColorMatrixColorFilter`（不修改位图，不影响分辨率、缩放与瓦片缓存），深色矩阵为「反转亮度、保留色相」：`out = 272 - L + 0.6 * (rgb - L) + tint`，蓝黑底色 `#15171A`、水域深蓝 `#2D4972`、绿地暗绿 `#344824`、注记浅灰 `#BBC0CC`，切换主题时仅切换图层开关并重绘，轨迹与标记保持原色。界面视觉规范（v1.8.0 起，参考小米汽车 App 的层级与质感）：页面使用纵向微渐变画布（深色 `#111317 → #090A0C`，浅色 `#FBFBFD → #F3F4F6`），外层卡片 20dp 圆角、纵向微渐变（深色 `#1E2026 → #17191D`，浅色 `#FFFFFF → #FBFBFD`）+ 8% 白色 / `#E6E8ED` 细描边，内嵌小面板 14dp 圆角使用 `surface2`（深色 `#23252B`，浅色 `#F3F4F7`）；强调色统一为蓝（深色 `#3E82F7`，浅色 `#2B6FF2`），`data` 同为蓝色，绿色 / 琥珀 / 红色仅作状态语义。字号整体收敛：模块标题 `titleMedium`（13sp 半粗、次级文字色 `text2`），卡片数值 `headlineSmall`（19sp 半粗），标签 / 单位 / 说明 `labelSmall`（10.5sp），顶栏标题 21sp 加粗 + 10.5sp 副标题。顶栏为自绘紧凑顶栏（高 58dp + 状态栏内边距），右侧操作按钮为 34dp 圆形轻量按钮（半透明面板底 + 细描边）；底部导航为贴底通栏（参考小米汽车 App）：`surface` 底色 + 顶部 1dp `border` 细分割线、高 56dp，贴合底部系统手势区；每项图标 22dp + 10.5sp 文字，选中项仅将图标与文字高亮为 `accent` 并加半粗，不再绘制胶囊底色或投影。主题在设置页可选跟随系统 / 深色 / 浅色；`MicarRoot` 顶栏同时提供深浅色快捷切换按钮（浅色显示 `DarkMode` 月亮切到深色、深色显示 `LightMode` 太阳切到浅色，直接写入设置 `theme=light/dark`）。
- 输入法避让：根布局对 NavHost 应用 `consumeWindowInsets(inner)` + `imePadding()`，键盘弹出时内容区收缩且页面可滚动；电价设置页输入框通过 `BringIntoViewRequester` 在聚焦/键盘高度变化时滚动到可见位置，并配置 `ImeAction.Done` 收起键盘。
- **区域模式**：足迹地图可切换「路线 / 区域」。区域数据来自 `assets/regions.bin`（魔数 `MCREG1`，约 5MB，3279 个区域：34 省、370 市、2875 区县，边界经抽稀，顶点以 E5 整数存储），由 `RegionIndexCodec` 解析为 `RegionIndex`。直辖市/港澳在省级轮廓下合成市级节点，无下级文件的县级市与台湾省由父级轮廓合成兜底；`RegionIndex.locate(lng, lat)` 按省 → 市 → 区县逐级做多边形包含判定（bbox 过滤 + 射线法），边界缝隙按最近中心兜底，`footprint(tracks)` 以约 200m 网格缓存定位结果并去重汇总为「N国家/N省/N城/N区(县)」。地图按缩放阈值显示层级（省始终显示，市 ≥ 5.5，区县 ≥ 8.5），同色系填充由浅到深；osmdroid 与高德 SDK 分别构建 Polygon overlay，通过 `setEnabled` / `setVisible` 切换层级，重置视图适配已点亮区域范围。

## 测试

单元测试位于 `app/src/test/java/com/ldstudio/micarassistant/`，覆盖时间解析、车况与胎压换算、里程曲线视口、行程之最、轨迹回放、请求配置与业务错误识别、备份 ZIP 加解密、备份脱敏导出（车牌/VIN/地址/坐标平移/标识匿名一致性与导入拦截）、隐私脱敏、调试包打包与脱敏、日志滚动与容量上限、自适应限流与恢复、同步进度与游标修复、行程失败退避、按上次完整同步日逐日补探与重拉、空日期缓存过期、启动自动补同步与 HTTP 可重试分类、行政区划解析与足迹定位、分时电价编解码与电费估算（含跨天时段、4 位小数、默认电价与重叠检测）、自定义布局（默认布局为总览/行程/统计/充电四模块、模块/分组/卡片增删改排序与指定位置重排、卡片跨组/跨模块移动、卡片组跨模块移动与组内重排、卡片实例独立重命名、同卡片跨组复用、固定模块保护、组 id 冲突处理、旧版车型卡片拆分迁移、旧车况模块并入总览与模块顺序迁移、编解码与异常数据归一化）、WGS-84→GCJ-02 坐标转换（实测行程详情终点与轨迹末点对应关系、境外与非法坐标透传）、速览派生指标（今日/昨日/本周/近 7 天/本月里程与行程、时长与均值、充电聚合、月度字段、缺失回退与异常输入）、实时 GPS 解析与 WGS-84→GCJ-02 转换、iid 探测表达式解析（范围展开、去重、非法/反向范围忽略、上限 80、预设有效）、月度 `noaStats`/能耗占比/最长行程时长解析、轨迹速度计算与归一化着色（坐标+时间算速度、缺失时间回退、无效时间间隔填充、慢行程按自身最高速度归一化、最高速度超过 120 封顶、六档色带端点（亮绿端 `#7ED957`）与渐变平滑、全量算速度后抽稀聚合、长行程稀疏点不回退单色、分段上限、回放 speedAt、times 解析为北京时间）、卡片宽高档位与自适应排布（默认自适应、自然高度、手动档位设置与持久化、同行对齐与独占一行铺满、手动高度不拉伸、全宽 KPI 合并第二/三行并按两行高度排布、停车地图可选高度、整行卡片保护、非法档位归一化、旧版 null 档位与重复卡片迁移、选择器批量增删）、实时状态与通知（周期归一化、前后台动态间隔（后台取设置值与 60 秒较大值）、D→P/充电口联动判定、全部 iid 实时轮询覆盖与 iid 合并保留偶发缺项、异常监测阈值/分类开关/权限/恢复撤销）、卡片目录分类重划分（实时 iid 卡片集中于「实时状态」、分类完整性与绿点标记一致）等。

```bash
./gradlew :app:testDebugUnitTest
```

## 发布流程

1. 递增 `app/build.gradle.kts` 中的 `versionCode` 与 `versionName`。
2. 在 `core/AppInfo.kt` 的 `changelog` 顶部新增对应版本记录，并同步更新 `README.md` 的当前版本与 `CHANGELOG.md`。
3. 运行单元测试并构建签名 Release：`./gradlew :app:testDebugUnitTest :app:assembleRelease`。
4. 使用 `apksigner verify` 与 `aapt2 dump badging` 校验签名与版本信息。

## 已知限制

- 小米汽车接口为非公开协议，存在变更、限流或失效风险。
- 当前只读展示，不包含控车等写操作；多车时可在任意模块页顶栏车辆名右侧切换车辆。
- 同步依赖本机网络，登录态失效后需重新扫码。
- 调试 ZIP 已脱敏但未加密，分享前建议自行检查。
