# 校园课表助手 · CampusTimetable

**把教务系统和奥卢 Excel 里的课，放到同一张周课表。** 上课前打开手机，就能看到这节课在哪、接下来还有什么安排。

[下载 Android 正式版](https://www.pgyer.com/xykbzs-android) · [奥卢课表导入指南](#导入奥卢课表) · [反馈问题](https://github.com/zerphy799/CampusTimetable/issues)

适用于南京工程学院学生的非官方工具。Android 7.0 及以上，免费使用，无广告、无使用统计。课程、考试和成绩请以学校系统与正式通知为准。

## 界面预览

| 周课表 | 导入课表 | 成绩查询 | 考试安排 | 空教室 |
|:---:|:---:|:---:|:---:|:---:|
| ![周课表](docs/screenshots/01-week.png) | ![导入](docs/screenshots/02-import.png) | ![成绩](docs/screenshots/03-grades.png) | ![考试](docs/screenshots/04-exams.png) | ![空教室](docs/screenshots/05-rooms.png) |

截图使用模拟数据，取自 2.15.2。2.16.0 在设置页增加了 GitHub 入口，分享链接时会附上应用介绍。

## 第一次使用

1. **选学期。** 在课表页打开「学期管理」，选择学年、学期和开学日期。总周数由课表自动确定。
2. **导入校内课程。** 点右上角 ⋮ →「更新教务课表」，在学校页面登录。检查预览中的新增、变动和缺失课程，再确认更新。
3. **补充个人安排。** 可以手动添加课程。教务课程、奥卢课程和手动课程分别保存，更新教务课表会保留另外两类。教务和奥卢课表各可撤销最近一次更新。

### 导入奥卢课表

1. 将学院发布的周课表原文件（`.xlsx`）保存到手机。先检查当前账号和学期，尤其是开学日期。
2. 打开课表右上角 ⋮ →「导入课表」→「选择奥卢课表文件（.xlsx）」。
3. 找到对应的年级页，例如大二选 **2nd year**。点「预览」，核对课程、周次和教室，再点「确认更新」。
4. 返回周课表左右滑动查看。需要看自习时，在「设置」中打开「显示自习/独立学习课」，并确保「显示导入的课程」已开启。

解析器会跳过假期和标记为 NJIT 的中方课程。学院换表后，重新导入新文件即可。若年级页或表头布局有变化，请先核对预览，避免误替换。

## 教务服务

| 功能 | 使用提示 |
| --- | --- |
| 成绩查询 | 更新时一并获取学校提供的平时、期中、上机、期末等分项和占比，保存后可离线查看。 |
| 绩点分析 | 按学期或累计查看加权绩点、分数段和各区间课程。结果供参考。 |
| 考试安排 | 有考试的周才会在课表提示。可在设置中开启考前提醒，默认关闭。系统省电策略可能延迟通知。 |
| 空教室 | 按时间和地点查询。结果有时效性，请留意现场安排。 |

## 隐私与反馈

- 账号数据分开保存在本机，无自建教务数据服务器或云同步。切换账号没有独立口令，本地数据库未做整库加密。卸载或清除存储可能丢失记录。
- 登录和在线查询需要访问学校服务，部分页面仍使用 HTTP。请使用可信网络，遇到异常页面请停止登录。详见[应用内协议源码](app/src/main/java/com/njit/timetable/ui/profile/Policies.kt)。
- 报告问题时请附应用版本、Android 版本、复现步骤与预期结果。**不要公开密码、学号、验证码、Cookie、登录链接、真实课表或未经遮挡的截图。** 解析问题可用虚构课程复现。

## 本地构建与测试

使用 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。配置 `ANDROID_HOME`，或让 Android Studio 创建本机的 `local.properties`。项目自带 Gradle 8.7 Wrapper。

```sh
git clone https://github.com/zerphy799/CampusTimetable.git
cd CampusTimetable
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintRelease
./gradlew :app:assembleRelease
python scripts/test-cache-sql.py
node scripts/test-login-js.cjs
node scripts/test-sso-clicks.cjs
```

Windows 下将 `./gradlew` 换为 `.\gradlew.bat`。缓存脚本使用生成的 Room 代码，需要先编译 Release。额外脚本分别使用 Python 3 和 Node.js。

- 调试包位于 `app/build/outputs/apk/debug/app-debug.apk`，包名以 `.sandbox` 结尾。用解锁的测试设备或模拟器执行 `./gradlew :app:connectedDebugAndroidTest`，请勿在测试版使用真实账号。
- Release 默认生成未签名 APK。仓库不含生产签名材料。自行签名的构建不能直接覆盖下载页提供的版本。
- Kotlin 与 Jetpack Compose 构建界面，Room 存储本地数据。核心代码位于 [app](app/src/main/java/com/njit/timetable)，其中 `data/remote` 对接教务系统，`data/parser` 解析工作簿，`domain` 处理课表与绩点逻辑，`ui` 和 `localui` 分别负责界面和本地提醒。解析测试使用[合成工作簿](app/src/test/resources/oulu)。

## 项目说明

本项目由个人独立维护，开发过程中使用了 AI 辅助。项目代码采用 [Apache License 2.0](LICENSE)，第三方组件见 [NOTICE](NOTICE)。学校名称仅用于说明适用范围。

如果这张课表让你少翻了一次 Excel，欢迎在右上角点一颗 **Star** ⭐
