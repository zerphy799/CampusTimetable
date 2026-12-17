package com.njit.timetable.localui

import android.app.*
import android.content.*
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.njit.timetable.*
import com.njit.timetable.ui.profile.needsConsent
import com.njit.timetable.ui.timetable.readExamCache
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import java.time.*

private const val CHANNEL="exam_reminders"
private const val NOTICE=2815

class ScheduleReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) = refreshAsync(context)
}
private fun BroadcastReceiver.refreshAsync(context:Context) {
    val pending=goAsync()
    val app=context.applicationContext as TimetableApplication
    app.localSchedule.scope.launch {
        try { app.localSchedule.refresh() } finally { pending.finish() }
    }
}

internal class LocalSchedule(private val app:TimetableApplication) {
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val mutex=Mutex()
    private val alarm get()=app.getSystemService(AlarmManager::class.java)
    private val notices get()=app.getSystemService(NotificationManager::class.java)
    private val settings=app.settingsStore
    private val open by lazy {
        PendingIntent.getActivity(app,0,Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    private val tick by lazy {
        PendingIntent.getBroadcast(app,1,Intent(app,ScheduleReceiver::class.java),PendingIntent.FLAG_IMMUTABLE)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun observe() {
        app.semesters.active.flatMapLatest { term ->
            if(term==null) flowOf(Unit) else settings.reminders(term.userId).distinctUntilChanged().flatMapLatest { enabled ->
                if (!enabled) flowOf(Unit) else app.database.cacheDao().observe(term.userId,"exam")
                    .distinctUntilChanged().map { Unit }
            }
        }.conflate().collect { refresh() }
    }

    fun canNotify():Boolean=NotificationManagerCompat.from(app).areNotificationsEnabled() &&
        (android.os.Build.VERSION.SDK_INT<26 || notices.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE)

    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutex.withLock {
            try { update() }
            catch(e:CancellationException) { throw e }
            catch(_:Exception) {
                // 离线缓存不可用时，不保留已失效账号的提醒。
                runCatching { notices.cancel(NOTICE) }
            }
        }
    }

    private suspend fun update() {
        val now=LocalDateTime.now()
        val term=if(needsConsent(settings.acceptedRevision.first())) null else app.semesters.current()
        alarm.cancel(tick)
        if(term==null || !settings.reminders(term.userId).first() || !canNotify()) {
            notices.cancel(NOTICE)
            return
        }
        val record=app.database.cacheDao().record(term.userId,"exam",term.term.key)
        val entries=readExamCache(term.userId,listOfNotNull(record))
        val key="alert:${term.id}:${term.term.key}"
        val last=app.database.cacheDao().record(term.userId,"alert","${term.id}")
        val sent=last?.content?.removePrefix("$key/")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        val validSent=sent?.takeIf { previous -> entries.any { it.exam.start==previous } }
        val plan=LocalPlanner.alerts(term,entries,now,validSent)
        val due=plan.due
        if(due!=null && app.semesters.current()==term && settings.reminders(term.userId).first()) {
            showNotice(due,now)
            app.database.cacheDao().put(com.njit.timetable.data.local.entity.AcademicRecord(
                term.userId,"alert",term.id.toString(),"$key/$due"))
        } else if(validSent==null || validSent<=now) notices.cancel(NOTICE)
        plan.upcoming?.let {
            val whenMillis=it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,whenMillis,tick)
        }
    }

    private fun showNotice(time:LocalDateTime,now:LocalDateTime) {
        if(android.os.Build.VERSION.SDK_INT>=26) {
            notices.createNotificationChannel(NotificationChannel(CHANNEL,"考试提醒",NotificationManager.IMPORTANCE_DEFAULT).apply {
                lockscreenVisibility=Notification.VISIBILITY_SECRET
            })
        }
        val notification=NotificationCompat.Builder(app,CHANNEL).setSmallIcon(R.drawable.exam_icon)
            .setContentTitle("考试提醒").setContentText("${time.toLocalTime()} 有考试，请打开课表核对安排")
            .setVisibility(NotificationCompat.VISIBILITY_SECRET).setContentIntent(open).setAutoCancel(true)
            .setTimeoutAfter(Duration.between(now,time).toMillis().coerceAtLeast(1)).build()
        notices.notify(NOTICE,notification)
    }
}
