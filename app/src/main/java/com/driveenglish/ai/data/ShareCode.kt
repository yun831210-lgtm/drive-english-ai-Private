package com.driveenglish.ai.data

import org.json.JSONObject

/**
 * 가족끼리 AI 설정 나누기: 내 폰에서 만든 "공유 코드"를 카카오톡 등으로 보내고, 상대 폰에서 붙여 넣으면 키·AI 설정이 그대로 들어간다.
 * 이름·성별·진도는 옮기지 않는다 (사람마다 따로).
 * 코드는 한눈에 키가 보이지 않게 섞어 둔 것일 뿐 암호화가 아니다. 가족 대화방 밖으로 보내지 말 것.
 */
object ShareCode {
    private const val PREFIX = "DEAI1:"
    private val MIX = "DriveEnglishAI-family".toByteArray()

    private fun mix(b: ByteArray) = ByteArray(b.size) { (b[it].toInt() xor MIX[it % MIX.size].toInt()).toByte() }

    fun encode(p: Progress): String {
        val o = JSONObject().put("provider", p.provider).put("claudeKey", p.claudeKey).put("claudeModel", p.claudeModel)
            .put("openaiKey", p.openaiKey).put("openaiModel", p.openaiModel).put("voiceEngine", p.voiceEngine).put("sttEngine", p.sttEngine)
        return PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(mix(o.toString().toByteArray()))
    }

    /** 붙여 넣은 글(메시지 전체여도 됨)에서 코드를 찾아 설정에 넣는다. 성공하면 true. */
    fun apply(text: String, p: Progress): Boolean {
        val code = Regex("DEAI1:[A-Za-z0-9_-]+").find(text)?.value ?: return false
        val o = runCatching { JSONObject(String(mix(java.util.Base64.getUrlDecoder().decode(code.removePrefix(PREFIX))))) }.getOrNull() ?: return false
        o.optString("provider").takeIf { it.isNotBlank() }?.let { p.provider = it }
        o.optString("claudeKey").takeIf { it.isNotBlank() }?.let { p.claudeKey = it }
        o.optString("claudeModel").takeIf { it.isNotBlank() }?.let { p.claudeModel = it }
        o.optString("openaiKey").takeIf { it.isNotBlank() }?.let { p.openaiKey = it }
        o.optString("openaiModel").takeIf { it.isNotBlank() }?.let { p.openaiModel = it }
        o.optString("voiceEngine").takeIf { it.isNotBlank() }?.let { p.voiceEngine = it }
        o.optString("sttEngine").takeIf { it.isNotBlank() }?.let { p.sttEngine = it }
        p.save()
        return true
    }

    /** 앱을 만들 때 넣은 키 풀기 (build.gradle.kts 의 hide() 와 짝). */
    fun unhide(s: String): String = if (s.isBlank()) "" else runCatching { String(mix(java.util.Base64.getDecoder().decode(s))) }.getOrDefault("")
}
