# FGYM

![Platform](https://img.shields.io/badge/Android-12L%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![License](https://img.shields.io/badge/License-Apache%202.0-blue)

FGYM 是一款 Android 健身训练记录应用，界面基于 [MIUIX](https://github.com/compose-miuix-ui/miuix) 构建，接近 HyperOS 的视觉风格。

应用采用本地优先设计：训练数据存放在手机本地的 SQLite 数据库中，不需要注册账号，也不依赖任何第三方服务。需要跨设备备份时，可以接入自建或第三方的 WebDAV 网盘。

## 目录

- [功能](#功能)
- [安装](#安装)
- [从源码构建](#从源码构建)
- [WebDAV 备份](#webdav-备份)
- [隐私与联网](#隐私与联网)
- [技术栈](#技术栈)
- [项目结构](#项目结构)
- [动作数据来源](#动作数据来源)
- [设计参考](#设计参考)
- [路线图](#路线图)
- [License](#license)

## 功能

### 训练记录

- 从空白训练或模板开始，逐组记录重量、次数与 RPE，自动统计训练时长
- 组间休息倒计时（默认 90 秒，可调），支持加时、跳过、后台通知与悬浮窗提醒
- 热身组单独标记：不计入容量、不参与 PR、不作为下次训练的参考重量
- 支持超级组、动作替换、拖动排序、复制上一组
- 长按重量打开刻度盘，绕圈拖动即可大跨度调整重量
- 杠铃片计算器：按当前重量反推每侧配片，杆重与配片可配置

### 有氧记录

- 支持跑步机、跑步、快走、骑行、椭圆机、划船机、跳绳、爬楼机、游泳等类型
- 秒表按真实流逝时间计算，切后台、锁屏或进程被回收后仍能对上
- 可记录坡度、速度、阻力等器械参数与距离，支持补录历史记录

### 训练计划

- 自定义「几天一轮」的训练循环：训练日与休息日各占一格，不绑定星期
- 同一时间只启用一个计划；训练日完成后推进，休息日按自然日流过
- 修改计划不会重置当前进度，也不会改动已完成记录

### 数据与统计

- 日历视图与月度汇总：训练次数、总时长、总容量
- 近 8 周训练容量、近 30 天部位分布、近 7 天肌群负荷与恢复状态
- 体重与体脂趋势
- 个人纪录（PR）按估算 1RM 排序
- 动作详情页提供 e1RM 趋势，并根据个人历史校准 rep-max 曲线
- 已完成记录可编辑：调整重量次数、增删组、增删动作、修改名称与备注；训练日期与计划进度不变
- 训练分享卡片、CSV 导出

### 备份与更新

- WebDAV 整库备份与恢复，训练完成后可自动备份
- 备份包含训练数据与设置（WebDAV 口令除外）
- 本地导出与导入整库文件，恢复前自动保留回滚副本
- 应用内检查 GitHub Release，下载后校验 SHA-256、包名与签名证书

### 界面

- MIUIX 组件与 HyperOS 风格：大标题顶栏、卡片分组、squircle 圆角
- 悬浮胶囊底栏，支持在底栏上拖动切换页签，可选毛玻璃效果
- 深色模式（跟随系统 / 浅色 / 深色），重量单位支持 kg 与 lb
- 首页模块与快捷操作可自定义显示与排序

## 安装

从 [Releases](../../releases/latest) 下载最新的 `FGYM-*.apk`，允许安装未知来源应用后安装即可。

- 系统要求：Android 12L（API 32）及以上
- 首次启动会初始化内置动作库，无需联网

## 从源码构建

环境要求：JDK 17+、Android SDK Platform 37。

```bash
# 在项目根目录执行
./gradlew assembleDebug
```

产物位于 `app/build/outputs/apk/debug/`。

构建正式包：

```bash
./gradlew assembleRelease
```

正式签名从 `local.properties` 读取；未配置时回退为 debug 签名，便于本地验证：

```properties
RELEASE_STORE_FILE=/path/to/release.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=...
RELEASE_KEY_PASSWORD=...
```

首次构建需要在 `local.properties` 中设置 `sdk.dir` 指向 Android SDK。

> Gradle Wrapper 使用官方发行版地址；国内网络较慢时可换用腾讯云等镜像。

## WebDAV 备份

在「设置 → 数据与备份 → WebDAV」中填写服务器信息：

| 服务 | 服务器地址示例 | 说明 |
| --- | --- | --- |
| 坚果云 | `https://dav.jianguoyun.com/dav/` | 需在「安全选项」中生成应用密码 |
| Nextcloud | `https://your-domain/remote.php/dav/files/<用户名>/` | 使用账号密码或应用密码 |
| InfiniCLOUD | `https://your-id.teracloud.jp/dav/` | — |

备份文件保存在该目录下的 `FGYM/` 子目录，命名为 `fgym-backup-yyyyMMdd-HHmmss.db`。清理策略为每天保留最后一份，最多保留 90 天。

恢复会覆盖本地数据库并重启应用；恢复前会自动保存一份回滚副本，可在本地备份页回滚。WebDAV 口令使用 AndroidKeyStore（AES/GCM）加密后保存在本机，不写入备份文件。

## 隐私与联网

- 不收集账号、设备标识或使用数据，不包含统计与广告 SDK
- 联网仅用于两件事：WebDAV 备份与恢复、检查 GitHub Release
- 更新包在安装前校验 SHA-256、包名与签名证书，任一不符即拒绝安装
- 卸载应用会删除本地数据；换机或重装前请先导出备份

## 技术栈

| 模块 | 方案 |
| --- | --- |
| 语言 | Kotlin |
| UI | Jetpack Compose 1.12 + MIUIX 0.9.4 |
| 架构 | MVVM + 单向数据流，手写依赖容器（无 Hilt） |
| 数据库 | Room 2.8 |
| 导航 | Navigation Compose |
| 异步 | Kotlin Coroutines / Flow |
| 网络 | OkHttp 4.12（自实现轻量 WebDAV 客户端） |
| 偏好存储 | DataStore Preferences + AndroidKeyStore 加密口令 |
| 构建 | AGP 9.1 / Gradle 9.5 / Kotlin 2.4.20 |
| 运行要求 | Android 12L+（minSdk 32），compileSdk 37 |

## 项目结构

```
app/src/main/java/com/fgym/
├── data/
│   ├── db/              # Room 实体、DAO 与数据库
│   ├── prefs/           # DataStore 设置与口令加密
│   ├── seed/            # 内置动作库种子数据
│   └── WorkoutRepository.kt
├── sync/                # WebDAV 客户端与备份管理
├── update/              # GitHub Release 检查与 APK 校验
├── ui/                  # 首页、训练、动作库、历史、统计、设置等页面
└── FGymApplication.kt
tools/
└── exercise-import/     # 动作库导入脚本与数据来源说明
```

## 动作数据来源

内置动作库共 775 条：

| 来源 | 条数 | 许可 |
| --- | --- | --- |
| 项目内整理（常用动作，按训练习惯命名与划分肌群） | 118 | Apache-2.0 |
| [hasaneyldrm/exercises-dataset](https://github.com/hasaneyldrm/exercises-dataset) 与[简体中文语言包](https://github.com/marcomarcogd/exercises-dataset-zh-cn) | 657 | MIT |

数据集共 1324 条，其中 704 条带有审校过的简体中文译名；去除与项目内动作重复的部分后收录 657 条。

只使用文字字段（部位、器械、目标肌、协同肌、译名），不使用数据集中的任何图片或 GIF，其媒体版权归 Gym visual 所有。生成过程可复现，见 [`tools/exercise-import/`](tools/exercise-import/)。

## 设计参考

部分训练指标与交互参考了以下开源项目，实现均为独立编写，未复制代码：

- [DuarteSantos8/openGym](https://github.com/DuarteSantos8/openGym)：1RM 估算与拖动排序的设计思路
- [flandyw/Workout](https://github.com/flandyw/Workout)、[mihretu-dev/HomeWorkoutApp](https://github.com/mihretu-dev/HomeWorkoutApp)：数据模型与交互参考

## 路线图

- [ ] 训练周期化：4–6 周中周期与减载周
- [ ] CSV 训练组导入
- [ ] 桌面小组件：今日训练概览
- [ ] 动作演示：按需下载，控制安装包体积

## 致谢

- [MIUIX](https://github.com/compose-miuix-ui/miuix)：HyperOS 风格 Compose UI 组件库
- [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)：底栏毛玻璃的离屏采样（`backdrop`，Apache-2.0）
- [miuix-material](https://github.com/compose-miuix-ui/miuix)：柔光玻璃材质与边缘光着色器（Apache-2.0）

## License

[Apache-2.0](LICENSE)
