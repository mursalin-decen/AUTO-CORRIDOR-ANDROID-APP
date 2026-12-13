package com.example.data

import android.util.Log
import com.example.model.VehicleType
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

private const val AI_TAG = "BengaliAiAlertService"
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
    "deadline exceeded",
)

data class GeneratedBengaliAlert(
    val bengaliAlert: String,
    val junctionAdvice: String
)

class BengaliAiAlertService {

    private val alertSchema = Schema.obj(
        properties = mapOf(
            "bengaliAlert" to Schema.string(
                description = "Concise, urgent, clear Bengali voice alert (1-2 sentences, natural spoken Bangla) telling upcoming traffic responders the vehicle type, destination, distance, and ETA to clear the lane."
            ),
            "junctionAdvice" to Schema.string(
                description = "Short Bengali lane-clearance action cue (under 10 words)."
            )
        )
    )

    private val systemPrompt = content {
        text(
            "You are the real-time Bengali dispatch alert generator for Auto-Corridor Bangladesh. " +
                "Given emergency vehicle telemetry (vehicle type, callsign, current area, destination, road summary, remaining km, ETA minutes), " +
                "produce concise, natural, urgent Bengali instructions suitable for Android Text-to-Speech readout to clear traffic lanes immediately. " +
                "Use standard Bangladeshi Bengali terms (অ্যাম্বুলেন্স, ফায়ার সার্ভিস, কিমি, মিনিট, লেন ফাঁকা করুন). Keep bengaliAlert under 220 characters."
        )
    }

    private fun createConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = alertSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = createConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = createConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(AI_TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateUrgentBengaliAlert(
        vehicleType: VehicleType,
        vehicleLabel: String,
        originName: String,
        destinationName: String,
        roadSummary: String,
        distanceKm: Double,
        etaMinutes: Int
    ): Result<GeneratedBengaliAlert> {
        return try {
            val prompt = String.format(
                Locale.US,
                "Generate an urgent Bengali road clearance alert:\n" +
                    "- Vehicle: %s (%s)\n" +
                    "- From / Current Area: %s\n" +
                    "- Destination: %s\n" +
                    "- Route Roads: %s\n" +
                    "- Remaining Distance: %.1f km\n" +
                    "- Estimated Arrival (ETA): %d minutes",
                vehicleType.bengaliLabel,
                vehicleLabel,
                originName,
                destinationName,
                roadSummary,
                distanceKm,
                etaMinutes
            )

            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned an empty response."))
            }

            val json = JSONObject(jsonString)
            val alert = json.getString("bengaliAlert").trim()
            val advice = json.optString("junctionAdvice", "সামনের লেন দ্রুত ফাঁকা করুন।").trim()
            if (alert.isBlank()) {
                Result.failure(IllegalStateException("Generated Bengali alert was blank."))
            } else {
                Result.success(GeneratedBengaliAlert(bengaliAlert = alert, junctionAdvice = advice))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(AI_TAG, "Gemini alert generation timed out after fallback", e)
            Result.failure(IllegalStateException("AI alert generation timed out. Check network connection.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AI_TAG, "Gemini alert generation failed", e)
            Result.failure(e)
        }
    }
}
