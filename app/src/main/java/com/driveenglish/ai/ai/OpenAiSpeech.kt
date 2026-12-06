package com.driveenglish.ai.ai

import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import com.openai.models.audio.speech.SpeechCreateParams

/**
 * OpenAI 음성 합성 (자연스러운 원어민 목소리). mp3 바이트를 돌려준다. 블로킹 호출 → IO 스레드에서.
 * Claude 를 AI 선생님으로 쓰더라도, 음성 엔진은 OpenAI 를 따로 고를 수 있다.
 */
class OpenAiSpeech(apiKey: String, private val model: String = DEFAULT_MODEL) {
    private val client: OpenAIClient = OpenAIOkHttpClient.builder().apiKey(apiKey).maxRetries(1).timeout(java.time.Duration.ofSeconds(20)).build()

    fun synthesize(text: String, voice: String, style: String, speed: Double): ByteArray {
        val b = SpeechCreateParams.builder()
            .model(model)
            .voice(voice)
            .input(text)
            .responseFormat(SpeechCreateParams.ResponseFormat.MP3)
            .speed(speed.coerceIn(0.5, 1.5))
        if (model.contains("gpt")) b.instructions(style)   // tts-1 계열은 말투 지시를 받지 않음
        client.audio().speech().create(b.build()).use { res -> return res.body().readBytes() }
    }

    companion object { const val DEFAULT_MODEL = "gpt-4o-mini-tts" }
}
