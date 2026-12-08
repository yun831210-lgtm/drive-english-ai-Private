package com.driveenglish.ai.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams

/**
 * Claude (Anthropic 공식 Java SDK).
 * 기본 모델은 claude-opus-5-5. 설정에서 claude-sonnet-5-5 / claude-haiku-5-5 로 바꿀 수 있다.
 * 안전 분류기가 거절하면 서버가 다른 모델로 자동 재시도하도록 fallbacks 를 켠다.
 */
class ClaudeTutor(apiKey: String, private val model: String = DEFAULT_MODEL) : Tutor {
    override val name = "Claude"

    private val client: AnthropicClient = AnthropicOkHttpClient.builder()
        .apiKey(apiKey)
        .maxRetries(1)
        .timeout(java.time.Duration.ofSeconds(90))   // 운전 중 너무 오래 기다리지 않게
        .build()

    override fun complete(system: String, turns: List<Turn>, depth: Depth): String {
        // 대화 중 바로 답해야 하는 일(FAST)은 가장 빠른 Haiku 로: 기다림이 짧아야 대화처럼 느껴진다. 수업 만들기(CAREFUL)는 고른 모델로.
        val model = if (depth == Depth.FAST) FAST_MODEL else this.model
        val b = MessageCreateParams.builder()
            .model(model)
            .maxTokens(if (depth == Depth.CAREFUL) 16000L else 4000L)
            .system(system)
            .outputConfig(
                BetaOutputConfig.builder()
                    .effort(if (depth == Depth.CAREFUL) BetaOutputConfig.Effort.MEDIUM else BetaOutputConfig.Effort.LOW)
                    .build()
            )
        // Haiku 는 서버 측 fallback 을 지원하지 않는다.
        if (!model.contains("haiku")) {
            b.fallbacksDefault().addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
        }
        for (t in turns) {
            if (t.role == "assistant") b.addAssistantMessage(t.text) else b.addUserMessage(t.text)
        }
        try {
            val res = client.beta().messages().create(b.build())
            if (res.stopReason().orElse(null) == BetaStopReason.REFUSAL) {
                throw TutorException("Claude가 이 요청에 답하지 않았어요.")
            }
            val text = res.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
            if (text.isBlank()) throw TutorException("Claude 응답이 비어 있어요.")
            return text
        } catch (e: UnauthorizedException) {
            throw TutorException("Claude API 키가 올바르지 않아요.", e)
        } catch (e: RateLimitException) {
            throw TutorException("Claude 사용량 한도에 걸렸어요. 잠시 후 다시 시도해요.", e)
        } catch (e: AnthropicServiceException) {
            throw TutorException("Claude 서버 오류 (${e.statusCode()})", e)
        } catch (e: AnthropicIoException) {
            throw TutorException("인터넷 연결을 확인해 주세요.", e)
        }
    }

    companion object {
        const val DEFAULT_MODEL = "claude-opus-5-5"
        const val FAST_MODEL = "claude-haiku-5-5"
        val MODELS = listOf("claude-opus-5-5", "claude-sonnet-5-5", "claude-haiku-5-5")
    }
}
