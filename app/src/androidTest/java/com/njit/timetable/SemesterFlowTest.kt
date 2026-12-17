package com.njit.timetable

import androidx.room.Room
import com.njit.timetable.ui.timetable.observeSchedule
import androidx.activity.compose.setContent
import androidx.test.platform.app.InstrumentationRegistry
import com.njit.timetable.data.local.*
import com.njit.timetable.data.local.entity.*
import com.njit.timetable.data.remote.ZhengFangParser.ParseIssue
import com.njit.timetable.domain.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class SemesterFlowTest {
    @Test fun sandboxUiShowsTermManagementAndGpa() = runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext.applicationContext as TimetableApplication
        check(app.packageName.endsWith(".sandbox"))
        val automation=instrumentation.uiAutomation
        fun find(node:android.view.accessibility.AccessibilityNodeInfo?, label:String):android.view.accessibility.AccessibilityNodeInfo? {
            if(node==null || node.packageName?.toString()!=app.packageName) return null
            if(node.text?.toString()==label || node.contentDescription?.toString()==label) return node
            for(i in 0 until node.childCount) find(node.getChild(i),label)?.let { return it }
            return null
        }
        fun waitFor(label:String):android.view.accessibility.AccessibilityNodeInfo {
            repeat(40) {
                find(automation.rootInActiveWindow,label)?.let { return it }
                Thread.sleep(150)
            }
            error("Missing sandbox control: $label")
        }
        fun tap(label:String) {
            var node=waitFor(label)
            while(!node.isClickable) node=requireNotNull(node.parent)
            assertTrue(node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
            Thread.sleep(450)
        }
        fun capture(name:String) {
            check(automation.rootInActiveWindow?.packageName?.toString()==app.packageName)
            val frame=requireNotNull(automation.takeScreenshot())
            val small=android.graphics.Bitmap.createScaledBitmap(frame,405,900,true)
            app.openFileOutput(name,android.content.Context.MODE_PRIVATE).use {
                small.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
            }
            frame.recycle()
        }
        val settings=app.settingsStore
        // Only this disposable fixture gets the preconfigured policy revision.
        settings.accept(com.njit.timetable.ui.profile.POLICY_REVISION)
        val uid=900007L
        settings.setCurrentUser(uid)
        app.database.semesters().deleteUser(uid)
        val today=java.time.LocalDate.now()
        val year=today.year.coerceAtLeast(2024)
        val termFixture=app.database.semesters().select(Semester(userId=uid,year=year,half=1,start=today.toString()))
        val exam=com.njit.timetable.data.remote.Exam("测试课程","$today 14:00-16:00","模拟考场","","","")
        app.database.cacheDao().put(AcademicRecord(uid,"exam",termFixture.term.key,org.json.JSONArray().put(exam.json()).toString()))
        val rows=listOf("95","89.5","72","63","55","通过").map {
            com.njit.timetable.data.remote.JwglxtApi.GradeRow("模拟课程 $it","2",it,"","","","","")
        }
        val store=PersistentGradeSnapshotStore(app)
        store.save(uid,com.njit.timetable.data.GradeSnapshot(mapOf(termFixture.term.key to rows),
            com.njit.timetable.domain.engine.GpaCalculator.summarize(rows.map { it.score to it.credit }),1))
        val intent=android.content.Intent(app,MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity=instrumentation.startActivitySync(intent)
        try {
            val examTitle="本周考试 1 场  ·  测试课程"
            val anchor=waitFor(examTitle)
            val original=android.graphics.Rect().also { anchor.getBoundsInScreen(it) }
            tap(examTitle)
            tap("全部考试")
            waitFor("考试安排")
            waitFor("测试课程")
            tap("返回")
            fun checkAnchor() {
                val now=android.graphics.Rect().also { waitFor(examTitle).getBoundsInScreen(it) }
                assertEquals(original,now)
            }
            checkAnchor()
            tap("更多操作")
            tap("更新教务课表")
            waitFor("返回")
            tap("返回")
            checkAnchor()
            tap("更多操作")
            tap("学期管理")
            tap("新建学期")
            waitFor("保存并使用")
            assertNull(find(automation.rootInActiveWindow,"总周数"))
            fun bounds(label:String):android.graphics.Rect {
                var node=waitFor(label)
                while(!node.isClickable) node=requireNotNull(node.parent)
                return android.graphics.Rect().also { node.getBoundsInScreen(it) }
            }
            val form=bounds("学年")
            for(label in listOf("学期","开学日期")) {
                assertEquals(form.width(),bounds(label).width())
                assertEquals(form.left,bounds(label).left)
            }
            tap("学年")
            waitFor("选择学年")
            val option=bounds("2026-2027")
            assertTrue(kotlin.math.abs(form.left-option.left)<=2)
            assertTrue(kotlin.math.abs(form.right-option.right)<=2)
            tap("2026-2027")
            tap("学期")
            waitFor("选择学期")
            assertTrue(kotlin.math.abs(form.width()-bounds("第二学期").width())<=2)
            tap("第二学期")
            waitFor("2026-2027")
            waitFor("第二学期")
            tap("取消")
            tap("完成")
            tap("个人")
            tap("绩点分析")
            waitFor("累计加权绩点 / 5")
            waitFor("总评分布")
            capture("analysis.png")
            tap("80 至不足 90")
            waitFor("模拟课程 89.5")
            capture("bands.png")
            automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            Thread.sleep(550)
            tap("$year–${year+1} · 第1学期")
            waitFor("学期加权绩点 / 5")
            tap("返回")
            tap("设置")
            waitFor("考试提醒")
            fun scrollTo(label:String, down:Boolean) {
                repeat(9) {
                    val root=requireNotNull(automation.rootInActiveWindow)
                    check(root.packageName.toString()==app.packageName)
                    val target=find(root,label)
                    if (target!=null && target.isVisibleToUser) {
                        val rect=android.graphics.Rect().also { target.getBoundsInScreen(it) }
                        if(!rect.isEmpty && rect.height()>24) return
                    }
                    val frame=android.graphics.Rect().also { root.getBoundsInScreen(it) }
                    val x=frame.centerX()
                    val delta=frame.height()/9 * (if(down) 1 else -1)
                    val from=frame.centerY()+delta
                    val to=frame.centerY()-delta
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(
                        automation.executeShellCommand("input swipe $x $from $x $to 720")
                    ).use { it.readBytes() }
                    Thread.sleep(600)
                }
                waitFor(label)
            }
            val star="GitHub · 投喂一颗 Star"
            scrollTo("复制仓库地址",true)
            waitFor(star)
            waitFor(com.njit.timetable.ui.profile.Distribution.repository)
            waitFor("复制仓库地址")
            capture("star.png")
            scrollTo("分享应用",false)
            capture("share-before.png")
            automation.waitForIdle(400,3000)
            tap("分享应用")
            capture("share-after.png")
            waitFor("公开下载二维码")
            waitFor("分享链接")
            waitFor(com.njit.timetable.ui.profile.Distribution.link)
            tap("关闭")
            assertNull(find(automation.rootInActiveWindow,"桌面小组件"))
            assertNull(find(automation.rootInActiveWindow,"添加到桌面"))
            // Verify that a reduced schedule cannot be committed accidentally.
            val term=app.database.semesters().current(uid)!!
            val row=ManualCourseDraft(name="fixture").toCourse(0).copy(source=CourseSource.ZHENG_FANG)
                .toEntity().copy(termId=term.id,dayOfWeek=7,weeks="1")
            val reduced=SchedulePreview(term,row.source,listOf(row),emptyList(),0,
                com.njit.timetable.domain.engine.ScheduleDiff.compare(listOf(row.copy(weeks="1,2,3,4")),listOf(row)))
            val cancel=java.util.concurrent.atomic.AtomicBoolean()
            instrumentation.runOnMainSync {
                (activity as MainActivity).setContent {
                    com.njit.timetable.ui.timetable.ScheduleDialog(reduced,false,null,
                        { error("Unexpected commit") }, { cancel.set(true) })
                }
            }
            waitFor("核对教务课表")
            waitFor("已核对缺失或未识别的课程")
            var button=waitFor("确认更新")
            while(!button.isClickable && button.isEnabled) button=requireNotNull(button.parent)
            assertFalse(button.isEnabled)
            tap("保留原课表")
            assertTrue(cancel.get())
            Unit
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            settings.withdraw()
            store.save(uid,com.njit.timetable.data.GradeSnapshot())
            app.database.cacheDao().clearRecords(uid)
            app.database.semesters().deleteUser(uid)
            settings.setCurrentUser(0)
        }
    }

    @Test fun sandboxRecomputesWeeksAfterReplaceUndoAndDeletion() = runBlocking {
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TimetableApplication
        check(app.packageName.endsWith(".sandbox"))
        val db=app.database
        val uid=0L
        val dao=db.courseDao()
        app.settingsStore.setCurrentUser(uid)
        db.semesters().deleteUser(uid)
        val term=db.semesters().select(Semester(userId=uid,year=2026,half=1,start="2026-08-31",weeks=2))
        suspend fun last()=app.observeSchedule().first { it!=null }!!.lastWeek
        suspend fun replace(source:CourseSource,week:Int) {
            val next=ManualCourseDraft(name="sample",weeksText=week.toString()).toCourse(uid).copy(source=source)
            app.schedules.apply(app.schedules.preview(db.semesters().current(uid)!!,source,listOf(next)))
        }
        try {
            assertNull(last())
            replace(CourseSource.ZHENG_FANG,21)
            replace(CourseSource.OULU_IMPORT,19)
            assertEquals(21,last())
            replace(CourseSource.ZHENG_FANG,12)
            assertEquals(19,last())
            val id=dao.insert(ManualCourseDraft(name="extra",weeksText="24").toCourse(uid).toEntity().copy(termId=term.id))
            assertEquals(24,last())
            dao.deleteManual(id,uid,term.id)
            assertEquals(19,last())
            app.schedules.undo(db.semesters().current(uid)!!,"ZHENG_FANG")
            assertEquals(21,last())
            db.semesters().select(term.copy(id=0,half=2,start="2027-02-22"))
            assertNull(last())
            db.semesters().select(db.semesters().find(uid,term.id)!!)
            assertEquals(21,last())
        } finally {
            dao.clearAll(uid)
            db.cacheDao().clearRecords(uid)
            db.semesters().deleteUser(uid)
        }
    }

    @Test fun sandboxRemindersRemainOptIn() = runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val ctx=instrumentation.targetContext
        check(ctx.packageName.endsWith(".sandbox"))
        val app=ctx.applicationContext as TimetableApplication
        val settings=app.settingsStore
        val a=900001L
        val b=900002L
        settings.clearOptions(a)
        assertFalse(settings.reminders(a).first())
        settings.reminders(a,true)
        assertTrue(settings.reminders(a).first())
        assertFalse(settings.reminders(b).first())
        settings.clearOptions(a)
        assertFalse(settings.reminders(a).first())
        assertFalse(android.appwidget.AppWidgetManager.getInstance(ctx).installedProviders.any {
            it.provider.packageName==ctx.packageName
        })
    }

    @Test fun accountTermReplacementUndoAndRestart() = runBlocking {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        check(ctx.packageName.endsWith(".sandbox"))
        val file="terms-${System.nanoTime()}.db"
        fun open()=Room.databaseBuilder(ctx,AppDatabase::class.java,file).build()
        var db=open()
        try {
            val dao=db.semesters()
            val courses=db.courseDao()
            val repo=ScheduleRepository(db)
            val manual=ManualCourseDraft(name="manual").toCourse(1)
            val academic=CourseSource.ZHENG_FANG
            val fileSource=CourseSource.OULU_IMPORT
            val base=manual.copy(source=academic,name="before")
            val oulu=manual.copy(source=fileSource,name="Oulu")
            courses.insertAll(listOf(manual,base,oulu,manual.copy(userId=2)).map { it.toEntity() })
            db.cacheDao().put(AcademicRecord(1,"pending","old","{}"))
            var first=dao.select(Semester(userId=1,year=2026,half=1,start="2026-09-02",weeks=20))
            val other=dao.select(first.copy(id=0,userId=2,start="2026-09-14"))
            assertEquals("2026-08-31",first.monday.toString())
            assertEquals(1,courses.getCourses(2,other.id).size)
            val stale=repo.preview(first,academic,listOf(base.copy(name="stale")))
            val spring=dao.select(first.copy(id=0,half=2,start="2027-01-18",weeks=16))
            assertTrue(runCatching { repo.apply(stale) }.isFailure)
            assertTrue(courses.getCourses(1,spring.id).isEmpty())
            repo.apply(repo.preview(spring,academic,listOf(base.copy(name="spring"))))
            first=dao.select(dao.find(1,first.id)!!)
            assertTrue(runCatching { dao.select(first.copy(id=0)) }.isFailure)
            assertEquals(first,dao.current(1))
            val plan=repo.preview(first,academic,listOf(base.copy(name="after")),listOf(ParseIssue(1,"bad","format")))
            assertNotNull(db.cacheDao().record(1,"pending:${first.id}","old"))
            repo.apply(plan)
            assertTrue(runCatching { repo.apply(plan) }.isFailure)
            first=dao.current(1)!!
            repo.apply(repo.preview(first,fileSource,listOf(oulu.copy(name="new Oulu"))))
            first=dao.current(1)!!
            repo.undo(first,academic.name)
            assertNotNull(db.cacheDao().record(1,"pending:${first.id}","old"))
            assertEquals(setOf("before","manual","new Oulu"),courses.getCourses(1,first.id).map { it.name }.toSet())
            first=dao.current(1)!!
            assertTrue(runCatching { repo.undo(first,academic.name) }.isFailure)
            repo.undo(first,fileSource.name)
            repeat(25) { repo.apply(repo.preview(dao.current(1)!!,academic,listOf(base.copy(name="rev$it")))) }
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM courses WHERE previous=1").use {
                assertTrue(it.moveToFirst())
                assertEquals(1,it.getInt(0))
            }
            db.close()
            db=open()
            assertEquals(20,db.semesters().current(1)!!.weeks)
            assertEquals(other,db.semesters().current(2))
            assertEquals("spring",db.courseDao().getCourses(1,spring.id).single().name)
            assertEquals(setOf("rev24","manual","Oulu"),db.courseDao().getCourses(1,first.id).map { it.name }.toSet())
        } finally { db.close();ctx.deleteDatabase(file) }
    }
}
