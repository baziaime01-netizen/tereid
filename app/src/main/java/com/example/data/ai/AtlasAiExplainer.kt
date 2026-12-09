package com.example.data.ai

import android.util.Log
import com.example.domain.model.SignalReport
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

sealed interface AiExplanationState {
    data object Idle : AiExplanationState
    data object Loading : AiExplanationState
    data class Streaming(val text: String) : AiExplanationState
    data class Success(val text: String) : AiExplanationState
    data class Error(val message: String) : AiExplanationState
}

class AtlasAiExplainer {

    companion object {
        private const val TAG = "AtlasAiExplainer"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }

    private fun isFirebaseReady(): Boolean = runCatching {
        FirebaseApp.getInstance()
    }.isSuccess

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        val sysInstruction = content {
            text(
                """
                تو دستیار توضیح‌گر سامانه تحلیل کمی ATLAS AI TRADER هستی.
                قوانین قطعی:
                ۱) هیچ قیمت، اندیکاتور، درصد احتمال موفقیت، نتیجه بک‌تست یا هدفی از خودت نساز.
                ۲) فقط اعداد، شواهد موافق، شواهد مخالف، امتیاز کیفیت و محدودیت‌های ارائه‌شده را به زبان فارسی دقیق، بی‌طرف و شفاف خلاصه کن.
                ۳) هرگز سیگنال را قطعی، تضمینی یا بدون ریسک معرفی نکن و تفاوت «امتیاز کیفیت شواهد» با «احتمال موفقیت» را یادآوری کن.
                """.trimIndent()
            )
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sysInstruction
        )
    }

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    fun explainReportStream(report: SignalReport): Flow<AiExplanationState> = flow {
        emit(AiExplanationState.Loading)
        if (!isFirebaseReady()) {
            emit(
                AiExplanationState.Error(
                    "سرویس توضیح هوشمند Firebase در این نسخه پیکربندی نشده است؛ سایر قابلیت‌های تحلیل تکنیکال، بک‌تست و شبیه‌سازی کاملاً فعال هستند."
                )
            )
            return@flow
        }
        val prompt = buildGroundedPrompt(report)
        try {
            val finalText = try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    collectStream(primaryModel, prompt) { partial ->
                        emit(AiExplanationState.Streaming(partial))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out; falling back to gemini-3.5-flash-lite", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    collectStream(fallbackModel, prompt) { partial ->
                        emit(AiExplanationState.Streaming(partial))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                Log.w(TAG, "Primary model transient error; falling back to gemini-3.5-flash-lite", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    collectStream(fallbackModel, prompt) { partial ->
                        emit(AiExplanationState.Streaming(partial))
                    }
                }
            }

            if (finalText.isBlank()) {
                emit(AiExplanationState.Error("مدل توضیح‌گر پاسخ خالی برگرداند."))
            } else {
                emit(AiExplanationState.Success(finalText))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI explanation timed out after fallback", e)
            emit(AiExplanationState.Error("زمان درخواست توضیح هوشمند به پایان رسید. لطفاً دوباره تلاش کنید."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI explanation failed", e)
            emit(AiExplanationState.Error(e.localizedMessage ?: "خطا در ارتباط با سرویس توضیح هوشمند."))
        }
    }

    private suspend fun collectStream(
        model: GenerativeModel,
        prompt: String,
        onPartial: suspend (String) -> Unit
    ): String {
        val sb = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                sb.append(delta)
                onPartial(sb.toString())
            }
        }
        return sb.toString()
    }

    private fun buildGroundedPrompt(report: SignalReport): String = buildString {
        appendLine("گزارش تحلیلی محاسبه‌شده توسط موتور قطعی ATLAS:")
        appendLine("- نماد و بازار: ${report.symbol} (${report.marketType.titleFa})")
        appendLine("- تایم‌فریم اصلی: ${report.primaryTimeframe.labelFa}")
        appendLine("- وضعیت داده: ${report.dataStatus.labelFa} | منابع: ${report.dataSourcesLabel}")
        appendLine("- وضعیت خروجی: ${report.outputStatus.labelFa} | جهت: ${report.scenarioDirection.labelFa}")
        appendLine("- امتیاز کیفیت شواهد: ${report.qualityBreakdown.totalScore0To100} از ۱۰۰ (نسخه وزن ${report.qualityBreakdown.weightsVersion})")
        appendLine("- وضعیت احتمال موفقیت: ${report.probabilityAssessment.displayTextFa}")
        appendLine("- خلاصه ساختار: ${report.structureAnalysis.summaryFa}")
        appendLine("- تعارض تایم‌فریم‌ها: ${report.mtfReport.conflicts.ifEmpty { listOf("ندارد") }.joinToString("؛ ")}")
        if (report.rejectionOrNoSignalReasonsFa.isNotEmpty()) {
            appendLine("- دلایل عدم صدور سیگنال: ${report.rejectionOrNoSignalReasonsFa.joinToString("؛ ")}")
        }
        appendLine("- شواهد موافق: ${report.supportingEvidence.joinToString("؛ ") { it.titleFa }.ifBlank { "ندارد" }}")
        appendLine("- شواهد مخالف: ${report.opposingEvidence.joinToString("؛ ") { it.titleFa }.ifBlank { "ندارد" }}")
        appendLine("- نقطه ابطال: ${report.invalidationPrice ?: "تعریف نشده"} | نسبت R:R: ${report.riskToRewardRatio?.let { "%.2f".format(it) } ?: "ندارد"}")
        appendLine("لطفاً در ۳ تا ۵ خط فارسی روشن، دلیل تصمیم سیستم، ریسک‌های کلیدی و نکته ابطال را توضیح بده بدون آن‌که عددی غیر از موارد بالا اضافه کنی.")
    }
}
