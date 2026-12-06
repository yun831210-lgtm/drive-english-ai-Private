package com.driveenglish.ai.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.driveenglish.ai.ui.MainActivity

/**
 * 학습 중에만 켜지는 포그라운드 서비스.
 * 내비게이션 앱을 앞에 띄우거나 화면이 꺼져도 안드로이드가 마이크와 소리를 막지 않게 해 준다.
 * (수업 진행 자체는 앱 안의 Coach 가 하고, 이 서비스는 "지금 학습 중" 상태를 시스템에 알리는 역할.)
 */
class LessonService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "운전 중 영어 학습", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("DRIVE ENGLISH AI")
            .setContentText(intent?.getStringExtra(EXTRA_TEXT) ?: "영어 학습 중이에요. 안전 운전하세요.")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(ID, n)
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "lesson"
        private const val ID = 7
        private const val EXTRA_TEXT = "text"
        fun start(c: Context, text: String? = null) {
            runCatching { c.startForegroundService(Intent(c, LessonService::class.java).putExtra(EXTRA_TEXT, text)) }
        }
        fun stop(c: Context) { runCatching { c.stopService(Intent(c, LessonService::class.java)) } }
    }
}
