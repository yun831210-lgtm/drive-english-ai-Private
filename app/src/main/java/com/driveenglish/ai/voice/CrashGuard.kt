package com.driveenglish.ai.voice

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/**
 * 앱이 갑자기 꺼지는 것을 막고 원인을 남긴다.
 *  - 휴대폰 AI 엔진(목소리·한국어 목소리·듣기)을 켜거나 쓰기 직전에 표시 파일을 남기고, 끝나면 지운다.
 *    앱이 꺼져서 표시가 남아 있으면, 다음 실행 때 그 엔진을 꺼 두고(휴대폰 기본 기능으로 대신) 알려 준다.
 *  - 그 밖의 오류도 내용을 저장해 두었다가 다음 실행 때 보여 준다 (복사해서 보낼 수 있게).
 */
object CrashGuard {
    enum class Part(val title: String) { VOICE("휴대폰 AI 목소리(영어)"), KOREAN("휴대폰 AI 한국어 목소리"), EARS("휴대폰 AI 듣기"), FAST_EARS("휴대폰 AI 빠른 듣기"), VAD("말 시작·끝 감지") }

    private lateinit var app: Context
    private fun dir() = File(app.filesDir, "guard").apply { mkdirs() }
    private fun prefs() = app.getSharedPreferences("crash_guard", Context.MODE_PRIVATE)

    fun install(ctx: Context) {
        app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { File(dir(), "crash.txt").writeText("[${t.name}] " + e.stackTraceToString().take(6000)) }
            previous?.uncaughtException(t, e)
        }
    }

    /** 위험한 작업(AI 엔진 켜기·말하기·알아듣기) 앞뒤로 표시를 남긴다. */
    fun <T> watch(part: Part, block: () -> T): T {
        val f = File(dir(), "running-" + part.name)
        runCatching { f.writeText(System.currentTimeMillis().toString()) }
        try { return block() } finally { f.delete() }
    }

    fun isOff(part: Part) = ::app.isInitialized && prefs().getBoolean("off-" + part.name, false)
    fun turnOn(part: Part) { prefs().edit().putBoolean("off-" + part.name, false).apply() }

    /** 앱 시작 때: 지난번에 꺼졌으면 원인을 정리해서 돌려준다 (없으면 null). */
    fun lastProblem(): String? {
        val lines = mutableListOf<String>()
        val crash = File(dir(), "crash.txt")
        val crashText = if (crash.exists()) crash.readText().also { crash.delete() } else null
        val exit = exitInfo()
        // 앱을 직접 닫은 것(스와이프 등)은 문제로 보지 않는다: 오류 기록이 있을 때만 엔진을 꺼 둔다
        val abnormal = crashText != null || exit != null || Build.VERSION.SDK_INT < 30
        Part.entries.filter { File(dir(), "running-" + it.name).exists() }.forEach { p ->
            File(dir(), "running-" + p.name).delete()
            if (abnormal) {
                prefs().edit().putBoolean("off-" + p.name, true).apply()
                lines += "• ${p.title}을(를) 쓰는 중에 앱이 꺼졌어요. 그래서 이 기능은 꺼 두고 휴대폰 기본 기능으로 대신해요. (설정 → 목소리·듣기에서 다시 켤 수 있어요)"
            }
        }
        if (crashText != null) lines += "\n[오류 내용]\n$crashText"
        if (exit != null) lines += "\n[휴대폰이 알려 준 종료 이유]\n$exit"
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /** 안드로이드가 기록한 지난번 비정상 종료 (Android 11+). 이미 보여 준 것은 다시 안 보여 준다. */
    private fun exitInfo(): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        return runCatching {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val e = am.getHistoricalProcessExitReasons(app.packageName, 0, 1).firstOrNull() ?: return null
            val seen = prefs().getLong("seen", 0)
            prefs().edit().putLong("seen", e.timestamp).apply()
            if (e.timestamp <= seen) return null
            val bad = e.reason in setOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR,
                ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
                ApplicationExitInfo.REASON_SIGNALED) || e.reason == ApplicationExitInfo.REASON_EXIT_SELF && e.status != 0
            if (!bad) return null
            val why = when (e.reason) {
                ApplicationExitInfo.REASON_CRASH -> "앱 오류"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "AI 엔진(네이티브) 오류"
                ApplicationExitInfo.REASON_ANR -> "응답 없음"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "메모리 부족"
                ApplicationExitInfo.REASON_EXIT_SELF -> "엔진이 스스로 종료 (status ${e.status})"
                ApplicationExitInfo.REASON_SIGNALED -> "신호로 종료 (${e.status})"
                else -> "이유 코드 ${e.reason}"
            }
            "$why · ${e.description ?: ""} · 메모리 ${e.pss / 1024}MB"
        }.getOrNull()
    }
}
