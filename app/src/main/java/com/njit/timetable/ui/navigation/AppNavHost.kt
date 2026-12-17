package com.njit.timetable.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.njit.timetable.TimetableApplication
import com.njit.timetable.ui.imports.ImportScreen
import com.njit.timetable.ui.login.LoginScreen
import com.njit.timetable.ui.profile.ProfileScreen
import com.njit.timetable.ui.profile.SettingsScreen
import com.njit.timetable.ui.profile.UserManageScreen
import com.njit.timetable.ui.query.EmptyRoomScreen
import com.njit.timetable.ui.query.ExamScreen
import com.njit.timetable.ui.query.GradeScreen
import com.njit.timetable.ui.timetable.TimetableScreen
import com.njit.timetable.ui.timetable.ManualCoursesScreen
import com.njit.timetable.ui.web.JwglxtWebScreen

@Composable
fun AppNavHost(app: TimetableApplication) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.TIMETABLE

    val showBottomBar = currentRoute == TopLevelDestination.TIMETABLE.route ||
            currentRoute == TopLevelDestination.PROFILE.route

    // 底栏和页面分开布局。切换路由时，正在淡出的周课表仍保留原来的可用高度。
    val barHeight = 80.dp
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.TIMETABLE.route,
            // 路由加载中也始终占满可用区域，避免空内容参与尺寸过渡。
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
            enterTransition = { fadeIn(tween(160)) },
            exitTransition = { fadeOut(tween(100)) },
            popEnterTransition = { fadeIn(tween(160)) },
            popExitTransition = { fadeOut(tween(100)) }
        ) {
            composable(Routes.TIMETABLE) {
                Box(Modifier.fillMaxSize().padding(bottom=barHeight)) {
                    TimetableScreen(
                        app = app,
                        onOpenLogin = { navController.navigate("sync") },
                        onOpenImport = { navController.navigate(Routes.IMPORT) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenExams = { navController.navigate(Routes.EXAM) },
                        onOpenManualCourses = { navController.navigate(Routes.MANUAL_COURSES) }
                    )
                }
            }
            composable(Routes.PROFILE) {
                Box(Modifier.fillMaxSize().padding(bottom=barHeight)) {
                    ProfileScreen(
                        app = app,
                        onOpenLogin = { navController.navigate(Routes.LOGIN) },
                        onOpenUserManage = { navController.navigate(Routes.USER_MANAGE) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenGpa = { navController.navigate("gpa") },
                        onOpenGrade = { navController.navigate(Routes.GRADE) },
                        onOpenExam = { navController.navigate(Routes.EXAM) },
                        onOpenRoom = { navController.navigate(Routes.ROOM) }
                    )
                }
            }
            composable("gpa") {
                com.njit.timetable.ui.query.GpaScreen(app) { navController.popBackStack() }
            }
            for (route in listOf(Routes.LOGIN,"sync")) {
                composable(route) {
                    WithSemester(app,{navController.popBackStack()}, true) {
                        LoginScreen(app,{navController.popBackStack()},{navController.popBackStack()},route=="sync")
                    }
                }
            }
            composable(Routes.USER_MANAGE) {
                UserManageScreen(app = app, onBack = { navController.popBackStack() }, onAddAccount = { navController.navigate(Routes.LOGIN) })
            }
            composable(Routes.MANUAL_COURSES) {
                ManualCoursesScreen(app = app, onBack = { navController.popBackStack() })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(app = app, onBack = { navController.popBackStack() })
            }
            composable(Routes.GRADE) {
                WithSemester(app,{navController.popBackStack()}) {
                GradeScreen(app, { navController.popBackStack() }, { navController.navigate(Routes.LOGIN) },
                    { navController.navigate("academic_web") })
                }
            }
            composable(Routes.EXAM) {
                WithSemester(app,{navController.popBackStack()}) {
                ExamScreen(app, { navController.popBackStack() }, { navController.navigate(Routes.LOGIN) },
                    { navController.navigate("academic_web") })
                }
            }
            composable("academic_web") {
                JwglxtWebScreen(app, "教务原页", "/xtgl/index_initMenu.html", { navController.popBackStack() })
            }
            composable(Routes.ROOM) {
                WithSemester(app,{navController.popBackStack()}) {
                EmptyRoomScreen(app, { navController.popBackStack() }, { navController.navigate(Routes.LOGIN) },
                    { navController.navigate("academic_web") })
                }
            }
            composable(Routes.IMPORT) {
                ImportScreen(
                    app = app,
                    onBack = { navController.popBackStack() }
                )
            }
        }
        if(showBottomBar) {
            NavigationBar(modifier=Modifier.align(Alignment.BottomCenter).height(barHeight),
                windowInsets=WindowInsets(0,0,0,0),containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                TopLevelDestination.entries.forEach { dest ->
                    NavigationBarItem(
                        selected = currentRoute == dest.route,
                        onClick = {
                            if(currentRoute!=dest.route) navController.navigate(dest.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (dest == TopLevelDestination.TIMETABLE)
                                    Icons.AutoMirrored.Filled.EventNote else Icons.Filled.Person,
                                contentDescription = null
                            )
                        },
                        label = { Text(dest.label) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WithSemester(app:TimetableApplication, back:()->Unit, login:Boolean=false, content:@Composable ()->Unit) {
    // 查询页在切换账号后重新确认；认证过程中不因账号指针变化而重建网页。
    val owner by app.semesters.user.collectAsState(initial=-1L)
    if(owner<0) {
        Box(Modifier.fillMaxSize())
        return
    }
    key(if(login) -1L else owner) {
        var ready by remember { mutableStateOf<Boolean?>(null) }
        val scope=rememberCoroutineScope()
        LaunchedEffect(Unit) { ready=app.semesters.current()!=null }
        if(ready==false) com.njit.timetable.ui.timetable.SemesterDialog(app) {
            scope.launch { if(app.semesters.current()!=null) ready=true else back() }
        }
        Box(Modifier.fillMaxSize()) { if(ready==true) content() }
    }
}
