# 米车助手 Android · 开发进度

> 最后更新：2026-12-26（v1.0.27）

## 1. 当前状态

| 项 | 状态 |
|---|---|
| 版本 | 1.0.27（versionCode 28） |
| 构建 | `assembleDebug` / `assembleRelease` 通过 |
| 单元测试 | 41 项通过（时间/车况/里程曲线/行程之最/协议解析/请求配置一致性/设备列表解析/设备号复用/能耗与评分极值/备份 ZIP 加密与新旧格式兼容/回放路径/图表视口缩放与平移） |
| 真机扫码联调 | v1.0.21 真机确认：可扫码登录、选择本机设备后不与小米汽车 App 挤登录、可正常同步数据（已验证基线） |
| 高德官方 SDK 实机验证 | 未完成（需要用户 Key 与绑定 SHA1 的真机验证） |
| 签名 | 已生成本地 release keystore（不入 git），产出正式签名 APK（v2 签名校验通过） |
| Git | 本地仓库，已提交源码/文档，排除敏感文件（首个提交 `80025e2`） |
| 交付 APK | `/workspace/米车助手-v1.0.27.apk`（每次构建删除旧 APK，只保留最新版本） |

## 2. 已完成的开发阶段

| 阶段 | 内容 | 结果 |
|---|---|---|
| 0 | 环境准备：OpenJDK 17、Android SDK platform 36 / build-tools 36.0.0、Gradle wrapper 8.14.3 | 完成 |
| 1 | 工程骨架：AGP 8.12.3、Kotlin 2.2.21、Compose BOM 2025.12.01、Room、WorkManager、OkHttp、osmdroid、高德 3dmap | 完成 |
| 2 | 协议层：XiaomiClient 扫码/长轮询/续期/ICCC 接口、Cookie 解析、vid 解码、错误分类 | 完成 |
| 3 | 存储：Room 三表（raw_records/vehicles/sync_state）、Keystore AES-GCM 凭据、DataStore 设置 | 完成 |
| 4 | 同步：9 阶段游标引擎、批处理/续跑/401 处理、WorkManager 周期与续跑 Worker | 完成 |
| 5 | 计算：车况 iid 解析与胎压换算、累计里程曲线、行程之最、轨迹抽稀、月度/充电聚合 | 完成 |
| 6 | 界面：登录、总览、行程/足迹、充电、能效、车况、原始记录、设置、关于/更新日志 | 完成 |
| 7 | 地图：osmdroid 高德公开瓦片、高德官方 SDK + Key、轨迹与起终点、轨迹回放 | 完成（真机待验证） |
| 8 | 备份：兼容网页版的 JSON 导出/导入、幂等合并、车辆快照重建；导出压缩为 ZIP（可选解压密码 AES-256 加密），导入加密 ZIP 提示密码 | 完成 |
| 9 | 测试/发布：单元测试、lint、Debug/Release 构建、正式签名、文档与 git 提交 | 完成 |

## 3. 关键实现说明（便于后续接手）

### 3.1 同步游标
- 游标以 JSON 存于 Room `sync_state` 表，key=`sync_cursor`，字段与网页版一致：`phase/vid/months/monthIdx/chargeMonths/chargeIdx/doneChargeMonths/activeDays/dayIdx/pendingTrips/emptyDays/lastRun/lastOk/lastError/records`。
- 每完成一个阶段即落盘；异常时保留当前游标并记录 `lastError`，不覆盖 `lastOk`。
- `details` 阶段完成后游标回到 `cars` 并返回 `completed=true`；手动同步与 Worker 据此判断一轮完成。
- Worker 单次最多运行 8 分钟；未完成时入队一次 `micar-backfill-sync` 继续，避免 WorkManager 10 分钟限制。
- 请求失败不自动高频重试；Worker 对 IO 异常使用 WorkManager 退避重试。

### 3.2 数据字段与时间
- `trip/list` 的 `tripStartTime` 为毫秒时间戳；`trip/detail` 的 `tripStartTime` 为北京时间字符串；统一 `TimeUtil.parseTime` 处理。
- `raw_records` 主键 `(source, biz_key)`，UPSERT 时保留 `first_seen`，`vid`/`occurred_on` 为空时保留旧值。
- 车况胎压：优先按字符串内单位（kPa/bar/psi/Pa）换算，其次按 `9.5.1` 单位与数值量级推断。
- 最高速度统计过滤 <10km 行程；无符合条件时回退全量。
- 轨迹起点/终点取轨迹首尾点，不用 `trip/detail` 的起终点坐标（存在偏差）。

### 3.3 地图
- `ui/map/MicarMap.kt` 统一入口：`mapProvider=amap && amapKey 非空 && amapPrivacyAgreed` 时使用高德 SDK，否则使用 osmdroid 公开瓦片。
- 高德 SDK 初始化前调用 `MapsInitializer.updatePrivacyShow/updatePrivacyAgree/setApiKey`。
- 高德 Key 绑定包名与签名 SHA1，设置页实时读取当前包名与签名 SHA1 展示。

### 3.4 登录与鉴权要点（v1.0.1–v1.0.3 修复）
- 真机验证发现：生成二维码后把 App 切到后台再扫码会提示"二维码已过期"，小窗不切后台则可扫码成功 → 原因是系统冻结后台进程/网络导致 `lp` 长轮询中断，二维码票据被服务端作废。v1.0.3 起扫码等待期间启动 `QrSessionService`（dataSync 前台服务）保活，成功/取消/过期时停止。
- 业务请求已对齐公开实现 `xiaomicartoken` 与 `micar_homeassistant`：Cookie 补 `mobileId/ph/slh/ssecurity`，请求头补 `request-source: app`、`mobileid` 与 `device*` 设备信息。
- 401 恢复阶梯（`SyncEngine.recoverFrom401`）：`loginDevice` 注册设备 → 设备列表 `/v3/device/user/list` 取手机设备号 → 带 `clientSign=Base64(SHA1("nonce=<nonce>&<ssecurity>"))` 的静默续期 → 逐个尝试备用 `cUserId` 候选。不再在同步开始前主动续期覆盖刚扫码拿到的 token。
- `qrPoll` 以会话方式把 `lp` 响应 Cookie 带入后续跳转；`cUserId` 优先级与网页版一致（最终回调 Cookie → `lp` 响应字段），其余来源仅作 401 备用候选。
- 登录页底部"诊断日志"：记录请求状态、Cookie 名与长度、token 前缀长度、错误响应体片段（均已脱敏），排查时可复制发给开发者。
- `qrInit` 的 `qs` 必须与网页版一致：传预编码值 `%3Fsid%3D...%26_json%3Dtrue`，经 URL 编码后最终为 `qs=%253F...`（单次编码会导致扫码/换票失败）。
- `refreshAuth` 跟随 `location` 时必须携带 `passToken/userId/deviceId` Cookie；只跟随不带 Cookie 会把有效 `serviceToken` 覆盖为无效值，业务接口全部 HTTP 401。
- 跳转链路里只以最终响应的 `Set-Cookie` 优先，`cUserId` 需取长 ID（非 `passToken` 的短数字 uid）。
- `lp` 长轮询会被挂起约 1 分钟，使用独立 58s 超时客户端；超时/网络异常继续轮询，不要终止二维码会话。
- 续期后的 `serviceToken` 若被业务接口判定 401，先回退续期前的凭据重试一次；仍失败才清空凭据并回到登录页。

### 3.5 界面交互与稳定性修复（v1.0.4）
- `MileageChart` 支持点击/横向滑动选择日期点，显示竖线、高亮点与浮层（日期、累计 km、当日 +km / 当前总里程）；尾段口径与网页版一致。
- `BarChart` 使用 `BoxWithConstraints + horizontalScroll`，每个柱子最小槽宽 46dp；月份超过屏宽时可左右滑动，首次展示自动滚到最右（最新月份）。各页面不再截断月份。
- 轨迹回放：`ReplayPath` 将轨迹均匀抽稀到最多 240 点并按累计里程插值；回放时长 4~20 秒，33ms 更新进度，支持播放/暂停/重播与进度状态。状态隔离在 `TripMapCard`，回放刷新不会重组整个行程列表。
- 地图图层按 `geometryKey` 增量更新：仅在轨迹变化时重建折线/起终点并 fitBounds；回放时只移动独立回放标记，避免每帧清空重绘全部图层。
- 列表稳定性：`loadDetails/loadCharges/loadMonths` 去重，防止 Lazy 列表重复 key；地图绘制轨迹上限 4000 点；`selectTrip` 取消上一个详情加载任务；单点/重合坐标防护；地图 `onRelease` 异常捕获。
- 足迹页「每日行程」列表限高 340dp，超出后列表内部独立上下滚动；清空本地数据需输入「确认清空本地数据」后才可确认。

### 3.5.1 地图渲染与布局优化（v1.0.5）
- 地图空白根因：`AndroidView` 首次 `update` 时地图尚未 measure，`width/height` 为 0，`zoomToBoundingBox` 静默失败后不再重试；改为记录 `pendingFit` 并在 `addOnLayoutChangeListener` 中尺寸就绪后补做定位（osmdroid 与高德 SDK 同一策略）。高德 SDK 增加 `onResume/onPause/onDestroy` 生命周期绑定。
- 标记点不可见根因：osmdroid `Marker` 依赖 Drawable 固有宽高，`GradientDrawable` 固有尺寸为 -1。改为用 Canvas 绘制带白边的位图圆点：起点蓝点 `#2F7CF6`、终点红点 `#E5484D`、回放点 `#00B8A9`（22dp）；高德 SDK 同步使用位图圆点并设置锚点居中。
- 回放：保留 `ReplayPath` 里程插值，回放点置于高亮位图标记并置顶，新增进度条与百分比；地图卡片在无轨迹时显示「暂无轨迹数据」占位。
- 足迹页：地图卡片移到「每日行程」上方；`selectedDays` 首帧即初始化为筛选结果全集（不再先空后补），进入页面立即有轨迹；每日行程列表仍限高 340dp 滚动。
- 行程页：行程列表改为卡片内 `LazyColumn` 限高 380dp 独立滚动；「常去地点」限高 220dp 滚动；详情卡改用 `InfoGrid`。
- 布局：`InfoCard` 默认单行省略、最小高 58dp；`InfoGrid` 每行 `IntrinsicSize.Min + fillMaxHeight` 等高；`KpiCard` 最小高 92dp；`SectionTitle` 标题/附注单行省略。车型/车牌卡片值按「车型\n车牌」两行展示，车牌不折行；调整字体层级（正文 13.5sp、标题 18sp、辅助 12.5/11.5sp）；设置页地图服务选择支持横向滚动。

### 3.5.2 功能对齐与布局优化（v1.0.6）
- 功能对齐（对照 `xiaomiev-cf`）：足迹「常去地点」去掉 Top 12 截断，全部地点按次数降序、限高滚动；能效「行程之最」点击后由 `MainViewModel.focusTrip` 选中行程并写入 `tripFocusDate`，行程页自动切回「行程」子页、把年/月/日筛选定位到当天并重置行程类型为全部（与网页版行为一致）；地图新增全屏弹层（`DialogProperties(usePlatformDefaultWidth=false, decorFitsSystemWindows=false)`）与起终点标记点击提示（osmdroid 用 Marker 点击监听、高德 SDK 用 `setOnMarkerClickListener`，Toast 显示「起点/终点 · 地点名」）。
- 行程页：选中行程改为「当前筛选结果内优先、否则回退首条」，避免筛选后仍显示范围外详情；回放按钮状态修正为 播放 / 暂停 / 继续 / 重播（原结束态两个按钮同名「重播」）；移除详情卡「已加载全量轨迹点」技术提示；起终点地址允许两行展示；筛选下拉增加箭头与选中态；行程/足迹改为等宽分段标签并加图标。
- 布局与可读性：新增 `KpiGrid`（`IntrinsicSize.Min` + `fillMaxHeight`），总览/行程/充电 KPI 同行等高；统一列表卡内边距为 12dp；所有横向筛选/主题按钮行可横向滚动，防止小屏或大字号溢出；总览移除与顶栏重复的同步/设置/车况/行程按钮（信息顺序与网页版一致）；「座舱温度」合并为「座舱 / 设定」单行、智驾占比压缩为「85% · 1234 km」（v1.0.7 起改为分行展示）；能效月度卡的数值与单位分离；设置页各接口记录数改为可折叠两列展示（默认收起）；原始记录展开限制 6000 字符、最多 72 行，并提供「复制完整 JSON」，避免超大 `trip/track` JSON 造成测卡顿。
- 系统适配：`MainActivity` 启用 `enableEdgeToEdge()`；`Theme` 不再写废弃的 statusBarColor/navigationBarColor，仅维护系统栏图标明暗；登录页与启动页增加 `systemBarsPadding()`；顶栏副标题无同步记录时显示「尚未同步」；行程页标题改为「行程与足迹」。
- 数据/功能无破坏性变更：协议、同步引擎、Room 表结构、备份格式保持不变。

### 3.5.3 卡片分行与离线查看（v1.0.7）
- 多值分行：`KpiCard.sub` 支持两行（`maxLines = 2`），总览智驾占比改为「智驾占比」主值百分比、副值里程各占一行；座舱温度改为「车内温度 / 设定温度」两行；平均电耗副值「标题 / 排名」分行；充电次数副值「快充 N 次 / 慢充 N 次」分行；行程之最底部拆为日期一行、起终点路线（可折两行）；足迹每日行程副行改为三列（次数 / 均速 / 最高），总览信息卡标题统一为「最近行程与充电」。
- 去除「·」拼接：`MicarMap` 起终点标记标题改为「起点：」「终点：」；`TripsScreen`/`ChargingScreen` 等副标题改为中文逗号；`AboutScreen`/`LoginScreen` 副标题改为空格/逗号；剩余「·」仅用于关于页更新日志列表项符号。
- 离线查看：`AppUiState` 增加 `hasLocalData`（启动时由 `repo.countAll()` 判定，加载总览后用条目数更新）。`MicarRoot` 门控改为 `!bound && !hasLocalData` 才显示登录页；`AuthExpiredException` 与 `logout()` 只清凭据和绑定标记、不清本地数据；`syncNow()` 未绑定时 toast 提示并返回；`SettingsScreen` 同步按钮未绑定时显示「扫码绑定后同步」并直接发起 `startQr()`；`SyncWorker` 遇 `AuthExpiredException` 返回失败不自动清空凭据；只有「清空本地数据」才会把 `hasLocalData` 置 false。
- 未绑定状态：顶栏副标题「未登录，仅查看本地数据」，总览顶部 `ErrorBanner` 提示离线并带「去设置」按钮，设置页绑定状态与说明文案区分未登录/正常。
- 无破坏性变更：数据库、同步引擎、备份格式与地图行为不变。

### 3.5.4 本机设备信息与地图圆点（v1.0.8）
- 新增 `core/DeviceProfile`：读取本机 `Build.MODEL` / `Build.MANUFACTURER` / `Build.VERSION.RELEASE` / `Build.VERSION.SDK_INT` / `Build.DISPLAY`，并通过系统属性 `ro.product.marketname`（失败时用 `Settings.Global.DEVICE_NAME`）获取营销名；`AppContainer` 初始化时注入应用 Context。所有字段做 ASCII 清洗，读取失败或含非法字符时回退 `Constants` 默认值。
- 请求设备信息：`XiaomiClient` 的 `loginDevice` 与业务请求头（`devicemodel` / `deviceosversion` / `androidsdkversion` / `devicevendor` / `deviceappversion*`）改用 `DeviceProfile`；通过 Manifest `<queries>` 读取本机已安装小米汽车 App（`com.mi.car.mobile`）的 `versionName`/`versionCode` 作为设备应用版本（未安装回退 2.3.25 / 26040914）。护照 UA 使用本机型号与系统构建号；业务 UA 改为 Android 端 `okhttp/3.14.9`。`qrInit` 成功后诊断日志记录一条 `DEVICE` 摘要便于真机核对。
- 设备号：`qrInit` 改用 `DeviceProfile.localDeviceId()`，首次生成 `an_<uuid>` 后持久化到 SharedPreferences（`device_profile`）；`fetchPhoneDeviceId` 在账号设备列表中优先选择 `deviceId` 为 `an_` 且 `modelName`/`model`/`deviceName` 与营销名或型号匹配的本机设备，无匹配再回退首个 `an_` 设备。
- 地图圆点：`MicarMap` 的起终点圆点直径由 14dp 缩小为 4dp（`ENDPOINT_DOT_DP`），v1.0.9 起调整为 8dp；`dotBitmap` 最小像素由 12 降为 8，白边宽度改为随尺寸等比缩放（`sizeDp * 0.14`，0.6~3dp），小圆点不被描边盖住；回放圆点保持 22dp。osmdroid 与高德 SDK 同步调整。
- 新增 `DeviceProfileTest`（3 项）：JVM 环境下安全回退、本机设备名匹配、设备号稳定复用。

### 3.5.5 地图手势与页面滚动隔离（v1.0.10）
- `MicarMap` 新增可选回调 `onTouchActive: ((Boolean) -> Unit)?`：在内嵌地图的 Canvas 修饰符上使用 `pointerInput` 在 `PointerEventPass.Initial` 监听按压状态（不消费事件、不干扰地图原生拖动/缩放/点击），按下回调 true、全部抬起或取消回调 false，组合销毁时 `finally` 兜底复位。
- 行程页与足迹页各自维护 `mapTouching` 状态，传给整页 `LazyColumn(userScrollEnabled = !mapTouching)`；手指按在地图上期间页面不响应上下滚动，抬手恢复；地图外或列表内部滚动不受影响。全屏地图位于 Dialog 中，不注册该监听。
- 未修改地图引擎与轨迹绘制。

### 3.5.6 充电列表限高与组件样式统一（v1.0.11）
- 充电记录由顶层卡片列表改为与行程列表一致的 `ListCard`：标题「充电记录」+ `共 N 条，上下滑动查看`，内部 `LazyColumn` 限高 `ListMaxHeight = 360.dp` 独立滚动，空态改为卡片内提示，条目间距与行程列表统一为 10dp。
- `Components.kt` 新增统一常量与组件：`CardShape`（16dp）、`PanelShape`（12dp）、`ListMaxHeight`（360dp）、`ListCard`（`MicarCard` 12dp 内边距 + `SectionTitle` + 8dp 间距）。`MicarCard` 默认内边距由 14dp 统一为 12dp；`InfoCard` 使用 `PanelShape`。
- 列表统一：行程列表改为 `ListCard` + `LazyColumn(heightIn(max = ListMaxHeight))`；足迹每日行程与常去地点改用统一限高 `ListMaxHeight`（常去地点外层改为 `ListCard`），标题下间距统一 8dp。
- 图表统一：`BarChart` 与 `MileageChart` 统一为圆角 12dp + surface2 背景 + 6dp 内边距的图表面板，绘图区高度统一 200dp（总高 212dp），柱状图标注字号由 9sp 调整为 10sp；各图表卡片标题下间距统一 8dp。
- 地图统一：`MicarMap` 内嵌面板使用 `PanelShape`（圆角 12dp、surface2），行程地图与足迹地图卡片内边距统一 12dp、标题下间距 8dp、地图高度 240dp。
- 原文档/注释中具体机型字样改为泛化描述（本机设备信息）。

### 3.5.7 修复与小米汽车 App 的登录冲突（v1.0.12）
- 根因：v1.0.3 起 `refreshAuth` 使用账号设备列表里小米汽车 App 的设备号（`phoneDeviceId`）作为 `deviceId` Cookie 续期，Passport 将同一设备号上的会话替换，把同机小米汽车 App 顶下线；v1.0.8 的“设备列表优先匹配本机设备”让该设备号更固定命中。
- 对齐网页版登录协议：`qrInit` 每次扫码生成新的随机 `an_` 设备号；`refreshAuth` 只使用 `auth.deviceId`，不再读取/回退 `phoneDeviceId`；移除 `fetchPhoneDeviceId`、`loginDevice` 及 401 恢复中的设备列表/设备注册步骤，仅保留带 `clientSign` 的静默续期与备用 cUserId 重试。
- 不再读取本机设备信息：登录/续期 UA 改用 `Constants.UA_PASSPORT`，业务 UA 改用 `Constants.UA_HTTP`，设备头改用固定模拟机型（25128PNA1C / Android 15 / 小米汽车 2.3.25）；删除 `DeviceProfile`、`DeviceProfileTest`，移除 `AppContainer` 初始化与 Manifest `<queries>`。
- 旧凭据兼容：`XiaomiAuth.phoneDeviceId` / `deviceRegistered` 字段仅用于兼容旧数据，不再参与请求；升级后旧登录态续期也会使用自身独立设备号，必要时重新扫码会生成全新独立设备号。
- 单元测试由 22 项变为 19 项（移除本机设备信息测试）。

### 3.5.8 地图气泡、行程详情合并与更新日志滚动（v1.0.13）
- 地图空白弹窗：osmdroid 的 `Polyline` 点击默认调用 `onClickDefault` → `showInfoWindow()`，因折线无标题而显示空白 InfoWindow；现为每条折线设置 `setOnClickListener { _, _, _ -> true }` 消费点击。高德 SDK 设置空 `setOnPolylineClickListener`。
- 起终点地点提示：`MicarMap` 新增 `markerInfo` 状态，osmdroid 标记与高德标记点击回调均上抛 `onMarkerClick(text)`；内嵌与全屏地图底部叠加 `MapMarkerBubble`（圆角卡片、起终点色点、最多两行、5 秒自动消失、点击关闭），替换系统 Toast；全屏回放中提示在气泡显示时隐藏避免重叠。
- 行程详情合并：删除独立 `TripDetailCard` 与 `detailDateTime`；在行程列表卡片顶部显示「选中行程 + 日期时间」、`TripExtraInfo`（最高车速 / 能耗 / NOA 里程三列 `ExtraMetric`，驾驶评分、能耗构成两行单行横向滚动 chips），详情优先取 `selectedTripData.detail`，未返回时回退列表详情；不再重复列表卡片已有的起终点、里程、时长、平均速度。
- 更新日志限高：`AboutScreen` 的更新日志改为 `ListCard`，内部 `Column` 限高 `ListMaxHeight = 360dp` 并 `verticalScroll`，meta 显示版本数量与滑动提示。

### 3.6 构建环境注意
- 本沙箱 `/root/.gradle/init.gradle` 存在语法错误（`mavelCentral()`），因此构建时设置 `GRADLE_USER_HOME=/opt/gradle-home` 隔离。
- `local.properties` 写入 `sdk.dir=/opt/android-sdk`，不入 git。
- 高德 3dmap Maven 制品为 jar，已确认原生库会打进 APK（arm64-v8a / armeabi-v7a）。

### 3.5.9 修复扫码后 401 与扫码弹窗布局（v1.0.14）
- 401 根因分析：v1.0.12 业务请求把网页版 iOS `Runner/...` UA 与 Android 设备头（`deviceostype: android` / `devicemodel` 等）混用，同时移除了 `loginDevice`，与网页版（仅 `serviceToken`+`cUserId`、无设备头）和 `xiaomicartoken`（Android 完整设备头且先 `loginDevice`）两套可工作配置都不一致，ICCC 网关判定请求异常返回 401。
- 业务请求改为两套各自内部一致的配置：默认 `WEB`（与网页版逐项一致：`Constants.UA_HTTP`、Cookie 仅 `serviceToken`/`cUserId`、无设备头）；401 时自动切换 `ANDROID_APP`（`okhttp/3.14.9` + 与登录 UA 同一套的 Android 设备头 + 完整 Cookie），并在该配置下先调用 `loginDevice` 注册本次扫码的独立设备。恢复成功后把 `apiProfile` 写入凭据，后续同步沿用。
- `refreshAuth` 按配置区分 `clientSign`：网页配置不带、Android 配置带；续期设备号仍只用本次扫码的 `auth.deviceId`，不读取账号设备列表与小米汽车 App 设备号。
- `qrPoll` 的 `cUserId` 改为按优先级候选取长 ID（含非数字字符或更长），避免短数字 uid 导致全部业务接口 401；诊断日志补充 `tokenLen`、`cUserIdLen` 与请求配置名。
- 扫码绑定弹窗由 `AlertDialog` 改为自定义居中 `Dialog`：标题、220dp 二维码、提示文字居中，底部「关闭 / 刷新二维码」等宽并排，修复原弹窗内容偏左、按钮靠右的不对齐问题。

### 3.5.10 更新日志折叠、调试信息与二维码保存/链接登录（v1.0.15）
- 关于页：更新日志卡片从页面中部移至最下方，默认收起；标题行可点击展开/收起（箭头 + 共 N 个版本提示），展开后列表限高 360dp 并在卡片内上下滚动。
- 调试信息：新增 `ui/DebugReport.kt`，汇总应用版本、Android 系统环境、绑定/同步/二维码状态、凭据摘要（`apiProfile`、token/cUserId/deviceId 等只输出长度与前 4 位、`cUserIdAlt` 数量、历史字段）以及最近 200 条诊断日志；新增 `DebugInfoDialog`，支持复制全部、分享、清空日志。登录页底部按钮改为「调试信息」，设置页账号绑定卡片新增「调试信息（登录 / 同步）」按钮，扫码弹窗报错时也可直接打开。
- 二维码保存：新增 `core/QrImageSaver.kt`，用 OkHttp 下载二维码 PNG 并写入系统相册（Android 10+ 使用 MediaStore `Pictures/MicarAssistant`，无需权限；Android 8/9 申请 `WRITE_EXTERNAL_STORAGE`，Manifest 已限制 `maxSdkVersion=28`）；登录页与设置页扫码弹窗均提供「保存二维码 / 保存二维码到相册」按钮。
- 链接登录：新增共用组件 `ui/QrSupport.kt`（`QrImageBox`、`QrLoginLinkActions`、`rememberSaveQrAction`）；登录页与设置页扫码弹窗在二维码有效时均显示「打开登录链接」与「复制链接」两个入口，修复设置页扫码弹窗缺少链接登录入口的问题。
- 诊断日志单行长度上限由 300 提高到 600，避免 401 日志中的响应体摘要被截断；设置页扫码弹窗内容限高（屏幕高度 86%）并支持内部滚动，避免小屏/大字体下按钮被裁切。

### 3.5.11 行程卡片信息整合、评分折叠与地图主题适配（v1.0.16）
- 行程卡片信息整合：移除行程列表卡片顶部的「选中行程」信息块与 `TripExtraInfo`/`ExtraMetric`/`PerfRow`，每张 `TripCard` 自身展示完整信息；底部改为用时、均速、最高、能耗、NOA 五项紧凑指标（`MiniMetric`，等宽小列，避免折行）；平均车速缺失时仍按里程/时长回退计算；NOA 里程为 0 时显示「—」。
- 评分折叠：能耗构成独立一行（`PerfChipsRow`，标签可横向滑动），右侧新增 28dp 圆形按钮（圆圈内 `KeyboardArrowDown`/`KeyboardArrowUp`），点击展开/收起驾驶评分；展开状态按 `tripId` 用 `rememberSaveable` 保持；无驾驶评分数据时不显示按钮，两者都为空时不显示该行。
- 地图主题适配：osmdroid 复用 `MapView.tileProvider` 并将瓦片图层替换为 `TintedTilesOverlay`，暗色主题下通过 `ColorMatrix`（降饱和 0.35 → 反色 → 压暗偏蓝）对瓦片层 `saveLayer` 应用滤镜，轨迹线/起终点/回放点不受影响；地图底色同步为主题 `surface2`；主题切换时在 `AndroidView.update` 中刷新滤镜与底色并重绘。高德 SDK 原有 `MAP_TYPE_NIGHT` 逻辑保留。
- NOA 排查：`parseTripDetail` 兼容 `noaMileage`/`noaMileageMeters`/`noaDistance`/`noaDistanceMeters`/`pilotMileage` 等字段并取首个非零值；`loadTripDetail` 在诊断日志 `[TRIP]` 记录当前行程详情实际返回的 NOA 相关字段与全部字段名（脱敏），可在调试信息中复制，用于确认接口是否返回 NOA 里程。

### 3.5.12 行程卡片折叠行文案简化（v1.0.17）
- 行程卡片 `PerfChipsRow` 行标题由「能耗构成」「驾驶评分」简化为「能耗」「评分」，与卡片底部指标行的「能耗」保持一致；展开按钮的无障碍描述同步改为「展开评分 / 收起评分」。行标题列宽 52dp 保持不变，布局与交互不变。

### 3.5.13 底部导航排序与可登录基线记录（v1.0.18）
- 底部导航顺序固定为 **总览 → 车况 → 行程 → 能效 → 充电**（`MicarRoot.kt` 的 `tabs` 列表；路由与页面内容不变，启动页仍为总览）。
- **基线记录**：用户真机确认 **v1.0.17（versionCode 18，commit `9511e5d`）可正常扫码登录并同步**，作为登录可用基线保留；其与小米汽车 App 仍存在互相挤登录，待进一步定位，本版不改动登录请求逻辑以免破坏已验证的可用性。
- 挤登录已解决（v1.0.21 真机验证）：扫码后选择常用设备中的本机，以同一 `deviceId`/`mobileId` 绑定，小米汽车 App 保持登录态且同步正常；以此版本作为后续 UI 优化的稳定基线。

### 3.5.14 常用设备选择与手动设备身份配置（v1.0.19，参考 xiaomiev-mate）
- 扫码流程改造：`qrInit(deviceId?, eui)` / `qrPoll(..., eui)` 支持复用已配置设备号并按需发送 `EUI`；凭据 `XiaomiAuth.eui` 随加密凭据保存，`refreshAuth` 自动携带，业务请求仍沿用 v1.0.17 已验证可登录的网页版最小配置。
- 常用设备优先：扫码成功拿到 `passToken` 后调用 `account.xiaomi.com/v3/device/user/list` 拉取账号设备列表，`DeviceIdentityDialog` 展示设备名、型号、在线状态与脱敏 deviceId；用户选择与小米汽车 App 一致的手机后，`bindDeviceIdentity` 以该 deviceId 调用 `refreshAuth(withClientSign=false)` 换取同设备 serviceToken，并持久化 `loginDeviceId`/`loginEui`，后续扫码与续期统一复用。
- 兜底与回退：列表为空/失败或用户不愿选择时，弹窗提供手动填写 deviceId。v1.0.19 曾按随机设备号回退，v1.0.20 起改为复用上次设备号（见 §3.5.15）。
- 非扫码手动配置：设置页「手动配置设备」弹窗要求同时填写 deviceId 与 EUI 才生效，保存后对当前凭据立即以该设备身份续期；两项留空保存只清除显式配置（v1.0.20 起保留上次设备号），只填一项提示需同时填写。
- 调试信息新增 `eui` 是否已配置摘要与 `deviceList` 诊断日志；新增 2 项单测（EUI 请求头、设备列表解析）。

### 3.5.15 固定复用上次设备号，不再每次扫码随机（v1.0.20）
- `UserSettings` 新增 `lastLoginDeviceId`（DataStore key `last_login_device_id`）记录最近一次实际使用的设备号；`qrInit` 成功后立即写入，因此即使首次随机生成也会被记住，下次扫码不再换号。
- 开始扫码时按「显式配置 `loginDeviceId` > 上次设备号 `lastLoginDeviceId` > 旧凭据 `deviceId`（升级兼容）」选取；全空才由 `qrInit` 生成一次 `an_` 设备号。诊断日志记录 `qr device=... reused=true/false`。
- 弹窗「沿用上次设备」或 deviceId 留空时按「上次设备号 > 显式配置 > 旧凭据 > 本次扫码设备号」回退，不改动 `loginDeviceId`/`loginEui`，仅更新 `lastLoginDeviceId`；输入框下方显示当前将沿用的脱敏设备号。
- 选择常用设备或手填 deviceId 时仍写入显式配置并同步更新 `lastLoginDeviceId`；清除手动配置（两项留空）不清 `lastLoginDeviceId`，避免掉回随机换号。
- 新增 2 项纯函数单测覆盖两种设备号选择优先级（`pickPreferredDeviceId` / `pickLastUsedDeviceId`）。
- 真机反馈（v1.0.20）：扫码后选择常用设备中的本机，显示已绑定且小米汽车 App 保持登录态（挤登录问题解决）；但同步停在「准备同步…」、阶段与记录数无变化且无报错。

### 3.5.16 设备身份对齐与同步可观测性（v1.0.21）
- `qrPoll` 生成的 `mobileId` 不再使用随机 UUID，改为与 `deviceId` 一致；`bindDeviceIdentity` 切换设备时同步更新 `deviceId`/`mobileId`，设备号未变但 `mobileId` 不一致时只对齐身份不额外续期，避免 ANDROID_APP 配置下 Cookie 与 `mobileid` 头指向不同设备。
- `SyncEngine.runSync` 增加 4 分钟硬超时：超时写诊断日志、明确报错并释放 mutex，避免长时间无反馈转圈；`CARS` 阶段开始与 401 恢复阶段逐候选刷新界面提示（「检查车辆…」「恢复登录态 i/n…」），401 恢复候选上限由 10 降为 6。
- 真机验证通过（v1.0.21）：可登录、不挤登录、正常同步，已作为稳定基线。

### 3.5.17 信息架构与可视化统一优化（v1.0.22）
- 数据口径盘点：`data_page.stat.carBindDays`（绑定天数）、`stat.totalMileage`（总里程）、`noaStat.adMileage`/`adMileagePercent`（辅助驾驶里程与占比）均有数据；日均里程 = 总里程 ÷ 绑定天数，人驾里程 = 总里程 − 辅助驾驶里程。用户提供的 `refreshResults.iids` 编号（2.7.1 前备箱、2.8.1 后备箱、8.1.1 充电口、4.4.18 CLTC、4.4.3 WLTC、12.1.2 后档加热、10.1.1 哨兵、17.1.5~17.1.7 定时充电等）已接入解析，仍需用「数据快照」核对真实取值语义。
- 总览：平均电耗副标题「御电高手 · 排名 N」合并一行；新增「驾驶方式」辅助驾驶/人驾里程占比条与进度条、「绑定天数」「日均里程」；合并行车速览；累计里程曲线与月度里程趋势移至页面最下方。
- 图表：`MileageChart` 增加横竖网格参考线（随可视区间动态计算最大值与日期刻度）、双指缩放（1~6 倍，以手势中心缩放）、缩放后单指平移、双击重置，使用 `animateFloatAsState` 平滑过渡。
- 同步入口收敛：只保留顶部右上角刷新与设置页「立即同步」，删除车况页「刷新车况」按钮及各页错误横幅的同步重试按钮。
- 颜色规则：核心量化指标统一 `c.data`（橙），状态/描述用 `c.text`/`c.text2`，正常/告警/异常用 `c.ok`/`c.warn`/`c.danger`；KpiItem、InfoItem、StatusCell、MonthCard 逐一对齐。
- 行程卡片：`PerfChipsRow` 4 项以内均分铺满，消除芯片与右侧展开按钮之间空白；字体 10sp、间距 4dp。
- 车况重排：门舱锁闭（车锁/前备箱/后备箱/充电口/车窗）→ 空调座舱 → 远程与定时 → 电量续航 → 胎压。
- 底部「能效」tab 更名为「统计」；行程之最扩展至 17 项（新增单次能耗最高/最低、百公里最省/最费、安全/节能/智能最高分）并新增能耗与评分分组。
- 地图：普通与全屏右下角统一提供放大/缩小/重置/定位/全屏按钮；「定位」按需申请 `ACCESS_FINE_LOCATION` 并一次性定位；起点终点气泡移至顶部避免遮挡控件。
- 调试：「调试信息」新增「数据快照」切换导出 `refreshResults.iids` 全量键值、`data_page` 统计与行程详情字段；新增 1 项单测验证能耗与评分极值。
- 备份加密：新增 `BackupArchive`（zip4j 2.11.5），导出 JSON 压缩为 `micar-backup.json` 的 zip，密码非空使用 AES-256 加密、留空仅 DEFLATE 压缩；导入自动识别 ZIP/旧版 JSON，加密包需密码、密码错误保留弹窗重试；设置页新增导出密码与导入解压密码输入框。
- 分享安装包：新增 `ApkShare` 与 `FileProvider`（`cache/share/`），复制当前安装的 base APK 为 `米车助手-v<versionName>.apk`，通过系统 `ACTION_SEND` 分享面板发送；设置页「关于」卡片与关于页各提供入口，旧版本缓存自动清理。
- 统一修正：充电次数副标题改为单行（快充/慢充以「·」分隔）；足迹统计 6 项数字统一强调色，与全局数字配色规则一致。

### 3.5.18 累计里程曲线手势与性能优化（v1.0.23）
- 事件冲突：重写 `MileageChart` 的 `pointerInput`，使用 `awaitEachGesture` 统一状态机：按下先预览，超过 touchSlop 后按主轴判定——纵向滑动不消费、恢复原选中并交给页面 `verticalScroll`；横向滑动才消费。1x 时横向滑动查看每日数值，放大后单指平移并清除选中提示。
- 缩放交互：双指改用两指欧氏间距计算缩放倍率（1~6 倍），同时按两指中心在绘图区比例锚定日期并支持双指整体平移；双指抬起一指后转为平移/忽略，不再触发点按或双击；缩放/拖动会中断双击窗口，仅纯点击参与双击重置。
- 跟手与卡顿：移除 `animateFloatAsState(tween(140))` 追值，手势直接更新 `zoom/pan` 状态即时跟手；`selected`、`zoom`、`pan` 更新不再经过动画层。
- 绘制优化：折线仅遍历可视区间及两侧邻点（原实现从可视起点遍历到末点，放大后仍绘制全量点位）；画笔（label/strong/tipDate/tipValue/tipSub）与 `Path` 使用 `remember` 复用；日期网格随可视点数自适应并去重标签，避免深度放大后文字重叠。
- 新增 `ChartViewport.pinchTo/panByPixels` 纯函数与 6 项单测覆盖锚点保持、边缘锚定、双指平移、缩回 1x 重置、最大倍率限制及平移边界。

### 3.5.19 车况 iid 请求补齐与时间兼容（v1.0.24）
- 根因：v1.0.22 已解析并展示这些状态，但 `Constants.REFRESH_IIDS` 请求集合未同步补齐，接口不会返回未请求的 iid，导致前备箱、后备箱 2.8.1、充电口、哨兵、后档加热、CLTC、定时充电等卡片显示「—」。
- 按小米汽车 App 状态页截图补齐请求集合至 33 项：新增 `2.7.1` 前备箱、`2.8.1` 后备箱（保留 `2.8.3` 兼容）、`8.1.1` 充电口、`10.1.1` 哨兵模式、`12.1.2` 后档加热、`4.4.18` CLTC、`17.1.5/17.1.6/17.1.7` 定时充电。
- 时间兼容：定时充电开始/结束支持 `22:00`、`2200`、`800` 统一显示 `HH:mm`；车况时间戳与远程启动时间兼容 10 位秒级与 13 位毫秒级时间戳；「上次远程启动」更名「远程启动时间」。
- 新增 3 项单测：截图全量 iid 解析与格式化、请求集合覆盖与去重、定时时间格式兼容。

### 3.5.20 全 App 导航与卡片布局梳理（v1.0.25）
- 底部导航沿用「总览 → 车况 → 行程 → 统计 → 充电」；页面内二级分类抽为统一 `SegmentedTabs`：行程/足迹、月度统计/行程之最，图标+文字等宽排列。
- 总览重排为「核心指标 → 行车速览 → 驾驶方式 → 车辆信息 → 图表」：行车速览精简为 6 项高频数据；车辆信息精简为 4 项（车辆、车型与车牌、日均里程、停车位），同步状态/最后同步由顶栏承担，原始记录归入设置；驾驶方式占比条只保留左右标签，不再重复百分比。
- 筛选与统计关系统一：行程、足迹、充电均把筛选放在 KPI/统计/图表之前，避免修改筛选后统计在视野外变化；足迹统计标题标注「随筛选更新」。
- 统计页拆分：月度统计（月度里程趋势 + 月度统计卡片）与行程之最（17 项极值）分段展示，减少单页超长滚动；跳转行程逻辑保持。
- 车况分类：充电口从门舱组移入「电量、续航与充电」组，门舱组聚焦车锁/前备箱/后备箱/四车窗。
- 设置分组：调试信息、原始记录浏览器移入同步设置卡片；备份与数据仅保留导出/导入/清空；账号卡片保留扫码、退出与手动配置设备。
- 未改动既有硬约束：底部 Tab 顺序、总览底部两张图表、地图右下角控制条、列表卡片 360dp 限高与 2 列等高网格均保持。

### 3.5.21 地图默认视野与控制按钮（v1.0.26）
- 根因：`update` 在首次组合时即调用 `fitOsm/fitAMap`，此时地图尚未 measure（宽高为 0），适配函数直接 return，但 `pendingFit` 已被提前清空；之后 `OnLayoutChangeListener` 触发时已无待适配点，地图停在默认中心，表现为必须点「重置」才看到路线。
- 修复：`fitOsm/fitAMap` 在未 attached 或宽高为 0 时保留 `pendingFit`，布局就绪后再执行适配并清空；osmdroid 与高德 SDK 同步处理。初始视角与「重置视图」完全一致。
- 控件简化：移除「定位」按钮、一次性定位逻辑与 `ACCESS_FINE/COARSE_LOCATION` 权限声明；右下角改为 36dp 图标按钮——`ZoomIn` 放大、`ZoomOut` 缩小、`RestartAlt` 重置视图、`Fullscreen/FullscreenExit` 全屏切换，保留 `contentDescription` 无障碍标签。

### 3.5.22 车况状态映射对齐官方 val_map（v1.0.27）
- 对照 `status_mappi` 表的 `iid / name / val_map`（截图可见第 1~12 行）逐项核对，修正 4 处：
  - 车锁 `2` 文案由「已锁定」改为「已锁车」。
  - 档位显示由 `P/R/N/D` 改为 `P档/R档/N档/D档`，未知值显示 `状态 n`。
  - 前备箱、后备箱、充电口 `val_map` 为 `1=已打开, 2=已关闭`；原逻辑把 `2` 当作「正在关闭 / 已开启」，且关闭判定误用 `0`，现统一为 `1` 打开、`2` 关闭（`0` 兼容旧数据），语义色改为仅 `1` 告警。
  - 哨兵模式 `0=关闭, 1=开启, 2=行车记录`；新增 `sentryText`，`2` 不再误显示为普通「开启」。
- 已核对且在请求集合内：`2.1.3`、`13.6.1`、`2.7.1`、`2.8.1`、`8.1.1`、`10.1.1`、`4.4.18`、`4.4.3`、`7.1.1`、`7.2.3`、`7.2.1`、`4.4.1`。
- 截图仅展示 38 行中的前 12 行，其余 iid 与 `val_map` 未在本次截图中出现，待补充截图后继续核对。

## 4. 测试与验证

已通过：
- `./gradlew :app:testDebugUnitTest`：41 项测试通过（新增 val_map 状态文案映射测试）。
- `./gradlew :app:assembleDebug`：Debug APK 构建通过。
- `./gradlew :app:assembleRelease`：Release 签名 APK 构建通过。

待真机验证清单：
1. 扫码登录 → 确认设备 → 自动同步 → 总览出现车辆/车况。
2. 首次全量同步（月度统计/充电/行程列表/详情/轨迹）与中断后续跑。
3. `passToken` 被其他端顶掉后的续期失败回退；401 时提示重新扫码。
4. 行程轨迹地图（公开瓦片）、起终点、轨迹回放动画（播放/暂停/重播）。
5. 高德官方 SDK：配置 Key + SHA1 + 隐私合规后地图加载。
6. 导出备份 → 清空数据 → 导入备份恢复；导入网页版 `/api/export` 备份。
7. 深色/浅色主题、自动同步开关、周期设置。
8. 长期运行/后台同步的耗电与网络情况。
9. 总览里程曲线滑动查看每日数据、月度柱状图横向滚动。
10. 行程列表快速切换与长列表拖动无卡顿/崩溃；行程列表/每日行程/常去地点限高滚动。
11. 足迹地图进入即显示并适配视野；切换行程后地图显示；回放动画可见、起点蓝点/终点红点正常。
12. 卡片等高、单行文本不折行（车型/车牌第二行显示车牌）。
13. v1.0.6：常去地点全量展示并限高滚动；能效跳转自动定位日期且切回行程子页；地图全屏与起终点点击提示；回放按钮状态正确；原始记录长 JSON 展开/复制不卡顿；Android 15 全面屏安全区无遮挡。
14. v1.0.7：智驾占比/座舱温度/充电次数/行程之最/足迹每日行均为分行或分列，无「·」拼接；登录态失效或退出登录后仍可进入各页面查看本地数据，顶栏与总览提示正确，设置页可重新扫码绑定恢复同步，清空数据后回到登录页。
15. v1.0.8：在真机上扫码后查看诊断日志 `[DEVICE]` 为本机型号/系统版本/小米汽车 App 版本；同步请求头与设备列表选中本机设备；足迹与行程地图起终点小圆点明显变小且可见。（v1.0.12 已改回网页版固定设备信息，该日志不再输出）
16. v1.0.9：地图起点蓝点、终点红点直径 8dp，小屏清晰可见且不遮挡轨迹。
17. v1.0.10：在行程页与足迹页用单指在地图上上下拖动、双指缩放时整页不滚动；抬手后页面可继续滚动；地图外滑动仍可滚动页面；点击起点/终点与全屏按钮正常。
18. v1.0.11：充电记录列表限高约 360dp 并可独立上下滚动，外层卡片/图表/地图圆角、内边距、标题间距与底色统一，柱状图与里程曲线高度和字号一致。
19. v1.0.12：同一台手机上米车助手扫码登录并同步后，小米汽车 App 仍保持登录不被顶下线；米车助手后台续期与再次同步不触发小米汽车 App 退出；诊断日志不再输出本机设备信息。
20. v1.0.13：点击地图轨迹线不再出现空白弹窗；点击起点/终点在内嵌与全屏地图底部显示地点气泡并自动消失；行程页无独立「选中行程详情」卡片，选中项补充信息在行程列表卡片顶部；关于页更新日志限高约 360dp 可上下滚动。
21. v1.0.14：设置页扫码弹窗标题、二维码、提示与按钮居中对称；扫码成功后同步不再 401（默认网页版最小请求；如仍 401 自动切换 Android 一致配置并注册设备）；诊断日志显示 `profile=web/android`、`tokenLen`、`cUserIdLen`；同机小米汽车 App 保持登录不被顶下线。
22. v1.0.15：关于页更新日志位于最下方且默认收起，点击后展开、可上下滚动；登录页与设置页「调试信息」弹窗可复制/分享脱敏信息；扫码界面「保存二维码」可在相册看到图片；登录页与设置页扫码弹窗均可打开或复制登录链接。
23. v1.0.16：每张行程卡片直接展示用时/均速/最高/能耗/NOA 五项指标；能耗构成一行右侧圆形箭头按钮可展开/收起驾驶评分；暗色主题下地图瓦片压暗、地图底色随主题，亮色主题保持亮色；诊断信息 `[TRIP]` 记录行程详情 NOA 相关原始字段。
24. v1.0.17：行程卡片折叠行标题「能耗构成」改为「能耗」、「驾驶评分」改为「评分」，展开/收起按钮的无障碍描述同步更新。
25. v1.0.18：底部导航顺序改为「总览、车况、行程、能效、充电」；记录 v1.0.17 为已验证可登录基线。
26. v1.0.19：扫码成功后优先列出账号常用设备供选择（可选与小米汽车 App 一致的设备身份），否则可手动填 deviceId；非扫码手动配置需同时填写 deviceId 与 EUI；留空则按之前规则（随机设备号、不发送 EUI）。
27. v1.0.20：连续两次扫码使用同一设备号（不随机换号）；点「沿用上次设备」或 deviceId 留空复用上次设备号且不改动显式配置；首次无历史设备号时才自动生成一次并记住；清除手动配置后仍复用上次设备号。
28. v1.0.21：选中本机后 `deviceId`/`mobileId` 保持一致；同步长时间卡住时显示「检查车辆…」「恢复登录态 i/n…」等进度，并在 4 分钟后明确超时报错而非无限转圈。**真机确认：可登录、不挤登录、可正常同步，作为稳定基线记录。**
29. v1.0.22：平均电耗一行显示；曲线加横竖网格与双指缩放并移至总览底部；统一数字配色与同步入口；车况门舱优先并扩展 iid；总览新增绑定天数/日均里程/辅助驾驶对比；统计页扩展能耗与评分行程之最；地图右下角新增缩放/重置/定位/全屏按钮；调试信息新增字段快照导出；备份导出改为可选密码加密的 ZIP、导入加密 ZIP 提示密码；设置与关于页可分享 `米车助手-v1.0.22.apk`。
30. v1.0.23：累计里程曲线纵向滑动仍能滚动总览页，横向滑动/双指缩放流畅跟手；放大后单指平移不跳回、点按可看每日数值、双指抬起一指不误触点击；快速操作无卡顿、日期网格标签不重叠。
31. v1.0.24：车况页前备箱、后备箱、充电口、哨兵模式、后档加热、CLTC/WLTC 续航、定时充电开关/开始/结束、远程启动/时间均显示真实值而非「—」；可在调试信息 `refreshResults.iids` 快照确认 33 项 iid 全部返回。
32. v1.0.25：全 App 布局梳理——总览按核心指标/行车速览/驾驶方式/车辆信息/图表重排并去重；行程、足迹、充电统一筛选在前；统计页拆分为月度统计/行程之最；车况充电口归入电量续航分组；设置页调试与原始记录归入同步设置。
33. v1.0.26：地图首次显示即适配全部轨迹（修复需点重置才见路线）；移除定位按钮与定位权限；缩放/重置/全屏改为图标按钮。
34. v1.0.27：车况状态映射对齐官方 val_map——车锁/档位文案、前备箱/后备箱/充电口 1 打开 2 关闭及配色、哨兵模式 2=行车记录。

## 5. 已知限制与风险

- 无真实小米账号，扫码登录与接口请求未在沙箱端到端验证；Android OkHttp 的 TLS 指纹与网页版 Workers 不同，存在被风控的可能。
- 小米接口滚动清理：365 天行程明细、约 14 个月月度统计、约 5 个月充电记录；App 首次同步只能拿到窗口内数据，更早历史需导入网页版备份。
- 高德官方 SDK 需要用户自行申请 Key 并绑定 release SHA1；未配置时回退公开瓦片。
- 高德公开瓦片为第三方公开服务，可能限流或变更。
- 单车辆展示；多车切换仅预留字段。
- 导出/导入当前为整文件内存读写，超大备份（数十 MB）可能占用较多内存；导出密码不保存，忘记密码无法恢复该备份。
- 安装包分享依赖 `FileProvider` 与系统分享面板；部分接收方 App 可能按自身策略限制 APK 文件转发。
- 未做应用锁；手机丢失等同于车辆数据暴露。
- 无仪器化 UI 测试与模拟器截图验证。

## 6. 后续开发指引

1. 修改功能前先更新 `docs/requirements.md`。
2. 版本发布（每次构建都要执行）：
   - 递增 `app/build.gradle.kts` 的 `versionCode`，更新 `versionName`；
   - 在 `core/AppInfo.kt` 的 `changelog` 顶部新增条目（版本、commit id、日期、简洁更新内容）；
   - 更新本文件；
   - 运行单测与 `assembleRelease`；
   - 删除 `/workspace` 下旧版本 APK，只保留新 APK，命名为 `米车助手-v<versionName>.apk`。
3. 提交前检查：`git status` 不包含 `keystore/`、`keystore.properties`、`local.properties`、APK、备份 JSON、任何 token/车牌/VIN/坐标。
4. 敏感信息只保存在本机；不要把网页版的 `cf.env`、`.dev.vars`、D1 ID 等复制进本项目。
5. 若接口字段变更，先核对 `docs/XIAOMI_API.md` 与网页版 `src/xiaomi.js` / `src/sync.js`，再同步修改 `XiaomiClient`、`SyncEngine`、`DataParsers` 与测试。

## 7. 变更记录

| 日期 | 版本 | commit | 内容 |
|---|---|---|---|
| 2026-12-26 | 1.0.27 | de2c257 | 车况状态文案与语义色对齐官方 val_map（车锁/档位/门舱/充电口/哨兵模式） |
| 2026-12-26 | 1.0.26 | 6055e06 | 修复地图首次空白需重置才显示路线；移除定位按钮与定位权限；缩放/重置/全屏改为图标按钮 |
| 2026-12-26 | 1.0.25 | dc69791 | 全 App 布局与分类梳理：总览信息层级与去重、筛选前置、统计页分段、车况与设置分组；新增统一 `SegmentedTabs` |
| 2026-12-26 | 1.0.24 | 2927352 | 车况请求集合补齐 33 项 iid（前备箱/后备箱/充电口/哨兵/后档加热/CLTC/定时充电）；定时时间与秒/毫秒时间戳兼容；远程启动时间标签对齐 |
| 2026-12-26 | 1.0.23 | a74b3ba | 累计里程曲线手势重写与性能优化：纵向滚动不冲突、即时跟手、双指缩放/平移与单指操作状态机、可视区间绘制与画笔复用 |
| 2026-12-26 | 1.0.22 | 122469c | 总览/车况/统计重排与卡片颜色统一；曲线网格与双指缩放；同步入口收敛；地图右下角控件；行程之最扩展；调试字段快照；备份 ZIP 可选密码加密与加密导入；系统分享当前 APK |
| 2026-12-26 | 1.0.21 | 270773b | 统一 deviceId/mobileId；同步增加 4 分钟硬超时与 401 恢复/阶段进度提示，候选上限降为 6 |
| 2026-12-26 | 1.0.20 | 7c2d48a | 设备号固定复用上次设备号，留空/「沿用上次设备」不再随机换号；仅首次无历史设备号时生成一次并持久化；清除手动配置保留上次设备号 |
| 2026-12-25 | 1.0.16 | 2ad5bd7 | 行程卡片直接展示最高车速/能耗/NOA 里程；能耗构成行右侧圆形按钮展开/收起驾驶评分；地图配色随主题切换（暗色瓦片滤镜/高德夜间模式）；NOA 字段兼容与诊断日志 |
| 2026-12-25 | 1.0.17 | 9511e5d | 行程卡片折叠行标题「能耗构成」→「能耗」、「驾驶评分」→「评分」 |
| 2026-12-25 | 1.0.18 | ef4ca7a | 底部导航顺序调整为总览、车况、行程、能效、充电；记录 v1.0.17 可登录基线 |
| 2026-12-26 | 1.0.19 | 2bb539c | 扫码后优先列出常用设备选择设备身份；否则手填 deviceId；非扫码手动配置需 deviceId+EUI，留空按之前规则 |
| 2026-12-25 | 1.0.15 | 1c0349b | 更新日志移至关于页底部并改为点击展开；登录/设置页新增调试信息复制与分享；扫码界面支持保存二维码到相册；扫码弹窗恢复打开/复制登录链接 |
| 2026-12-25 | 1.0.14 | b2d7158 | 修复扫码后 401：业务请求默认对齐网页版最小请求，401 自动切换 Android 一致配置并注册本会话设备；修正 UA 与设备信息混用；扫码弹窗居中对称布局 |
| 2026-12-25 | 1.0.13 | e5e5710 | 修复地图点击轨迹弹出空白框；起终点地点改为地图内气泡显示；选中行程补充信息合并到行程列表卡片；更新日志限高滚动 |
| 2026-12-25 | 1.0.12 | 94dfe45 | 登录每次扫码独立设备号、续期不再使用小米汽车 App 设备号；改用网页版固定设备信息与 UA，修复同机登录冲突 |
| 2026-12-25 | 1.0.11 | 776d0c9 | 充电记录列表限高可滚动；统一列表卡片、图表、地图、卡片样式与间距 |
| 2026-12-25 | 1.0.10 | b361ec5 | 未全屏地图被按住期间禁用页面滚动，避免拖动地图带动页面 |
| 2026-12-25 | 1.0.9 | 69145da | 地图起终点圆点直径调整为 8dp |
| 2026-12-25 | 1.0.8 | 77d880f | 登录与同步使用本机设备信息（型号/系统版本/构建号/小米汽车 App 版本）、本机固定设备号与设备列表优先匹配本机；地图起终点圆点缩小为约 1/3 |
| 2026-12-25 | 1.0.7 | 3a4652c | 卡片内多项数值改为分行/分列显示，去除圆点拼接；登录态失效或退出登录后保留本地数据可离线查看，设置页可重新扫码 |
| 2026-12-25 | 1.0.6 | 1168147 | 对齐网页版：常去地点全量、行程之最跳转定位；地图全屏与起终点点击显示地点；回放按钮修正、原始记录复制；KPI/卡片/分段标签/折叠布局优化；Android 15 安全区适配 |
| 2026-12-25 | 1.0.5 | 1333608 | 地图首帧定位与位图起终点/回放点、足迹地图上移、行程列表与常去地点限高滚动、卡片等高与文字不折行、字号优化 |
| 2026-12-25 | 1.0.4 | 7f87e35 | 里程曲线滑动查看、柱状图横向滚动、轨迹回放动画与稳定性修复、足迹列表限高滚动、清空数据输入确认 |
| 2026-12-24 | 1.0.3 | 938a0fe | 扫码后台保活；业务请求补齐设备头与 Cookie；401 自动恢复阶梯；脱敏诊断日志 |
| 2026-12-24 | 1.0.2 | a562fa0 | 对齐网页版 qrInit：qs 双重编码与 Accept 请求头，修复扫码提示过期；新增 URL 单测 |
| 2026-12-24 | 1.0.1 | d91b19f | 修复登录续期丢失 Cookie 与长轮询中断导致的 401/二维码失效；401 提示重新扫码 |
| 2026-12-24 | 1.0.0 | 80025e2 | 首个正式版本：登录/同步/全部只读页面/地图/备份/主题/关于与更新日志 |
