package com.omersusin.ruta.data

import com.omersusin.ruta.data.db.DailyStepsEntity
import com.omersusin.ruta.data.db.WorkoutEntity
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * BYOK chat-completions client (P5a). One OpenAI-shaped client covers
 * Groq / OpenRouter / Gemini (official OpenAI-compatible endpoints,
 * verified in research). Only precomputed aggregates are sent — never
 * coordinates or raw GPS. Manual trigger only; caller caches by
 * [payloadHash] and validates numbers with [numbersGrounded].
 */
object AiInsightsClient {

    /**
     * Bump whenever [buildPayloadJson] sends a different shape or scope.
     * Consent is stored per provider against this version (SEC-06), so a
     * payload change forces the consent dialog to show again with text
     * that matches what is actually sent.
     */
    const val PAYLOAD_VERSION = 1

    data class Provider(
        val id: String,
        val displayName: String,
        val baseUrl: String,
        val defaultModel: String,
        /** Plain-language retention note shown in the consent sheet. */
        val retentionNote: String,
    )

    val PROVIDERS = listOf(
        Provider(
            id = "groq",
            displayName = "Groq",
            baseUrl = "https://api.groq.com/openai/v1",
            defaultModel = "llama-3.3-70b-versatile",
            retentionNote = "Groq does not retain requests by default; it may temporarily store them for up to 30 days for reliability.",
        ),
        Provider(
            id = "openrouter",
            displayName = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            defaultModel = "meta-llama/llama-3.3-70b-instruct",
            retentionNote = "OpenRouter does not retain data by default; it varies by model provider, and you can enable ZDR in your own account.",
        ),
        Provider(
            id = "gemini",
            displayName = "Gemini",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai/",
            // Device-verified 2026-12-14: gemini-2.0-flash now 404s for
            // chat on the owner's key, while gemini-flash-latest is in
            // the live models list. Model names churn; the field stays
            // editable and the dropdown strips the models/ prefix.
            defaultModel = "gemini-flash-latest",
            retentionNote = "Gemini's free tier may use content for product improvement; the paid tier does not.",
        ),
    )

    fun providerById(id: String): Provider =
        PROVIDERS.firstOrNull { it.id == id } ?: PROVIDERS.first()

    class AiException(val statusCode: Int, message: String) : Exception(message)

    /** Aggregates only: 28 daily step totals + means, never coordinates. */
    fun buildPayloadJson(
        days: List<DailyStepsEntity>,
        workouts: List<WorkoutEntity>,
        goalSteps: Int,
        today: LocalDate,
        useKm: Boolean,
    ): String {
        val todayEpoch = today.toEpochDay()
        val byDay = days.associate { it.epochDay to it.steps }
        fun total(fromOffset: Long, toOffset: Long): Long =
            (fromOffset..toOffset).sumOf { byDay[todayEpoch - it] ?: 0L }

        val daily = JSONArray()
        for (offset in 27L downTo 0L) {
            val date = today.minusDays(offset)
            daily.put(
                JSONObject()
                    .put("date", date.toString())
                    .put("steps", byDay[date.toEpochDay()] ?: 0L),
            )
        }
        val weekdayMeans = JSONObject()
        for (weekday in 1..7) {
            val values = (0L..55L).mapNotNull { offset ->
                val date = today.minusDays(offset)
                if (date.dayOfWeek.value == weekday) byDay[date.toEpochDay()] else null
            }
            if (values.isNotEmpty()) weekdayMeans.put(weekday.toString(), values.average())
        }
        val recentWorkouts = workouts
            .filter { it.distanceMeters >= 500.0 && it.durationSeconds > 0 }
            .sortedByDescending { it.startedAtMillis }
            .take(10)
        val paceWorkouts = JSONArray()
        recentWorkouts.forEach { workout ->
            val km = workout.distanceMeters / 1000.0
            paceWorkouts.put(
                JSONObject()
                    .put("distanceKm", km)
                    .put("durationSeconds", workout.durationSeconds)
                    .put("avgPaceSecondsPerKm", workout.durationSeconds / km)
                    .put("mode", workout.mode),
            )
        }

        val root = JSONObject()
        root.put("goalSteps", goalSteps)
        root.put("useKm", useKm)
        root.put("last28Days", daily)
        root.put("avgStepsLast28", total(0, 27) / 28.0)
        root.put("avgStepsPrev28", total(28, 55) / 28.0)
        root.put("weekdayMeans", weekdayMeans)
        root.put("recentWorkouts", paceWorkouts)
        root.put("workoutCount90d", workouts.count {
            it.startedAtMillis >= today.minusDays(90).toEpochDay() * 86_400_000L
        })
        return root.toString()
    }

    fun payloadHash(payloadJson: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(payloadJson.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /**
     * Grounding check: every sizeable number in the reply must exist in
     * the payload (after normalizing thousand separators and decimals).
     * Numbers like years inside dates are in the payload too, so they pass.
     * Returns false on any invented figure >= 100.
     */
    fun numbersGrounded(reply: String, payloadJson: String): Boolean {
        fun normalizedNumbers(text: String): Set<String> =
            Regex("""\d[\d.,]*""").findAll(text).map { match ->
                match.value.replace(".", "").replace(",", ".").trimEnd('.')
                    .trimStart('0').ifBlank { "0" }
            }.toSet()
        val allowed = normalizedNumbers(payloadJson)
        val replyNumbers = normalizedNumbers(reply)
        return replyNumbers.all { number ->
            val digits = number.replace(".", "").length
            number.toDoubleOrNull()?.let { value ->
                value < 100.0 || digits <= 3 || number in allowed ||
                    allowed.any { allowedNumber ->
                        kotlin.math.abs((allowedNumber.toDoubleOrNull() ?: -1.0) - value) < 0.6
                    }
            } ?: true
        }
    }

    suspend fun generate(
        provider: Provider,
        model: String,
        apiKey: String,
        payloadJson: String,
    ): String = withContext(Dispatchers.IO) {
        requestChatCompletion(provider, model, apiKey, payloadJson, maxTokens = 350)
    }

    /**
     * Lists models the key can access (GET {base}/models, verified
     * against official docs for all three providers; Gemini's OpenAI
     * compatibility layer returns the same data[].id shape).
     */
    suspend fun fetchModels(provider: Provider, apiKey: String): List<String> =
        withContext(Dispatchers.IO) {
            val baseUrl = provider.baseUrl.trimEnd('/')
            val connection = (URL("$baseUrl/models").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                // SEC-10: never follow redirects with the bearer key attached.
                // A 3xx response falls into the status error path below.
                instanceFollowRedirects = false
                if (apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
            }
            val status = connection.responseCode
            val responseText = (if (status in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            })?.bufferedReader()?.use { it.readText() } ?: ""
            if (status !in 200..299) {
                val friendly = when (status) {
                    401, 403 -> "Key looks invalid"
                    404 -> "This provider has no model list"
                    else -> "Could not fetch model list (HTTP $status)"
                }
                throw AiException(status, friendly)
            }
            val root = JSONObject(responseText)
            val ids = mutableListOf<String>()
            val dataArray = root.optJSONArray("data")
            if (dataArray != null) {
                for (i in 0 until dataArray.length()) {
                    // Gemini lists ids with a "models/" prefix; the chat
                    // endpoint expects the bare model name (device finding
                    // DT-17: prefixed names and stale defaults 404).
                    dataArray.optJSONObject(i)?.optString("id")
                        ?.removePrefix("models/")?.takeIf { it.isNotBlank() }
                        ?.let(ids::add)
                }
            } else {
                val modelsArray = root.optJSONArray("models")
                if (modelsArray != null) {
                    for (i in 0 until modelsArray.length()) {
                        val obj = modelsArray.optJSONObject(i) ?: continue
                        val raw = obj.optString("id").ifBlank { obj.optString("name") }
                        raw.removePrefix("models/").takeIf { it.isNotBlank() }?.let(ids::add)
                    }
                }
            }
            ids.distinct()
        }

    suspend fun testConnection(
        provider: Provider,
        model: String,
        apiKey: String,
    ): Unit = withContext(Dispatchers.IO) {
        // Reasoning-style models burn tokens before emitting content;
        // maxTokens=1 produced empty replies and timeouts on device
        // (DT-17). A test ping gets a normal small budget instead.
        requestChatCompletion(provider, model, apiKey, "{}", maxTokens = 256)
        Unit
    }

    private fun requestChatCompletion(
        provider: Provider,
        model: String,
        apiKey: String,
        payloadJson: String,
        maxTokens: Int,
    ): String {
        val baseUrl = provider.baseUrl.trimEnd('/')
        val connection = (URL("$baseUrl/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            // Chat generation on reasoning models can exceed 20s to first
            // token; the models list endpoint answers in seconds, so a
            // 45s read cap keeps BYOK usable without hanging forever.
            readTimeout = 45_000
            // SEC-10: never follow redirects with the bearer key attached.
            instanceFollowRedirects = false
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
        }
        val systemPrompt = "You are a statistics commentator for a running app. " +
            "Use only the numbers in the JSON provided; do not invent numbers, dates, or causes. " +
            "If the data is insufficient, say so. Do not give medical advice. " +
            "Write in English, at most 4 sentences, plain text."
        val userPrompt = if (payloadJson == "{}") {
            "Connection test: reply with just \"ok\"."
        } else {
            "Interpret this data:\n$payloadJson"
        }
        val body = JSONObject()
            .put("model", model)
            .put("temperature", 0.3)
            .put("max_tokens", maxTokens)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userPrompt)),
            )
        OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(body.toString())
        }
        val status = connection.responseCode
        val responseText = (if (status in 200..299) {
            connection.inputStream
        } else {
            connection.errorStream
        })?.bufferedReader()?.use { it.readText() } ?: ""
        if (status !in 200..299) {
            val friendly = when (status) {
                401, 403 -> "Key looks invalid"
                400 -> "Model not found or not supported; check the model name in Settings"
                429 -> "Quota reached; wait a bit and try again"
                else -> "Provider error (HTTP $status)"
            }
            throw AiException(status, friendly)
        }
        val root = JSONObject(responseText)
        // Lenient parsing (DT-17): strict get* chains threw
        // "No value for content" on provider-shaped error/success
        // variants and surfaced as a raw JSON exception. Providers
        // differ (message.content vs legacy text vs reasoning-only),
        // so walk the shape defensively and fail with a friendly
        // AiException the Settings status line can show.
        val choice = root.optJSONArray("choices")?.optJSONObject(0)
        val content = choice?.optJSONObject("message")?.optString("content")?.trim()
            ?.ifBlank { null }
            ?: choice?.optString("text")?.trim()?.ifBlank { null }
            ?: choice?.optJSONObject("message")?.optString("reasoning_content")?.trim()
                ?.ifBlank { null }
        if (content.isNullOrBlank()) {
            throw AiException(status, "Provider returned an unexpected response; pick a current model name in Settings and try again")
        }
        return content
    }
}
