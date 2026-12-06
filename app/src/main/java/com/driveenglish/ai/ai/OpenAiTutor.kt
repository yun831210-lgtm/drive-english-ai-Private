package com.driveenglish.ai.ai

import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
import com.openai.errors.RateLimitException
import com.openai.errors.UnauthorizedException
import com.openai.models.chat.completions.ChatCompletionCreateParams

/**
 * ChatGPT (OpenAI 공식 Java SDK). 모델 이름은 설정에서 직접 입력한다.
 */
class OpenAiTutor(apiKey: String, private val model: String = DEFAULT_MODEL) : Tutor {
    override val name = "ChatGPT"

    private val client: OpenAIClient = OpenAIOkHttpClient.builder()
        .apiKey(apiKey)
        .maxRetries(1)
        .timeout(java.time.Duration.ofSeconds(90))   // 운전 중 너무 오래 기다리지 않게
        .build()

    override fun complete(system: String, turns: List<Turn>, depth: Depth): String {
        val b = ChatCompletionCreateParams.builder()
            .model(model)
            .addSystemMessage(system)
        for (t in turns) {
            if (t.role == "assistant") b.addAssistantMessage(t.text) else b.addUserMessage(t.text)
        }
        try {
            val res = client.chat().completions().create(b.build())
            val text = res.choices().firstOrNull()?.message()?.content()?.orElse(null)
            if (text.isNullOrBlank()) throw TutorException("ChatGPT 응답이 비어 있어요.")
            return text
        } catch (e: UnauthorizedException) {
            throw TutorException("OpenAI API 키가 올바르지 않아요.", e)
        } catch (e: RateLimitException) {
            throw TutorException("OpenAI 사용량 한도에 걸렸어요. 잠시 후 다시 시도해요.", e)
        } catch (e: OpenAIServiceException) {
            throw TutorException("OpenAI 서버 오류 (${e.statusCode()})", e)
        } catch (e: OpenAIIoException) {
            throw TutorException("인터넷 연결을 확인해 주세요.", e)
        }
    }

    companion object {
        const val DEFAULT_MODEL = "gpt-5-mini"
    }
}
