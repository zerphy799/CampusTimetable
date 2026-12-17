package com.njit.timetable.ui.navigation

/** 底部导航目的地 */
enum class TopLevelDestination(val route: String, val label: String) {
    TIMETABLE("timetable", "课表"),
    PROFILE("profile", "个人")
}

/** 所有路由 */
object Routes {
    const val TIMETABLE = "timetable"
    const val PROFILE = "profile"
    const val LOGIN = "login"
    const val USER_MANAGE = "user_manage"
    const val SETTINGS = "settings"
    const val IMPORT = "import"
    const val GRADE = "grade"
    const val EXAM = "exam"
    const val ROOM = "room"
    const val COURSE_EDIT = "course_edit"
    const val MANUAL_COURSES = "manual_courses"
}
