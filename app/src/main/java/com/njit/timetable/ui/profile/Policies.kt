package com.njit.timetable.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.njit.timetable.TimetableApplication
import kotlinx.coroutines.launch

internal const val POLICY_REVISION = "2026-12-17.1"
internal fun needsConsent(saved: String) = saved != POLICY_REVISION

internal enum class Policy(val title: String, val content: String) {
    PRIVACY("隐私政策", """
一、适用范围
校园课表助手由独立开发者维护，供个人查询和管理学习安排。应用没有自建教务数据服务器，不提供用户数据云同步，未接入广告、使用统计或第三方崩溃上报服务。

二、登录和网络
登录时，应用根据学校域名的解析结果选择入口。学号、密码和验证码由你在学校网页输入，交由学校认证系统处理。应用不主动保存明文密码。内置浏览器会使用 Cookie 和网页本地存储，应用使用登录会话向学校查询教务信息。重新登录、切换账号、删除当前账号或撤回同意时会使应用会话失效，并尝试清除网页会话。学校网页及其第三方登录服务另有各自的隐私规则。
部分学校页面或接口仍使用 HTTP，传输内容可能被读取或篡改。请在可信网络下操作，遇到异常页面请停止登录。

三、本机数据
按你使用的功能，应用在本机处理姓名、学号、学期、课表、教师和教室、成绩、学分绩点、考试及空教室查询结果。为支持离线查看和修正漏课，相关记录、解析异常的课程字段、手动课程及导入结果可保存在应用私有目录。只读取你通过系统选择的课表文件，不上传原文件。
账号数据按本机用户区分，未额外对整个数据库加密。切换账号无需独立口令，共用设备的其他使用者可能看到记录。学期设置按账号保存。外观、显示偏好、协议版本由本机共用。正式版发生意外退出时仅在本机记录异常标记，用于下次启动提醒。

四、可选功能
考试提醒默认关闭。开启后，系统通知可显示考试时间。提醒使用本机考试记录，开启时可能申请通知权限，设备重启后会重新安排提醒。关闭后将停止提醒。每个学期的教务和奥卢课表分别保留一次更新前的版本，供撤销使用。
应用不在后台检查版本。你主动打开下载页或项目仓库时，系统会调用浏览器或相关应用访问蒲公英或 GitHub。服务方可见 IP 地址、请求时间等网络信息，适用各自的隐私规则。应用传递的链接不含学号、学校 Cookie、成绩或课表。
分享、复制和反馈由你发起。系统剪贴板或你选定的应用可接收链接、安装包或你填写的文字。分享安装包时会在本机缓存安装包副本，副本不含本机教务记录。反馈请勿填写密码、验证码、学号或其他个人信息。

五、保存期限与管理
本机记录保留至被更新、删除或清除。可在用户管理中删除账号及关联的本机教务记录，不影响学校账号与原文件。清除应用存储或卸载可能导致本机数据丢失，已发出的信息需向接收方另行处理。应用已禁用 Android 自动备份。
你可以在设置中查看协议或撤回同意。撤回后停止使用相关服务并返回首次使用提示，已有本机数据保留。若要清除全部本机记录，可在系统设置中清除应用存储。学校原始数据的查阅及更正请联系学校。隐私问题可通过设置中的意见反馈整理后自行选择接收方，请勿在公开页面发布个人信息。
"""),
    NOTICE("免责声明", """
一、独立开发
校园课表助手是独立开发的非官方校园辅助工具，与南京工程学院无官方隶属关系，未代表学校发布通知。学校名称仅用于说明适用范围，相关标识及内容权利归各自权利人所有。

二、请核对重要信息
学校系统调整、临时调课、网络异常、缓存过期或课表格式差异都可能导致数据延迟、遗漏或显示错误。首次使用、重新导入、调课后以及考试前，请核对学校教务系统与正式通知。课表未显示考试也不能据此认定没有考试。
学分绩点为参考计算，空教室查询不构成预约或使用许可。手动添加及导入的课程请自行核对。所有教务事项以学校系统及正式通知为准。

三、服务与责任
应用无法保证学校系统持续可用，亦无法保证每次同步完整准确。请妥善保管账号和设备。因使用本应用发生争议或损失，相关各方依法承担相应责任。本声明不排除或限制依法不得免除的责任。
"""),
    TERMS("用户协议", """
一、使用范围
请在使用前阅读本协议、隐私政策和免责声明。如同意，可将本应用用于个人学习与日程管理。如不同意，可选择退出。在线教务功能需要有效的学校账号及相应权限。

二、合理使用
请遵守法律法规及学校信息系统管理规定。仅使用本人或经合法授权的账号，不得冒用身份、绕过访问限制、批量抓取、干扰系统运行、非法传播或出售他人信息。请从可信渠道获取安装包，勿将修改版本冒充原版或学校官方产品。

三、维护和变更
功能可能因学校系统变化、安全或维护需要调整、暂停或停止。更新由你自行决定是否安装。涉及个人信息处理等重要条款发生变更时，应用会再次提示你阅读并确认。你可以随时停止使用，在设置中撤回同意或卸载应用。

四、反馈与争议
遇到问题可在设置中整理反馈并自行选择接收方。请先移除涉及本人或他人隐私的内容。争议可协商处理，协商不成时可依法寻求解决。
""")
}

@Composable
internal fun PolicyDialog(policy: Policy, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(policy.title) }, text = {
        SelectionContainer {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("更新于 2026 年 12 月 17 日", color = MaterialTheme.colorScheme.primary)
                policy.content.trim().split("\n\n").forEach { section ->
                    Text(section.substringBefore('\n'), Modifier.padding(top = 16.dp),
                        style = MaterialTheme.typography.titleSmall)
                    Text(section.substringAfter('\n'), Modifier.padding(top = 6.dp))
                }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("返回") } })
}

@Composable
internal fun ConsentDialog(app: TimetableApplication, exit: () -> Unit) {
    var reading by remember { mutableStateOf<Policy?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    reading?.let { PolicyDialog(it) { reading = null }; return }
    AlertDialog(onDismissRequest = { if (!saving) exit() },
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("欢迎使用校园课表助手") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("本应用是一款独立开发的非官方校园辅助工具，与南京工程学院无官方隶属关系。")
                Text("个人教务数据保存在本机。应用不主动保存明文密码。部分校内服务使用 HTTP，请在可信网络下登录。",
                    Modifier.padding(vertical = 10.dp))
                Text("课程、考试和成绩仅供参考，请以学校系统和正式通知为准。使用前请阅读以下条款。")
                Policy.values().forEach { p ->
                    TextButton(onClick = { reading = p }, enabled = !saving) { Text("《${p.title}》") }
                }
                if (failed) Text("保存失败，请检查存储空间后重试", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = exit) { Text("不同意并退出") } },
        confirmButton = {
            Button(enabled = !saving, onClick = {
                saving = true
                scope.launch {
                    try { app.settingsStore.accept(POLICY_REVISION) }
                    catch (_: java.io.IOException) { failed = true; saving = false }
                }
            }) { Text("同意并继续") }
        })
}
