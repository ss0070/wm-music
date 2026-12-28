# WM-Music（车载音乐）— 威马 EX5 车机音乐播放器

> **专为威马 EX5 车机打造** · 适配威马 EX5 原车主机（CQ1301，Android 6.0.1 / API 23），深度整合原车蓝牙音乐、原车 FM/AM 收音机、氢桌面与 EX5 仪表盘。

WM-Music 是面向**威马 EX5** 车机（CQ1301 主机，Android 6.0.1，API 23）的音乐桥接与播放器应用，包名 `cn.ss0070`，应用名「车载音乐」，当前版本 **v5.0**。

项目将威马 EX5 原车蓝牙音乐、本地音乐、原车本地广播统一到一个现代化播放器界面中，并通过 MediaSession、前台通知、原车 IVI 播放服务、氢桌面 `MediaControlNotify` 通道以及 EX5 仪表盘（Display 1）卡片，实现车机桌面组件显示、蓝牙音源切换、播放控制和仪表盘展示。

## 界面截图

> 截图均取自威马 EX5 实车（CQ1301 主机）。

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
- **本地播放列表**：支持按歌曲名/歌手搜索过滤、当前播放行高亮、播放动画指示；过滤后仍按原始列表索引播放。

### 音源

- **蓝牙音乐**：原车 IVI 音乐服务桥接。
- **本地音乐**：MediaPlayer 本地播放与歌词/封面读取。
- **本地广播**：原生 FM/AM 收音机控制。
- **音源切换**：顶部标签可切换蓝牙音乐、本地音乐、本地广播。

### 蓝牙音乐桥接

- 绑定原车 IVI 音乐服务 `com.ivi.musicplayer.service.MainService`，通过 `IMainService.playSongSheet("bluetooth_song_sheet")` 切入原车蓝牙音乐。
- 通过 `OemPlayerClient` 访问 `content://com.ivi.musicplayer.services`，获取 `PLAYBACK` 服务，轮询播放状态并转发播放、暂停、上一曲、下一曲、Seek 等控制指令。
- 支持原车蓝牙曲目信息、封面地址、进度同步；切换超时 8 秒。
- 针对网易云音乐通过标题发送歌词的行为，仅在歌手、专辑或时长变化时判定为真实切歌，避免标题歌词变化导致进度条归零。
- 已预留 `NowPlaying.lyricsBase64` 歌词通道，当前蓝牙源尚未填充该数据，界面显示占位提示；网易云等 App 放在标题中的歌词可作为曲目标题展示。

### 本地音乐播放

- 基于系统 `MediaPlayer` 和音频焦点管理实现本地播放。
- 扫描 MediaStore、外置存储以及车机常见 USB 挂载路径，最多扫描 3000 个音频文件。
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
- **仪表盘卡片**：绑定 `com.wm.multidisplay/.server.MultiDisplayService`，在 Display 1（1920×480）创建 `Presentation` 卡片，注册自定义 CID `cn.ss0070.cluster`（优先级 189）。显示音源标签、专辑封面、歌曲/电台信息、播放进度和上一曲/播放暂停/下一曲控制；暂停或停止时隐藏卡片并交还原生卡片。
- 记住上次使用的音源（`bridge_prefs`），开机/重新启动服务后自动恢复。
- **开机自启动**：注册 `BOOT_COMPLETED` 接收器，开机后启动前台 `BridgeService` 并打开主界面；首次安装后需手动启动一次应用，系统才会向应用发送开机广播。
- **蓝牙未连接回退**：启动时若上次音源为蓝牙但手机蓝牙音频（A2DP）未连接，默认进入本地音乐且不覆盖已保存的蓝牙偏好；蓝牙播放中断开连接时清空旧曲目信息并回退到本地音乐，避免残留上次连接信息。手动选择蓝牙标签时保持蓝牙页并显示未连接提示。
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
├── res/                         # 启动图标与蓝牙快捷入口图标
└── src/
    ├── cn/ss0070/
    │   ├── MainActivity.java        # 主界面、横竖屏、搜索、播放控制、歌词面板
    │   ├── BootReceiver.java        # 开机广播：启动前台服务并打开主界面
    │   ├── BridgeService.java       # 前台服务、MediaSession、通知、绑定接口
    │   ├── SourceManager.java       # 音源管理与音频焦点
    │   ├── BluetoothSource.java     # 蓝牙音源桥接（原车服务/Binder）
    │   ├── OemPlayerClient.java     # 原车 IPlayerService 访问封装
    │   ├── LocalSource.java         # 本地扫描、播放、封面与歌词读取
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
    │       / SeekControlView.java / TrackRowView.java / EqualizerView.java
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
6. 在本地播放列表搜索框可按歌名/歌手过滤，点击歌曲即可播放。
7. 桌面上的「蓝牙音乐」图标可一键触发蓝牙音源切换，无需打开主界面。
8. 安装氢桌面（`com.mcar.auto`）后，应用会通过 `MediaControlNotify` 向其同步播放信息、封面和歌词。
9. 播放本地音乐、蓝牙音乐或广播时，车辆仪表盘（Display 1）会显示对应的播放卡片。

## 权限

| 权限 | 用途 |
| --- | --- |
| `android.permission.READ_EXTERNAL_STORAGE` | 扫描本地音频、封面与 `.lrc` 歌词文件 |
| `android.permission.INTERNET` | 加载远程专辑封面地址 |
| `android.permission.BLUETOOTH` | 查询手机蓝牙 A2DP 连接状态，决定蓝牙/本地音源回退 |
| `android.permission.RECEIVE_BOOT_COMPLETED` | 开机后自动启动车载音乐服务与界面 |

## 已知限制与注意事项

- 仅适配威马 EX5 车机（CQ1301 主机，Android 6.0.1，API 23），使用纯框架 API，无 AndroidX 依赖；其他车型或主机固件不保证兼容。
- 蓝牙连接判断使用系统 `BluetoothAdapter` 的 A2DP / A2DP_SINK（若存在）连接状态，需在 CQ1301 实车确认该接口是否与原车蓝牙栈一致；首次安装后需手动打开一次应用，`BOOT_COMPLETED` 才会生效。
- 蓝牙桥接依赖威马 EX5 原车 `com.ivi.musicplayer` 服务及其 Binder 协议，广播依赖原车 `com.yftech.RadioService` 与 `yf.sourceswitch`，氢桌面通知依赖 `com.mcar.auto` 的 `MediaControlNotify` 广播，仪表盘依赖 `com.wm.multidisplay` 的 `MultiDisplayService`，均属于车型/固件相关接口。
- 蓝牙歌词展示链路已预留，但当前蓝牙源不提供独立歌词数据；本地同名 `.lrc` 歌词可直接显示，网易云等放在标题中的歌词按曲目标题展示。
- 内置电台目录沿用原车 `radiodata.db` 数据，部分电台改频或更名后可能存在名称滞后；匹配依赖扫描到的频率集合推断所在城市。
- 仪表盘卡片触摸控制依赖 Display 1 的输入通道；当前测试车机未暴露独立触摸设备，界面控制通过车机主屏/H2 验证。
- 当前清单中 `android:debuggable="true"` 便于车机调试；如需正式分发应关闭。
