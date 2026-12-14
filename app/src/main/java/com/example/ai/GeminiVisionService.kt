package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.domain.BoundingBox2D
import com.example.domain.RecognizedObject
import com.example.domain.VisionAnalysisResult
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiVisionService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val LIVE_SCAN_TIMEOUT_MS = 18_000L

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

class GeminiVisionService {

    private val visionSchema = Schema.obj(
        properties = mapOf(
            "sceneCaption" to Schema.string(
                description = "A concise 4 to 10 word overview of what the camera sees"
            ),
            "objects" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(
                            description = "Specific name of the recognized object (e.g., Ceramic Mug, Mechanical Keyboard, Monstera Plant)"
                        ),
                        "category" to Schema.string(
                            description = "Category such as Electronics, Kitchenware, Plant, Furniture, Book, Apparel, Tool, Food, Accessory, or Other"
                        ),
                        "confidence" to Schema.integer(
                            description = "Recognition confidence integer from 0 to 100"
                        ),
                        "summary" to Schema.string(
                            description = "Concise 1-2 sentence description of the object and visible details"
                        ),
                        "attributes" to Schema.array(
                            items = Schema.string(),
                            description = "2 to 4 short tags describing color, material, or key visual traits"
                        ),
                        "box2d" to Schema.array(
                            items = Schema.integer(),
                            description = "Bounding box [ymin, xmin, ymax, xmax] normalized from 0 to 1000"
                        )
                    ),
                    optionalProperties = listOf("box2d")
                ),
                description = "Up to 5 distinct prominent objects detected in the image, ordered from most prominent to least"
            )
        )
    )

    private fun structuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = visionSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun textConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryVisionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = structuredConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackVisionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = structuredConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryQaModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = textConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackQaModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = textConfig(ThinkingLevel.MINIMAL)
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
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun recognizeObjects(
        bitmap: Bitmap,
        isLiveAutoScan: Boolean
    ): VisionAnalysisResult {
        val scaledBitmap = withContext(Dispatchers.Default) {
            downscaleBitmap(bitmap, maxDim = if (isLiveAutoScan) 640 else 896)
        }

        try {
            val promptText = if (isLiveAutoScan) {
                "Identify the primary visible real-world objects in this live camera frame. " +
                    "Return accurate bounding boxes [ymin, xmin, ymax, xmax] scaled 0..1000, specific object names, confidence, concise summaries, and 2-3 visual tags. " +
                    "If the image is completely blank, pitch black, or shows no identifiable object, return an empty objects list."
            } else {
                "Carefully inspect this image and recognize up to 5 distinct objects visible in the scene, ordered by prominence. " +
                    "Provide specific object names, accurate [ymin, xmin, ymax, xmax] bounding boxes scaled 0..1000, confidence scores, helpful 1-2 sentence descriptions, and 2-4 visual attributes."
            }

            val prompt = content {
                image(scaledBitmap)
                text(promptText)
            }

            val jsonString = if (isLiveAutoScan) {
                withTimeout(LIVE_SCAN_TIMEOUT_MS) {
                    val buffer = StringBuilder()
                    fallbackVisionModel.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }
            } else {
                runWithFallback(
                    primary = primaryVisionModel,
                    fallback = fallbackVisionModel
                ) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }
            }

            if (jsonString.isBlank()) {
                throw IllegalStateException("Vision model returned an empty response.")
            }

            return parseVisionResult(jsonString)
        } finally {
            if (scaledBitmap !== bitmap) {
                scaledBitmap.recycle()
            }
        }
    }

    fun askFollowUpStream(
        bitmap: Bitmap?,
        recognizedObject: RecognizedObject,
        question: String
    ): Flow<String> = flow {
        val scaledBitmap = bitmap?.let {
            withContext(Dispatchers.Default) { downscaleBitmap(it, maxDim = 640) }
        }

        try {
            val prompt = content {
                if (scaledBitmap != null) {
                    image(scaledBitmap)
                }
                text(
                    "The user scanned an object identified as \"${recognizedObject.name}\" " +
                        "(category: ${recognizedObject.category}; details: ${recognizedObject.summary}). " +
                        "Answer their question concisely and helpfully in 2-4 sentences: $question"
                )
            }

            // Stream from primary; if primary fails transiently before emitting, fall back seamlessly.
            var emittedAny = false
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    val buffer = StringBuilder()
                    primaryQaModel.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            emittedAny = true
                            buffer.append(delta)
                            emit(buffer.toString())
                        }
                    }
                    if (!emittedAny) {
                        throw IllegalStateException("Primary model returned no text.")
                    }
                }
            } catch (e: TimeoutCancellationException) {
                if (emittedAny) throw e
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary Q&A timed out; falling back", e)
                streamFallbackQa(prompt) { emit(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (emittedAny || !isTransientAiFailure(e)) {
                    throw e
                }
                Log.w(TAG, "Primary Q&A hit transient error; falling back", e)
                streamFallbackQa(prompt) { emit(it) }
            }
        } finally {
            if (scaledBitmap != null && scaledBitmap !== bitmap) {
                scaledBitmap.recycle()
            }
        }
    }

    private suspend fun streamFallbackQa(
        prompt: com.google.firebase.ai.type.Content,
        onPartial: suspend (String) -> Unit
    ) {
        withTimeout(FALLBACK_TIMEOUT_MS) {
            val buffer = StringBuilder()
            fallbackQaModel.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartial(buffer.toString())
                }
            }
            if (buffer.isBlank()) {
                throw IllegalStateException("Fallback model returned an empty answer.")
            }
        }
    }

    private fun parseVisionResult(jsonString: String): VisionAnalysisResult {
        val root = JSONObject(jsonString)
        val caption = root.optString("sceneCaption", "Scene analyzed")
        val objectsArray = root.optJSONArray("objects")
        val list = mutableListOf<RecognizedObject>()

        if (objectsArray != null) {
            for (i in 0 until objectsArray.length()) {
                val item = objectsArray.optJSONObject(i) ?: continue
                val name = item.optString("name", "").trim()
                if (name.isEmpty()) continue

                val category = item.optString("category", "Object").trim().ifEmpty { "Object" }
                val confidence = item.optInt("confidence", 80).coerceIn(0, 100)
                val summary = item.optString("summary", "").trim()

                val attrsArray = item.optJSONArray("attributes")
                val attrs = buildList {
                    if (attrsArray != null) {
                        for (j in 0 until attrsArray.length()) {
                            val tag = attrsArray.optString(j, "").trim()
                            if (tag.isNotEmpty()) add(tag)
                        }
                    }
                }

                val boxArray = item.optJSONArray("box2d")
                val box = if (boxArray != null && boxArray.length() == 4) {
                    val yMin = (boxArray.optDouble(0, 0.0) / 1000.0).toFloat().coerceIn(0f, 1f)
                    val xMin = (boxArray.optDouble(1, 0.0) / 1000.0).toFloat().coerceIn(0f, 1f)
                    val yMax = (boxArray.optDouble(2, 1000.0) / 1000.0).toFloat().coerceIn(0f, 1f)
                    val xMax = (boxArray.optDouble(3, 1000.0) / 1000.0).toFloat().coerceIn(0f, 1f)
                    if (yMax > yMin + 0.02f && xMax > xMin + 0.02f) {
                        BoundingBox2D(yMin, xMin, yMax, xMax)
                    } else null
                } else null

                list.add(
                    RecognizedObject(
                        id = "${i}_$name",
                        name = name,
                        category = category,
                        confidence = confidence,
                        summary = summary,
                        attributes = attrs,
                        box = box
                    )
                )
            }
        }

        return VisionAnalysisResult(
            sceneCaption = caption,
            objects = list
        )
    }

    private fun downscaleBitmap(source: Bitmap, maxDim: Int): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= maxDim && height <= maxDim) return source
        val scale = minOf(maxDim.toFloat() / width, maxDim.toFloat() / height)
        val targetW = (width * scale).toInt().coerceAtLeast(1)
        val targetH = (height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }
}
