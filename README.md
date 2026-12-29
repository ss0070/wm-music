# WM-Music（车载音乐）— 威马 EX5 车机音乐播放器

> **专为威马 EX5 车机打造** · 适配威马 EX5 原车主机（CQ1301，Android 6.0.1 / API 23），深度整合原车蓝牙音乐、原车 FM/AM 收音机、氢桌面与 EX5 仪表盘。

WM-Music 是面向**威马 EX5** 车机（CQ1301 主机，Android 6.0.1，API 23）的音乐桥接与播放器应用，包名 `cn.ss0070`，应用名「车载音乐」，当前版本 **v1.1**。

项目将威马 EX5 原车蓝牙音乐、本地音乐、原车本地广播统一到一个现代化播放器界面中，并通过 MediaSession、前台通知、原车 IVI 播放服务、氢桌面 `MediaControlNotify` 通道以及 EX5 仪表盘（Display 1）卡片，实现车机桌面组件显示、蓝牙音源切换、播放控制和仪表盘展示。

## 应用图标与界面截图

> 界面截图取自威马 EX5 实车（CQ1301 主机）；主图标与蓝牙快捷入口图标采用统一的 Midnight Glass 深色玻璃与蓝青辉光设计。

<p align="center">
  <img src="res/mipmap-xxxhdpi/ic_launcher.png" width="128" alt="WM-Music 主图标">
  <img src="res/mipmap-xxxhdpi/ic_bluetooth_switch.png" width="128" alt="蓝牙音乐快捷入口图标">
</p>
<p align="center"><em>左：WM-Music 主图标；右：蓝牙音乐快捷入口图标（统一 Midnight Glass 深色玻璃与蓝青辉光风格）</em></p>

<p align="center">
  <img src="docs/screenshots/library-sidebar.png" width="300" alt="本地媒体库左侧分类栏">
  <img src="docs/screenshots/library-collapsed.png" width="300" alt="分类栏收起为窄侧栏">
</p>
<p align="center"><em>左：本地媒体库左侧可收起分类栏（目录 / 歌手 / 专辑模式，右侧仅显示当前分组歌曲）；右：分类栏收起为窄侧栏，歌曲按曲目序号排列</em></p>

<p align="center">
  <img src="docs/screenshots/radio-portrait.png" width="300" alt="车载音乐本地广播界面">
  <img src="docs/screenshots/h2-widget.png" width="300" alt="氢桌面播放组件">
</p>
<p align="center"><em>左：本地广播播放界面；右：氢桌面播放组件</em></p>

<p align="center">
  <img src="docs/screenshots/cluster-card.png" width="760" alt="威马 EX5 仪表盘播放卡片">
</p>
<p align="center"><em>威马 EX5 仪表盘（Display 1）播放卡片</em></p>

## 功能特性

### 播放器界面（Midnight Glass）

- 深色玻璃拟态风格界面，无 ActionBar，纯系统框架自定义 View 实现。
- **横竖屏响应式布局**：
  - 横屏为「正在播放 / 歌词 / 播放列表」三栏；蓝牙音乐自动隐藏播放列表并将剩余两栏拉伸，本地音乐保持三栏。
  - 竖屏为上下堆叠布局，播放列表可展开/收起；蓝牙音乐隐藏播放列表让主播放区居中。
- **横竖屏模式切换**：支持 `自动旋转`、`横屏`、`竖屏` 三种模式并持久化保存；自动模式通过 `OrientationEventListener` 监听方向变化，带 15° 回差和 650ms 防抖。
- **封面显示**：本地歌曲支持内嵌封面、同目录封面图片；原车蓝牙封面支持 `file://`、`content://` 及 `http(s)://` 地址。封面异步加载，带内存 LRU 缓存与磁盘缓存，无封面时显示黑胶风格占位图。
- **歌词同步**：
  - 支持 LRC 时间标签（含多时间标签）、纯文本歌词兜底，当前行高亮居中滚动、相邻行渐隐；无歌词时显示占位提示。
  - 竖屏封面与歌词共用展示区：点击专辑封面显示歌词，点击歌词返回封面；歌词面板位于歌曲标题上方，不遮挡标题、进度条和播放控制，并使用更大字号充分利用空间。
  - 横屏保留独立歌词卡片。
- **本地播放列表**：采用左侧可收起分类栏 + 右侧歌曲列表布局。左侧在「目录 / 歌手 / 专辑」之间切换分组（包含「全部歌曲」），右侧仅显示当前选中分组的歌曲与「播放全部」按钮；点击分类栏右侧把手可收起为窄侧栏，仅保留模式切换按钮，点击窄侧栏顶部 `›` 可重新展开。点击歌曲时以当前分组作为播放队列（上一曲/下一曲、播放完成自动切歌均在该分组内循环），并支持按歌曲名/歌手/专辑/目录搜索过滤（搜索时自动展示全部匹配歌曲）、当前播放行高亮和播放动画指示；分类模式、选中分组与分类栏收起状态均持久化保存，重启后自动恢复。
- **按歌曲序号排序**：歌曲优先按文件名数字前缀（如 `012 - Everflow.flac`）排序，无前缀时回退读取 FLAC `TRACKNUMBER`、ID3 `TRCK` 标签或 MediaStore `TRACK` 列；无序号歌曲排在有序号歌曲之后并按标题排序。目录、歌手、专辑分组内以及「全部歌曲」「播放全部」队列均按此顺序排列。

### 音源

- **蓝牙音乐**：原车 IVI 音乐服务桥接。
- **本地音乐**：MediaPlayer 本地播放与歌词/封面读取。
- **本地广播**：原生 FM/AM 收音机控制。
- **音源切换**：顶部标签可切换蓝牙音乐、本地音乐、本地广播。

### 蓝牙音乐桥接

- 绑定原车 IVI 音乐服务 `com.ivi.musicplayer.service.MainService`，通过 `IMainService.playSongSheet("bluetooth_song_sheet")` 切入原车蓝牙音乐。
- 通过 `OemPlayerClient` 访问 `content://com.ivi.musicplayer.services`，获取 `PLAYBACK` 服务，轮询播放状态并转发播放、暂停、上一曲、下一曲、Seek 等控制指令。
- 支持原车蓝牙曲目信息、封面地址、进度同步；切换超时 8 秒。手机蓝牙稍后连接时会自动重新触发原车蓝牙音源切换并刷新曲目信息。
- 蓝牙连接状态优先通过与原车音乐/桌面一致的 `com.yftech.btservice.Bluetooth`（`IBtManager.getState(49)`）判断 A2DP 连接，兼容 CQ1301 原车蓝牙栈；服务不可用时回退系统 `BluetoothAdapter` 状态。
- 针对网易云音乐通过标题发送歌词的行为，仅在歌手、专辑或时长变化时判定为真实切歌，避免标题歌词变化导致进度条归零。
- 已预留 `NowPlaying.lyricsBase64` 歌词通道，当前蓝牙源尚未填充该数据，界面显示占位提示；网易云等 App 放在标题中的歌词可作为曲目标题展示。

### 本地音乐播放

- 基于系统 `MediaPlayer` 和音频焦点管理实现本地播放。
- 扫描 MediaStore、外置存储以及车机常见 USB 挂载路径，最多扫描 3000 个音频文件。
- **媒体库记忆**：首次扫描完成后将曲目元数据（含曲目序号）、文件大小与修改时间持久化到应用私有目录 `local_library_cache.tsv`；后续启动直接加载缓存，无需重新递归扫描。缓存格式向后兼容旧版缓存，加载时会重新按文件名补全曲目序号。手动刷新时对文件大小和修改时间未变化的歌曲复用缓存元数据，显著加快增量扫描。
- **曲目序号提取**：优先级为文件名数字前缀 → 内嵌 FLAC `VORBIS_COMMENT` / ID3 `TRCK` 标签 → MediaStore 轨道号；由于部分 FLAC 文件的曲目号标签重复或不准确，文件名前缀作为首选。
- 支持格式：`mp3`、`flac`、`wav`、`m4a`、`aac`、`ogg`、`oga`、`opus`。
- 读取音频元数据与内嵌封面（含 FLAC、ID3 封面解析），自动匹配同目录同名 `.lrc` 歌词文件。
- 播放进度 500ms 刷新，支持通知栏、MediaSession、界面三端控制。

### 本地广播

- 通过 Binder 直连原车 `com.yftech.RadioService`（`ILocalRadio`），支持开关收音机、静音/解除静音、调频、微调、自动搜台、FM/AM 波段切换以及电台列表点击调台。
- 显示频率、台名、信号强度、立体声、弱信号及蓝牙通话/语音占用等状态提示。
- 内置电台目录（`assets/radio_stations.tsv`，来自原车 `radiodata.db`），通过当前扫描列表匹配所在城市及周边电台，自动为频率补全台名，并同步到界面、通知、氢桌面组件和仪表盘卡片。
- 通过原车 `yf.sourceswitch`（`com.yftech.mainmanager.ISourceManager`）请求并保持 `RADIO` 音源，确保收音机声音走 FM 音频通道；停止或切换音源时释放。
- 支持竖屏/横屏广播界面，电台列表持久展示，广播信息同步到 MediaSession、通知栏、氢桌面组件和仪表盘卡片。

### 氢桌面、通知栏与仪表盘集成

- `BridgeService` 为常驻前台服务，维护 MediaSession、MediaStyle 通知及通知栏控制按钮（上一曲 / 播放暂停 / 下一曲）。
- 检测到氢桌面 `com.mcar.auto` 时，通过广播 `MediaControlNotify` 上报当前曲源、曲目、播放状态和进度；存在封面与歌词时发送 `musiclrc`。
- **仪表盘卡片**：绑定 `com.wm.multidisplay/.server.MultiDisplayService`，在 Display 1（1920×480）创建 `Presentation` 卡片，注册自定义 CID `cn.ss0070.cluster`（优先级 189）。显示音源标签、专辑封面、歌曲/电台信息、播放进度和上一曲/播放暂停/下一曲控制；服务运行期间保持显示，未播放或等待选曲时也会展示播放界面。
- **方向盘控制**：直接订阅原车 `Service.Input`（`IInputManager`）媒体按键回调（上一曲 / 播放暂停 / 下一曲等），在本地音乐音源下控制播放；蓝牙音乐与本地广播仍交由原车服务处理，避免重复切歌。
- 记住上次使用的音源（`bridge_prefs`），开机/重新启动服务后自动恢复。
- **开机自启动**：注册 `BOOT_COMPLETED` 接收器，开机后在后台启动前台 `BridgeService` 并恢复音源/仪表盘卡片，不自动弹出主界面；首次安装后需手动启动一次应用，系统才会向应用发送开机广播。
- **蓝牙未连接回退**：启动时若上次音源为蓝牙但手机蓝牙音频（A2DP）未连接，默认进入本地音乐且不覆盖已保存的蓝牙偏好；蓝牙播放中断开连接时清空旧曲目信息并回退到本地音乐，避免残留上次连接信息。回退后若手机蓝牙稍后连接（A2DP 恢复），自动切回蓝牙音乐并刷新曲目信息；期间若手动选择本地/广播或播放本地歌曲，则保留用户选择、不自动切回。手动选择蓝牙标签时保持蓝牙页并显示未连接提示，手机稍后连接后自动重新触发原车蓝牙音源切换并刷新曲目信息。
- 提供独立的「蓝牙音乐」无界面启动入口（`BluetoothSwitchActivity`），点击后直接触发蓝牙音源切换并提示结果。

## 架构概览

```text
MainActivity（新 UI）
   │ LocalBinder / UiListener
   ▼
BridgeService（前台服务 + MediaSession + 通知）
   ├── SourceManager（音源切换 + 音频焦点）
   │   ├── BluetoothSource ── OemPlayerClient / IMainService（原车 IVI 播放器）
   │   ├── LocalSource（MediaPlayer + 扫描 + 封面/LRC）
   │   └── RadioSource ── RadioClient / ILocalRadio（原车广播服务）+ yf.sourceswitch
   ├── H2MediaNotifier ── MediaControlNotify ── 氢桌面 com.mcar.auto
   ├── SteeringWheelKeys ── Service.Input / IInputManager ── 方向盘按键
   └── ClusterController ── MultiDisplayService / Presentation ── Display 1 仪表盘
       └── ClusterCardView（自绘播放卡片）
```

**音源模型**：所有音源实现 `MediaSource` 接口，通过统一的 `NowPlaying` 状态对象向 `SourceManager` / `BridgeService` 上报曲目、封面、歌词、进度和播放状态，UI、桌面组件与仪表盘卡片不直接依赖具体音源实现。

## 目录结构

```text
.
├── AndroidManifest.xml          # 应用清单（包名 cn.ss0070，min/target SDK 23）
├── build.sh                     # aapt2 + javac + D8 + jarsigner 构建脚本
├── BtAutoSwitch.apk             # 当前已签名构建产物
├── poc.keystore                 # 测试签名证书（保持升级签名一致）
├── assets/                      # 内置资源（radio_stations.tsv 电台目录）
├── docs/screenshots/            # 威马 EX5 实车界面截图
├── res/                         # 应用图标（Midnight Glass 主图标与蓝青蓝牙快捷入口图标）
└── src/
    ├── cn/ss0070/
    │   ├── MainActivity.java        # 主界面、横竖屏、搜索、左侧分类栏媒体库、播放控制、歌词面板
    │   ├── BootReceiver.java        # 开机广播：后台启动前台服务（不弹出界面）
    │   ├── BridgeService.java       # 前台服务、MediaSession、通知、绑定接口
    │   ├── SourceManager.java       # 音源管理与音频焦点
    │   ├── SteeringWheelKeys.java   # 原车 Service.Input 方向盘按键监听
    │   ├── BluetoothSource.java     # 蓝牙音源桥接（原车服务/Binder）
    │   ├── OemPlayerClient.java     # 原车 IPlayerService 访问封装
    │   ├── LocalSource.java         # 本地扫描、媒体库缓存、曲目序号解析、播放队列、封面与歌词读取
    │   ├── RadioSource.java         # 本地广播音源
    │   ├── RadioClient.java         # 原车 ILocalRadio Binder 客户端
    │   ├── RadioDirectory.java      # 内置电台目录加载与频率台名匹配
    │   ├── RadioState.java          # 广播状态模型
    │   ├── RadioPanel.java          # 广播界面（竖屏/横屏）
    │   ├── H2MediaNotifier.java     # 氢桌面 MediaControlNotify 广播
    │   ├── ClusterController.java   # 仪表盘多屏服务注册与 Presentation 管理
    │   ├── ClusterCardView.java     # 仪表盘卡片自绘视图与触摸控制
    │   ├── BluetoothSwitchActivity.java # 蓝牙快捷入口
    │   ├── MediaSource.java / NowPlaying.java / SourceType.java
    │   └── Ui.java / LyricsView.java / CoverArtView.java / ArtworkLoader.java
    │       / SeekControlView.java / TrackRowView.java / LibraryGroupRowView.java / EqualizerView.java
    │       / SourceTabView.java / BackdropView.java / IconView.java
    ├── com/ivi/musicplayer/         # 原车播放服务 Binder 数据类
    └── com/wm/msdcomsdk/            # 仪表盘多屏服务 AIDL 协议类（ICSAidlInterface 等）
```

## 构建

项目不依赖 Gradle，使用 Android SDK 命令行工具直接构建。

### 环境要求

- JDK（支持 `javac --release 8`，提供 `keytool`、`jarsigner`、`java`）
- `aapt2`
- Android Platform 23 的 `android.jar`（Android 6.0）
- Android R8/D8 的 `r8.jar`
- `zip`

默认工具目录：

```text
$HOME/.cache/qoder-android-tools/
├── aapt2
├── r8.jar
└── platform23/android-6.0/android.jar
```

### 构建命令

```bash
./build.sh
```

构建完成后生成已签名 APK：

```text
BtAutoSwitch.apk
```

中间产物位于 `build/`，已在 `.gitignore` 中忽略。

### 可配置环境变量

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `TOOLS` | `$HOME/.cache/qoder-android-tools` | 工具根目录 |
| `AAPT2` | `$TOOLS/aapt2` | aapt2 路径 |
| `ANDROID_JAR` | `$TOOLS/platform23/android-6.0/android.jar` | API 23 android.jar |
| `R8_JAR` | `$TOOLS/r8.jar` | r8.jar 路径 |
| `KEYSTORE` | `$PWD/poc.keystore` | 签名证书路径 |
| `KS_ALIAS` | `poc` | 证书别名 |
| `KS_PASS` | `android` | 证书密码 |

> `poc.keystore` 为自签名测试证书，仅用于车机调试与版本升级时保持签名一致，不应用于正式发布。

## 安装与使用

```bash
adb install -r BtAutoSwitch.apk
```

也可以将 APK 拷贝到 U 盘后通过车机文件管理器安装。

1. 启动「车载音乐」进入播放器界面。
2. 首次使用本地音乐时按提示授予存储权限，应用会自动扫描本地歌曲。
3. 顶部标签可切换蓝牙音乐 / 本地音乐 / 本地广播。
4. 点击右上角旋转按钮循环切换 `自动旋转 → 横屏 → 竖屏`。
5. 竖屏点击专辑封面可切换显示歌词，点击歌词返回封面。
6. 本地音乐列表左侧为可收起分类栏：在「目录 / 歌手 / 专辑」之间切换分组模式，点选分组后右侧只显示该分组歌曲，点「播放全部」按当前顺序播放整个分组；点击分类栏右侧把手可收起为窄侧栏，点击窄侧栏顶部 `›` 可重新展开。搜索框支持按歌名、歌手、专辑或目录过滤，搜索时自动展示全部歌曲中的匹配项；分组内歌曲按曲目序号排列，点击歌曲即可播放并更新当前分组播放队列。
7. 桌面上的「蓝牙音乐」图标可一键触发蓝牙音源切换，无需打开主界面。
8. 安装氢桌面（`com.mcar.auto`）后，应用会通过 `MediaControlNotify` 向其同步播放信息、封面和歌词。
9. 播放本地音乐、蓝牙音乐或广播时，车辆仪表盘（Display 1）会显示对应的播放卡片；本地音乐播放时方向盘媒体按键可控制上一曲、播放暂停和下一曲。

## 权限

| 权限 | 用途 |
| --- | --- |
| `android.permission.READ_EXTERNAL_STORAGE` | 扫描本地音频、封面与 `.lrc` 歌词文件 |
| `android.permission.INTERNET` | 加载远程专辑封面地址 |
| `android.permission.BLUETOOTH` | 查询手机蓝牙 A2DP 连接状态，决定蓝牙/本地音源回退 |
| `android.permission.RECEIVE_BOOT_COMPLETED` | 开机后后台自动启动车载音乐服务与仪表盘卡片 |

## 已知限制与注意事项

- 仅适配威马 EX5 车机（CQ1301 主机，Android 6.0.1，API 23），使用纯框架 API，无 AndroidX 依赖；其他车型或主机固件不保证兼容。
- 蓝牙连接判断优先通过与原车音乐/桌面一致的原车 `com.yftech.btservice.Bluetooth`（`IBtManager.getState(49)`）查询 A2DP 连接状态，原车服务不可用时回退到系统 `BluetoothAdapter` 的 A2DP / A2DP_SINK（若存在）连接状态；首次安装后需手动打开一次应用，`BOOT_COMPLETED` 才会生效。
- 蓝牙桥接依赖威马 EX5 原车 `com.ivi.musicplayer` 服务及其 Binder 协议，广播依赖原车 `com.yftech.RadioService` 与 `yf.sourceswitch`，氢桌面通知依赖 `com.mcar.auto` 的 `MediaControlNotify` 广播，仪表盘依赖 `com.wm.multidisplay` 的 `MultiDisplayService`，均属于车型/固件相关接口。
- 蓝牙歌词展示链路已预留，但当前蓝牙源不提供独立歌词数据；本地同名 `.lrc` 歌词可直接显示，网易云等放在标题中的歌词按曲目标题展示。
- 内置电台目录沿用原车 `radiodata.db` 数据，部分电台改频或更名后可能存在名称滞后；匹配依赖扫描到的频率集合推断所在城市。
- 仪表盘卡片触摸控制依赖 Display 1 的输入通道；当前测试车机未暴露独立触摸设备，界面控制通过车机主屏/H2 验证。
- 当前清单中 `android:debuggable="true"` 便于车机调试；如需正式分发应关闭。
