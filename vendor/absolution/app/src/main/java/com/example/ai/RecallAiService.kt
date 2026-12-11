package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.example.model.AiOrganizedResult
import com.example.model.AssistantMessage
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.YouTubeUtils
import com.example.util.ReminderPreset
import com.example.util.TimeUtils
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.channels.Channel
import com.example.ai.magin.MaginCore
import com.example.ai.magin.MaginMemoryCore
import com.example.ai.magin.MaginX
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale

private const val TAG = "RecallAiService"
private const val GEMINI_MODEL = "gemini-3.8-flash"
private const val AI_TIMEOUT_MS = 60_000L


/**
 * AI Engine for Absolute Magin powered by NVIDIA NIM (`https://integrate.api.nvidia.com/v1`)
 * with automatic available-model switching, Firebase AI Logic fallback, and instant
 * local recall fallback so model failures never surface errors to the user.
 */
class RecallAiService(
    private val enableCloudAi: Boolean = true,
    private val nvidiaClient: NvidiaNimClient = NvidiaNimClient()
) {
    private val _activeModelLabel = MutableStateFlow(
        "MAGIN-X • auto core"
    )
    val activeModelLabel: StateFlow<String> = _activeModelLabel.asStateFlow()

    private val organizeModel by lazy {
        val organizeSchema = Schema.obj(
            properties = mapOf(
                "title" to Schema.string(description = "Concise 3 to 9 word title summarizing the memory."),
                "category" to Schema.enumeration(
                    values = listOf("PHOTOS", "WRITINGS", "REMINDERS", "IDEAS", "YOUTUBE", "PERSONAL"),
                    description = "Best matching category."
                ),
                "actionableTask" to Schema.boolean(description = "True if the note contains a task, reminder, or to-do."),
                "tags" to Schema.array(
                    items = Schema.string(),
                    description = "2 to 4 lowercase 1-word topic tags without #."
                ),
                "aiNote" to Schema.string(description = "One genuinely helpful 1-2 sentence insight, tip, or concise summary.")
            )
        )
        Firebase.ai.generativeModel(
            modelName = GEMINI_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = organizeSchema
            }
        )
    }

    private fun isFirebaseReady(): Boolean =
        runCatching { FirebaseApp.getInstance() }.isSuccess

    suspend fun organizeMemory(
        rawText: String,
        hasPhoto: Boolean = false,
        youtubeUrl: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<AiOrganizedResult> = withContext(Dispatchers.Default) {
        val trimmed = rawText.trim()
        val localBaseline = inferLocally(
            rawText = trimmed,
            hasPhoto = hasPhoto,
            youtubeUrl = youtubeUrl,
            nowMillis = nowMillis
        )
        if (!enableCloudAi || trimmed.isBlank()) {
            return@withContext Result.success(localBaseline)
        }

        val prompt = buildString {
            appendLine("Classify and organize this user memory entry cleanly:")
            appendLine("Text: \"$trimmed\"")
            if (hasPhoto) appendLine("Attachment: Image/video attached.")
            if (!youtubeUrl.isNullOrBlank()) appendLine("YouTube URL: $youtubeUrl")
        }

        // 1. Try NVIDIA NIM first when configured (automatically switches models on errors)
        if (nvidiaClient.hasConfiguredKey()) {
            val nvidiaSystem = """
                Return ONLY a valid JSON object (no markdown fences) with keys:
                - "title": concise 3 to 9 word string
                - "category": one of ["PHOTOS", "WRITINGS", "REMINDERS", "IDEAS", "YOUTUBE", "PERSONAL"]
                - "actionableTask": boolean
                - "tags": array of 2 to 4 lowercase 1-word strings without #
                - "aiNote": helpful 1 to 2 sentence insight or tip
            """.trimIndent()
            val nvidiaResult = nvidiaClient.completeJson(nvidiaSystem, prompt)
            if (nvidiaResult != null) {
                val parsed = parseOrganizedJson(nvidiaResult.content, localBaseline, youtubeUrl)
                if (parsed != null) {
                    _activeModelLabel.value = "NVIDIA • ${NvidiaNimClient.formatModelLabel(nvidiaResult.modelId)}"
                    return@withContext Result.success(parsed)
                }
            }
        }

        // 2. Fall back to Firebase AI Logic if ready, otherwise return local baseline cleanly
        if (!isFirebaseReady()) {
            return@withContext Result.success(localBaseline)
        }

        try {
            val response = withTimeout(AI_TIMEOUT_MS) {
                organizeModel.generateContent(prompt)
            }
            val jsonText = response.text?.trim()
            if (jsonText.isNullOrBlank()) {
                return@withContext Result.success(localBaseline)
            }
            val parsed = parseOrganizedJson(jsonText, localBaseline, youtubeUrl)
            Result.success(parsed ?: localBaseline)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloud organizeMemory failed, falling back to local baseline", e)
            Result.success(localBaseline)
        }
    }

    private fun parseOrganizedJson(
        rawJsonText: String,
        localBaseline: AiOrganizedResult,
        youtubeUrl: String?
    ): AiOrganizedResult? {
        return runCatching {
            val cleaned = rawJsonText.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val startIdx = cleaned.indexOf('{')
            val endIdx = cleaned.lastIndexOf('}')
            val jsonSlice = if (startIdx >= 0 && endIdx > startIdx) {
                cleaned.substring(startIdx, endIdx + 1)
            } else {
                cleaned
            }
            val json = JSONObject(jsonSlice)
            val parsedTitle = json.optString("title").trim().ifBlank { localBaseline.title }
            val parsedCategory = MemoryCategory.fromRaw(json.optString("category"))
            val parsedActionable = json.optBoolean("actionableTask", localBaseline.actionableTask)
            val tagsArray = json.optJSONArray("tags")
            val parsedTags = buildList {
                if (tagsArray != null) {
                    for (i in 0 until tagsArray.length()) {
                        val t = tagsArray.optString(i).trim().lowercase(Locale.US).replace("#", "")
                        if (t.isNotBlank()) add(t)
                    }
                }
            }.distinct().take(4).ifEmpty { localBaseline.tags }
            val parsedNote = json.optString("aiNote").trim().ifBlank { localBaseline.aiNote }

            localBaseline.copy(
                title = parsedTitle.take(80),
                category = if (!youtubeUrl.isNullOrBlank()) MemoryCategory.YOUTUBE else parsedCategory,
                actionableTask = parsedActionable || localBaseline.suggestedReminderMillis != null,
                tags = parsedTags,
                aiNote = parsedNote
            )
        }.getOrNull()
    }

    suspend fun generateBriefingText(
        memories: List<MemoryItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<String> = withContext(Dispatchers.Default) {
        if (memories.isEmpty()) {
            return@withContext Result.success(
                "Your vault is clean and ready. Save a photo, note, or YouTube clip in the Plus tab, and set a self-reminder anytime."
            )
        }

        val overdue = memories.filter { it.isOverdue(nowMillis) }
        val upcoming = memories.filter { it.isUpcoming(nowMillis) }.sortedBy { it.reminderAtMillis }
        val photoCount = memories.count { !it.photoUri.isNullOrBlank() || it.categoryEnum == MemoryCategory.PHOTOS }

        val summary = when {
            overdue.isNotEmpty() -> {
                val first = overdue.first()
                "${overdue.size} self-reminder${if (overdue.size > 1) "s" else ""} waiting: \"${first.title}\". Tap to review or reschedule."
            }
            upcoming.isNotEmpty() -> {
                val next = upcoming.first()
                val rel = TimeUtils.formatReminderRelative(next.reminderAtMillis!!, nowMillis)
                "Next self-reminder $rel: \"${next.title}\". You have ${memories.size} saved memories ($photoCount photos)."
            }
            else -> {
                "${memories.size} saved memor${if (memories.size == 1) "y" else "ies"} ($photoCount photo${if (photoCount == 1) "" else "s"}) organized. Tap Ask AI anytime for Gemini recall."
            }
        }
        Result.success(summary)
    }

    /**
     * MAGIN-X streaming assistant grounded in the user's memories, MAGIN memory core and optional image.
     * Online: NVIDIA (verified model) ⟂ Kilo ⟂ LLM7 ⟂ Pollinations race. Offline: Gemini Nano → Transformers.js → local.
     */
    fun streamAssistantSmart(
        question: String,
        memories: List<MemoryItem>,
        recentHistory: List<AssistantMessage>,
        attachedImageUri: String? = null,
        context: Context? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): Flow<AssistantStreamChunk> = channelFlow {
        if (!enableCloudAi) {
            _activeModelLabel.value = "Local Recall AI"
            val local = buildLocalAssistantResponse(
                question = question,
                memories = memories,
                nowMillis = nowMillis,
                recentHistory = recentHistory
            )
            send(AssistantStreamChunk(partialText = local, isFinal = true, imageThumbnails = emptyList()))
            return@channelFlow
        }

        val lowerQ = question.lowercase(Locale.US)
        val isExplicitReminderListQuery = containsAny(
            lowerQ,
            listOf("my reminders", "active reminders", "overdue", "due reminders", "list reminders", "show reminders")
        ) || lowerQ.trim() in setOf("reminders", "reminder", "due", "overdue")
        val isMemorySearchQuery = containsAny(lowerQ, listOf("search my memories", "search memories", "my memories", "search memory", "what did i save", "saved memories"))

        if (isExplicitReminderListQuery) {
            val overdue = memories.filter { it.isOverdue(nowMillis) }
            val upcoming = memories.filter { it.isUpcoming(nowMillis) }.sortedBy { it.reminderAtMillis }
            val answer = if (overdue.isEmpty() && upcoming.isEmpty()) {
                "You currently have 0 active self-reminders in your vault. Tell me what you'd like to remember and a time (for example, \"7:30 pm\"), and I'll schedule it automatically!"
            } else {
                buildString {
                    appendLine("Here are your active self-reminders:")
                    overdue.forEach {
                        appendLine("• [Needs Recall] ${it.title} (${TimeUtils.formatReminderRelative(it.reminderAtMillis!!, nowMillis)})")
                    }
                    upcoming.forEach {
                        appendLine("• ${it.title} — ${TimeUtils.formatReminderRelative(it.reminderAtMillis!!, nowMillis)}")
                    }
                }.trim()
            }
            send(AssistantStreamChunk(partialText = answer, isFinal = true, imageThumbnails = emptyList()))
            return@channelFlow
        }

        val memoryMatches = searchMemoriesLocally(question, memories).take(6)
        if (isMemorySearchQuery && memoryMatches.isEmpty()) {
            val emptyMsg = if (memories.isEmpty()) {
                "Your vault is currently empty (0 saved memories). Tap the Plus tab anytime to capture notes, photos, or YouTube clips—or tell me an idea and a time to save it automatically."
            } else {
                "I didn't find an exact match for \"${question.trim()}\" in your ${memories.size} saved memories yet. Want me to save a new memory or set a time for this?"
            }
            send(AssistantStreamChunk(partialText = emptyMsg, isFinal = true, imageThumbnails = emptyList()))
            return@channelFlow
        }

        val overdue = memories.filter { it.isOverdue(nowMillis) }.take(4)
        val upcoming = memories.filter { it.isUpcoming(nowMillis) }.sortedBy { it.reminderAtMillis }.take(4)

        val memoryContext = buildString {
            if (overdue.isNotEmpty() || upcoming.isNotEmpty()) {
                appendLine("User Active Reminders:")
                overdue.forEach {
                    appendLine("- [OVERDUE] ${it.title} (${TimeUtils.formatReminderRelative(it.reminderAtMillis!!, nowMillis)})")
                }
                upcoming.forEach {
                    appendLine("- ${it.title} (${TimeUtils.formatReminderRelative(it.reminderAtMillis!!, nowMillis)})")
                }
            }
            if (memoryMatches.isNotEmpty()) {
                appendLine("Matching Saved Memories:")
                memoryMatches.forEach { (item, reason) ->
                    appendLine("- [${item.categoryEnum.displayName}] \"${item.title}\" ($reason): ${item.content.take(180)}")
                }
            } else if (memories.isNotEmpty()) {
                appendLine("Recent Saved Memories (${memories.size} total):")
                memories.take(5).forEach { item ->
                    appendLine("- [${item.categoryEnum.displayName}] \"${item.title}\": ${item.content.take(120)}")
                }
            } else {
                appendLine("User Vault: Currently empty (0 saved memories).")
            }
        }

        // Eyes: images, GIFs (frame strip) and videos (key frames) all become one JPEG for vision models.
        val visual = if (!attachedImageUri.isNullOrBlank() && context != null) {
            com.example.ai.magin.MaginVision.load(context, attachedImageUri)
        } else null
        val attachedBitmap = if (visual == null && !attachedImageUri.isNullOrBlank() && context != null) {
            withContext(Dispatchers.IO) { decodeScaledBitmap(context, attachedImageUri) }
        } else {
            null
        }
        val hasVisual = visual != null || attachedBitmap != null

        val userPromptText = buildString {
            appendLine("[Vault Context]")
            appendLine(memoryContext.trim())
            appendLine()
            visual?.let { appendLine(); appendLine(it.promptHint()) }
            appendLine("[User Question]")
            append(question.trim().ifBlank { "What do you think of this?" })
        }

        // ── Routing: MAGIN-X picks the brain by connectivity (online chain → offline cores → local) ──
        val route = AiTaskRouter.classify(question, hasImage = hasVisual)
        Log.d(TAG, "MAGIN-X route=${route.complexity} score=${route.score} reasons=${route.reasons}")
        MaginMemoryCore.learnFrom(question)

        if (route.complexity == AiComplexity.SIMPLE && !hasVisual) {
            // Instant, exact on-device answers (time/date, quick maths…) need no model at all.
            val instant = AiTaskRouter.quickLocalAnswer(
                question = question,
                nowMillis = nowMillis,
                memoryCount = memories.size,
                reminderCount = overdue.size + upcoming.size
            )
            if (instant != null && memoryMatches.isEmpty() && !AiTaskRouter.isGenericLocalAnswer(instant) && isFactualInstant(lowerQ)) {
                MaginX.recordLocalFallback()
                _activeModelLabel.value = "${MaginCore.LOCAL.tag} • instant"
                send(AssistantStreamChunk(partialText = instant, isFinal = true, imageThumbnails = emptyList()))
                return@channelFlow
            }
        }

        val history = recentHistory.takeLast(10).filter { it.text.isNotBlank() }.map { it.isUser to it.text }
        val messages = MaginX.buildChat(history, userPromptText)
        val imageBase64 = visual?.base64Jpeg ?: attachedBitmap?.let { NvidiaNimClient.encodeBitmapToBase64Jpeg(it) }
        var streamed = false
        // Memory-tab assistant: a short, deliberate "thinking beat" (user request — it should feel
        // like it considers your vault for a moment instead of blurting instantly).
        val thinkStartedAt = System.currentTimeMillis()
        val thinkBeatMs = 650L + kotlin.random.Random.nextLong(0L, 350L)
        val reply = MaginX.askMaginAI(
            messages = messages,
            temperature = 0.9,
            maxTokens = null, // tier decides: FAST 450 · DEEP 1600 · VISION 700
            tier = when {
                hasVisual -> com.example.ai.magin.MaginTier.VISION
                route.complexity == AiComplexity.COMPLEX -> com.example.ai.magin.MaginTier.DEEP
                else -> MaginX.chooseTier(question, hasImage = false)
            },
            imageBase64Jpeg = imageBase64,
            onPartial = { partial ->
                if (partial.isNotBlank() && System.currentTimeMillis() - thinkStartedAt >= thinkBeatMs) {
                    streamed = true
                    trySend(AssistantStreamChunk(partialText = partial, isFinal = false, imageThumbnails = emptyList()))
                }
            }
        )

        if (reply != null && reply.text.isNotBlank()) {
            val waited = System.currentTimeMillis() - thinkStartedAt
            if (waited < thinkBeatMs) kotlinx.coroutines.delay(thinkBeatMs - waited)
            _activeModelLabel.value = "${reply.core.tag} • ${reply.engine}"
            if (!streamed) typeOut(reply.text)
            send(AssistantStreamChunk(partialText = reply.text, isFinal = true, imageThumbnails = collectRelevantImages(question, memories)))
            return@channelFlow
        }

        // Silent Local Recall Fallback (never throws an error banner at the user)
        MaginX.recordLocalFallback()
        _activeModelLabel.value = "${MaginCore.LOCAL.tag} • Local Recall"
        val localFallback = buildLocalAssistantResponse(
            question = question,
            memories = memories,
            nowMillis = nowMillis,
            recentHistory = recentHistory
        )
        send(
            AssistantStreamChunk(
                partialText = localFallback,
                isFinal = true,
                imageThumbnails = collectRelevantImages(question, memories)
            )
        )
    }.buffer(Channel.CONFLATED).flowOn(Dispatchers.IO)

    /** Questions the instant engine answers exactly (no persona needed). */
    private fun isFactualInstant(lowerQ: String): Boolean =
        containsAny(lowerQ, listOf("what time", "time is it", "what's the time", "what day", "today's date", "what date", "date today")) ||
            Regex("^[\\d\\s+\\-*/x().=?]+$").matches(lowerQ.removePrefix("what is").removePrefix("calculate").trim())

    /** Non-streaming cores: reveal the answer progressively so it still "types" in the bubble. */
    private suspend fun kotlinx.coroutines.channels.ProducerScope<AssistantStreamChunk>.typeOut(text: String) {
        val words = text.split(" ")
        if (words.size <= 6) return
        val step = (words.size / 40).coerceAtLeast(2)
        val sb = StringBuilder()
        var i = 0
        while (i < words.size) {
            val end = minOf(i + step, words.size)
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(words.subList(i, end).joinToString(" "))
            send(AssistantStreamChunk(partialText = sb.toString(), isFinal = false, imageThumbnails = emptyList()))
            delay(28L)
            i = end
        }
    }

    fun askAssistantStream(
        question: String,
        memories: List<MemoryItem>,
        recentHistory: List<AssistantMessage>,
        nowMillis: Long = System.currentTimeMillis()
    ): Flow<String> = flow {
        val answer = buildLocalAssistantResponse(
            question = question,
            memories = memories,
            nowMillis = nowMillis,
            recentHistory = recentHistory
        )
        val words = answer.split(" ")
        if (words.size <= 16) {
            emit(answer)
            return@flow
        }
        val builder = StringBuilder()
        val chunkSize = 8
        for (i in words.indices step chunkSize) {
            val end = minOf(i + chunkSize, words.size)
            if (builder.isNotEmpty()) builder.append(' ')
            builder.append(words.subList(i, end).joinToString(" "))
            emit(builder.toString())
            if (end < words.size) delay(16L)
        }
    }.flowOn(Dispatchers.Default)

    private fun collectRelevantImages(question: String, memories: List<MemoryItem>): List<String> {
        val lowerQ = question.lowercase(Locale.US)
        if (containsAny(lowerQ, listOf("remind", "reminder", "overdue", "due", "schedule", "search my memories", "my memories", "what did i save"))) {
            return emptyList()
        }
        val wantsImages = containsAny(
            lowerQ,
            listOf("image", "images", "photo", "photos", "picture", "pictures", "bring", "show me", "look like", "visual")
        )
        if (!wantsImages) return emptyList()

        val savedPhotoMatches = memories.filter { !it.photoUri.isNullOrBlank() }
            .filter { mem ->
                val tokens = tokenize(lowerQ).filterNot {
                    it in setOf("image", "images", "photo", "photos", "picture", "pictures", "bring", "show", "find", "get")
                }
                tokens.isEmpty() || tokens.any { tok ->
                    mem.title.lowercase(Locale.US).contains(tok) || mem.content.lowercase(Locale.US).contains(tok)
                }
            }
            .mapNotNull { it.photoUri }
            .take(3)

        val webImages = fetchLiveWebImages(question)
        return (savedPhotoMatches + webImages).distinct().take(4)
    }

    private fun decodeScaledBitmap(context: Context, uriString: String, maxDim: Int = 1024): Bitmap? {
        return try {
            val uri = Uri.parse(uriString)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val input: InputStream? = context.contentResolver.openInputStream(uri)
            input?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (e: Exception) {
            Log.w(TAG, "Could not decode attached image for multimodal Gemini", e)
            null
        }
    }

    private fun fetchLiveWebImages(question: String): List<String> {
        val cleaned = question.trim()
            .replace(Regex("^(show me|bring|find|get|search|google)?\\s*(images?|photos?|pictures?)\\s*(of|for|about)?\\s*", RegexOption.IGNORE_CASE), "")
            .trim('?', '.', '!', ' ')
        if (cleaned.isBlank()) return emptyList()

        return try {
            val encoded = URLEncoder.encode(cleaned, "UTF-8")
            val url = URL(
                "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$encoded&gsrlimit=4&prop=pageimages&pithumbsize=600&format=json"
            )
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 2500
                setRequestProperty("User-Agent", "AbsoluteMaginAndroid/1.0")
            }
            if (conn.responseCode != 200) return emptyList()
            val root = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
            val out = mutableListOf<String>()
            val keys = pages.keys()
            while (keys.hasNext()) {
                val obj = pages.optJSONObject(keys.next())
                val src = obj?.optJSONObject("thumbnail")?.optString("source")
                if (!src.isNullOrBlank()) out.add(src)
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private val STOP_WORDS = setOf(
            "the", "a", "an", "and", "or", "but", "in", "on", "at", "to", "for", "of", "with",
            "is", "are", "was", "were", "be", "been", "being", "have", "has", "had", "do", "does",
            "did", "will", "would", "could", "should", "can", "may", "might", "my", "me", "i",
            "you", "your", "we", "our", "they", "it", "this", "that", "these", "those", "what",
            "when", "where", "how", "why", "about", "from", "save", "saved", "remember", "note"
        )

        fun generateTrendingSuggestions(memories: List<MemoryItem>): List<com.example.model.TrendingSuggestion> {
            val base = mutableListOf(
                com.example.model.TrendingSuggestion(
                    id = "trend_tomato",
                    badge = "AI Culinary Discovery",
                    title = "Roasted Heirloom Tomato & Garlic Oil",
                    body = "Slow-roast halved tomatoes at 400°F with smashed garlic, sea salt, and basil—save the note with a dinner recall.",
                    suggestedTag = "cooking",
                    suggestedCategory = MemoryCategory.IDEAS,
                    imageQuery = "roasted heirloom tomato garlic oil"
                ),
                com.example.model.TrendingSuggestion(
                    id = "trend_visual",
                    badge = "Visual Reference",
                    title = "Capture A Golden-Hour Snapshot",
                    body = "Attach a gallery photo with who, where, and why it stood out so Magin AI indexes it for instant recall.",
                    suggestedTag = "photography",
                    suggestedCategory = MemoryCategory.PHOTOS,
                    imageQuery = "golden hour portrait lighting"
                ),
                com.example.model.TrendingSuggestion(
                    id = "trend_fact",
                    badge = "Spaced Recall Tip",
                    title = "Turn Highlights Into 48-Hour Recalls",
                    body = "Summarize 2 key facts from an article or YouTube channel in your own words and schedule a gentle recall.",
                    suggestedTag = "study",
                    suggestedCategory = MemoryCategory.WRITINGS,
                    imageQuery = "minimalist study desk flatlay"
                ),
                com.example.model.TrendingSuggestion(
                    id = "trend_yt",
                    badge = "YouTube Breakdown",
                    title = "Save Channel Tutorials & Timestamp Notes",
                    body = "Star any YouTube video or creator channel in the YouTube tab to archive techniques without losing them in watch history.",
                    suggestedTag = "youtube",
                    suggestedCategory = MemoryCategory.YOUTUBE,
                    imageQuery = "creative editing studio setup"
                ),
                com.example.model.TrendingSuggestion(
                    id = "trend_story",
                    badge = "Evening Journal",
                    title = "One Detail Worth Remembering Today",
                    body = "Jot down a quote, conversation, or unexpected inspiration before it fades—no templates, just your voice.",
                    suggestedTag = "journal",
                    suggestedCategory = MemoryCategory.PERSONAL,
                    imageQuery = "aesthetic dark neon cityscape"
                )
            )

            val hasCooking = memories.any { it.tags.contains("cooking") || it.content.contains("cook", ignoreCase = true) }
            val hasPhotos = memories.any { !it.photoUri.isNullOrBlank() || it.categoryEnum == MemoryCategory.PHOTOS }
            if (hasCooking && !hasPhotos) {
                return base
            }
            if (memories.size >= 2) {
                val recent = memories.first()
                base.add(
                    0,
                    com.example.model.TrendingSuggestion(
                        id = "trend_recall_recent",
                        badge = "Memory Echo",
                        title = "Revisit \"${recent.title.take(36)}\"",
                        body = "Add a fresh follow-up thought, visual reference from Google Images, or self-reminder based on your recent memory.",
                        suggestedTag = recent.tags.firstOrNull() ?: "memory",
                        suggestedCategory = recent.categoryEnum,
                        imageQuery = recent.title.take(40)
                    )
                )
            }
            return base
        }

        @VisibleForTesting
        internal fun inferLocally(
            rawText: String,
            hasPhoto: Boolean = false,
            youtubeUrl: String? = null,
            nowMillis: Long = System.currentTimeMillis()
        ): AiOrganizedResult {
            val lower = rawText.lowercase(Locale.US)
            val detectedUrl = youtubeUrl ?: YouTubeUtils.findFirstYouTubeUrl(rawText)
            val (reminderMillis, reminderLabel) = parseNaturalReminder(lower, nowMillis)

            val category = when {
                !detectedUrl.isNullOrBlank() -> MemoryCategory.YOUTUBE
                hasPhoto -> MemoryCategory.PHOTOS
                reminderMillis != null || lower.contains("remind") || lower.contains("remember to") ||
                    lower.contains("don't forget") || lower.contains("dont forget") -> MemoryCategory.REMINDERS
                containsAny(lower, listOf("idea", "brainstorm", "concept", "maybe", "dream", "recipe", "try making")) -> MemoryCategory.IDEAS
                rawText.length > 90 || containsAny(lower, listOf("journal", "essay", "story", "poem", "chapter", "write", "notes", "summary", "quote")) -> MemoryCategory.WRITINGS
                else -> MemoryCategory.PERSONAL
            }

            val title = buildCleanTitle(rawText, hasPhoto, !detectedUrl.isNullOrBlank())
            val tags = extractSmartTags(lower, hasPhoto, !detectedUrl.isNullOrBlank(), category)
            val aiNote = buildResearchAdvice(lower, hasPhoto, !detectedUrl.isNullOrBlank(), reminderLabel, category)

            return AiOrganizedResult(
                title = title,
                category = category,
                actionableTask = reminderMillis != null,
                tags = tags,
                subtasks = emptyList(),
                suggestedReminderMillis = reminderMillis,
                suggestedReminderLabel = reminderLabel,
                aiNote = aiNote
            )
        }

        @VisibleForTesting
        internal fun buildLocalAssistantResponse(
            question: String,
            memories: List<MemoryItem>,
            nowMillis: Long = System.currentTimeMillis(),
            recentHistory: List<AssistantMessage> = emptyList()
        ): String {
            val cleanQ = question.trim()
            val lowerQ = cleanQ.lowercase(Locale.US)
            val sb = StringBuilder()

            val explicitReminderAsk = containsAny(
                lowerQ,
                listOf("my reminders", "active reminders", "overdue", "due reminders", "list reminders", "show reminders")
            )
            val overdue = memories.filter { it.isOverdue(nowMillis) }
            val upcoming = memories.filter { it.isUpcoming(nowMillis) }.sortedBy { it.reminderAtMillis }

            if (explicitReminderAsk && overdue.isEmpty() && upcoming.isEmpty()) {
                return "You have 0 active self-reminders right now. Reply with an activity and time (like \"Dinner at 7:30 pm\") and I'll save it automatically!"
            }

            // Always prioritize saved memories first
            val scored = searchMemoriesLocally(cleanQ, memories).take(4)
            if (scored.isNotEmpty()) {
                sb.appendLine("From your saved memories:")
                scored.forEach { (item, _) ->
                    val tagStr = if (item.tags.isNotEmpty()) " #${item.tags.take(3).joinToString(" #")}" else ""
                    val preview = item.content.trim().take(72)
                    val detail = if (preview.isNotBlank() && !preview.equals(item.title, ignoreCase = true)) {
                        " — $preview"
                    } else ""
                    sb.appendLine("• ${item.title}$tagStr$detail")
                }
                sb.appendLine()
            }

            if ((explicitReminderAsk || containsAny(lowerQ, listOf("today", "schedule", "remind", "upcoming"))) &&
                (overdue.isNotEmpty() || upcoming.isNotEmpty())
            ) {
                sb.appendLine("Active self-reminders:")
                overdue.take(4).forEach { item ->
                    sb.appendLine("• [Needs Recall] ${item.title} (${TimeUtils.formatReminderRelative(item.reminderAtMillis!!, nowMillis)})")
                }
                upcoming.take(4).forEach { item ->
                    sb.appendLine("• ${item.title} — ${TimeUtils.formatReminderRelative(item.reminderAtMillis!!, nowMillis)}")
                }
                sb.appendLine()
            }

            val topicAdvice = buildResearchAdvice(
                lower = lowerQ,
                hasPhoto = false,
                hasYouTube = false,
                reminderLabel = null,
                category = MemoryCategory.IDEAS,
                forChat = true
            )
            if (topicAdvice.isNotBlank()) {
                sb.appendLine(topicAdvice)
            } else if (scored.isEmpty()) {
                sb.appendLine(
                    "Here are a few creative sparks for \"$cleanQ\":\n" +
                        "• Jot down your top 1-minute idea right now so you never lose the momentum.\n" +
                        "• Pair it with a quick visual reference or YouTube clip in the Plus tab.\n" +
                        "May I know at what time so I can remember it for you?"
                )
            }

            return sb.toString().trim()
        }

        fun parseConversationalTimeReply(
            question: String,
            recentHistory: List<AssistantMessage>,
            nowMillis: Long = System.currentTimeMillis()
        ): ConversationalAutoMemory? {
            val clean = question.trim()
            if (clean.isBlank()) return null
            val lower = clean.lowercase(Locale.US)

            val lastAi = recentHistory.lastOrNull { !it.isUser }
            val lastUser = recentHistory.lastOrNull { it.isUser }
            val aiPromptedTime = lastAi?.text?.let {
                val aiLower = it.lowercase(Locale.US)
                aiLower.contains("what time") || aiLower.contains("remember it for you") || aiLower.contains("schedule")
            } ?: false

            // Parse natural times, plus bare "at 7" or "7:30" when AI explicitly asked for a time
            var (reminderMillis, reminderLabel) = parseNaturalReminder(lower, nowMillis)
            if (reminderMillis == null && aiPromptedTime) {
                val bareClock = Regex("(?:at\\s*)?\\b(\\d{1,2})(?::(\\d{2}))?\\b").find(lower)
                if (bareClock != null) {
                    var hour = bareClock.groupValues[1].toIntOrNull()
                    val minute = bareClock.groupValues[2].toIntOrNull() ?: 0
                    if (hour != null && hour in 1..23 && minute in 0..59) {
                        val currentHour = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
                        if (hour in 1..11 && currentHour >= 12) {
                            hour += 12
                        }
                        val cal = Calendar.getInstance().apply {
                            timeInMillis = nowMillis
                            set(Calendar.HOUR_OF_DAY, hour)
                            set(Calendar.MINUTE, minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                            if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
                        }
                        reminderMillis = cal.timeInMillis
                        reminderLabel = TimeUtils.formatReminderRelative(cal.timeInMillis, nowMillis)
                    }
                }
            }

            if (reminderMillis == null) return null

            // Check that this actually looks like a reply setting a time (either short time reply or explicit reminder/activity + AI asked)
            val strippedTime = lower
                .replace(Regex("\\b(at|around|by|on|for|set|it|remind|me|please|today|tonight|tomorrow|am|pm)\\b"), " ")
                .replace(Regex("\\b\\d{1,2}(:\\d{2})?\\b"), " ")
                .replace(Regex("\\bin\\s+\\d+\\s*(m|min|mins|minute|minutes|h|hr|hrs|hour|hours)\\b"), " ")
                .replace(Regex("[^a-z\\s]"), " ")
                .trim()

            if (!aiPromptedTime && strippedTime.isEmpty()) return null
            if (!aiPromptedTime && !containsAny(lower, listOf("remind", "remember", "eat", "meal", "dinner", "lunch", "breakfast", "snack"))) {
                return null
            }

            val contextTopic = deriveTopicFromConversation(strippedTime, lastUser?.text, lastAi?.text)
            val resolvedLabel = reminderLabel ?: TimeUtils.formatReminderRelative(reminderMillis, nowMillis)
            val title = "$contextTopic ($resolvedLabel)".take(80)
            val content = buildString {
                append("$contextTopic scheduled automatically via Magin AI for $resolvedLabel.")
                if (strippedTime.isNotBlank()) {
                    append(" Note: ${clean.trim()}")
                }
            }
            val inferredTags = extractSmartTags(
                lower = "${contextTopic.lowercase(Locale.US)} $lower",
                hasPhoto = false,
                hasYouTube = false,
                category = MemoryCategory.REMINDERS
            )
            val tags = (listOf("ai", "automatic") + inferredTags).distinct().take(6)

            return ConversationalAutoMemory(
                title = title,
                content = content,
                category = MemoryCategory.REMINDERS,
                tags = tags,
                reminderAtMillis = reminderMillis,
                reminderLabel = resolvedLabel
            )
        }

        private fun deriveTopicFromConversation(
            extraTopicWords: String,
            lastUserText: String?,
            lastAiText: String?
        ): String {
            val combinedContext = "${extraTopicWords} ${lastUserText.orEmpty()}".lowercase(Locale.US)
            if (extraTopicWords.length >= 4) {
                return extraTopicWords.replaceFirstChar { it.uppercase() }
            }
            return when {
                containsAny(combinedContext, listOf("breakfast")) -> "Breakfast & Morning Fuel"
                containsAny(combinedContext, listOf("lunch")) -> "Lunch Meal Plan"
                containsAny(combinedContext, listOf("dinner", "supper")) -> "Dinner Meal Plan"
                containsAny(combinedContext, listOf("snack")) -> "Healthy Snack Break"
                containsAny(combinedContext, listOf("eat", "food", "meal", "hungry", "cook", "recipe")) -> {
                    val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    when (hr) {
                        in 5..10 -> "Breakfast Idea"
                        in 11..14 -> "Lunch Idea"
                        in 15..17 -> "Afternoon Snack"
                        else -> "Dinner Meal Plan"
                    }
                }
                containsAny(combinedContext, listOf("workout", "gym", "run", "exercise")) -> "Workout Session"
                containsAny(combinedContext, listOf("study", "read", "book", "exam")) -> "Study & Recall Session"
                !lastUserText.isNullOrBlank() -> lastUserText.trim().take(48).replaceFirstChar { it.uppercase() }
                !lastAiText.isNullOrBlank() -> "AI Scheduled Memory"
                else -> "AI Scheduled Memory"
            }
        }

        private fun buildCleanTitle(rawText: String, hasPhoto: Boolean, hasYouTube: Boolean): String {
            if (rawText.isBlank()) {
                return when {
                    hasPhoto -> "Saved Photo Memory"
                    hasYouTube -> "Saved YouTube Clip"
                    else -> "Untitled Memory"
                }
            }
            val cleaned = rawText
                .replace(Regex("https?://\\S+"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.isBlank()) {
                return if (hasYouTube) "Saved YouTube Video" else "Saved Memory"
            }
            val firstSentence = cleaned.split(Regex("[.!?\\n]")).firstOrNull()?.trim().orEmpty()
            val candidate = if (firstSentence.length >= 6) firstSentence else cleaned
            val words = candidate.split(" ").filter { it.isNotBlank() }
            val short = if (words.size > 10) words.take(10).joinToString(" ") + "…" else candidate
            return short.take(76).replaceFirstChar { it.uppercase() }
        }

        private fun extractSmartTags(
            lower: String,
            hasPhoto: Boolean,
            hasYouTube: Boolean,
            category: MemoryCategory
        ): List<String> {
            val tags = linkedSetOf<String>()
            if (hasPhoto) tags.add("photo")
            if (hasYouTube) tags.add("youtube")

            val domainMap = listOf(
                listOf("tomato", "cook", "recipe", "pasta", "garlic", "bake", "dinner", "lunch", "breakfast", "salad", "food", "kitchen") to "cooking",
                listOf("tomato") to "tomato",
                listOf("camera", "photo", "picture", "portrait", "sunset", "lens", "gallery") to "photography",
                listOf("book", "read", "study", "exam", "chapter", "learn", "course", "lecture") to "study",
                listOf("trip", "travel", "flight", "hotel", "vacation", "map", "packing") to "travel",
                listOf("gym", "workout", "run", "health", "doctor", "dentist", "sleep", "water") to "health",
                listOf("code", "kotlin", "android", "app", "design", "ui", "bug", "project") to "tech",
                listOf("music", "song", "guitar", "piano", "playlist", "album") to "music",
                listOf("buy", "grocery", "milk", "bread", "market", "shop", "bill", "budget") to "shopping",
                listOf("family", "mom", "dad", "friend", "birthday", "gift") to "family"
            )

            for ((keywords, tag) in domainMap) {
                if (keywords.any { lower.contains(it) }) {
                    tags.add(tag)
                }
                if (tags.size >= 4) break
            }

            if (tags.size < 4) {
                val extraTokens = tokenize(lower)
                    .filter { it.length in 4..14 && !it.all { ch -> ch.isDigit() } }
                for (tok in extraTokens) {
                    tags.add(tok)
                    if (tags.size >= 4) break
                }
            }

            if (tags.isEmpty()) {
                tags.add(category.name.lowercase(Locale.US))
            }
            return tags.take(4).toList()
        }

        private fun parseNaturalReminder(lower: String, nowMillis: Long): Pair<Long?, String?> {
            val inMinutesMatch = Regex("\\bin\\s+(\\d{1,3})\\s*(min|mins|minute|minutes|m)\\b").find(lower)
            if (inMinutesMatch != null) {
                val mins = inMinutesMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 720)
                if (mins != null) {
                    val target = nowMillis + mins * 60_000L
                    return target to "In ${mins}m"
                }
            }

            val inHoursMatch = Regex("\\bin\\s+(\\d{1,2})\\s*(hr|hrs|hour|hours|h)\\b").find(lower)
            if (inHoursMatch != null) {
                val hrs = inHoursMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 72)
                if (hrs != null) {
                    val target = nowMillis + hrs * 3_600_000L
                    return target to "In ${hrs}h"
                }
            }

            val clockMatch = Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b").find(lower)
            val isTomorrow = lower.contains("tomorrow")
            val isTonight = lower.contains("tonight") || lower.contains("this evening")
            val isToday = lower.contains("today") || lower.contains("later today")

            if (clockMatch != null) {
                var hour = clockMatch.groupValues[1].toIntOrNull() ?: 9
                val minute = clockMatch.groupValues[2].toIntOrNull() ?: 0
                val ampm = clockMatch.groupValues[3]
                if (ampm == "pm" && hour in 1..11) hour += 12
                if (ampm == "am" && hour == 12) hour = 0
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMillis
                    if (isTomorrow) add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                    set(Calendar.MINUTE, minute.coerceIn(0, 59))
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (!isTomorrow && timeInMillis <= nowMillis) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
                val label = TimeUtils.formatReminderRelative(cal.timeInMillis, nowMillis)
                return cal.timeInMillis to label
            }

            return when {
                isTomorrow -> {
                    val target = TimeUtils.computePresetMillis(ReminderPreset.TOMORROW_MORNING, nowMillis)
                    target to "Tomorrow 9 AM"
                }
                isTonight -> {
                    val target = TimeUtils.computePresetMillis(ReminderPreset.TONIGHT, nowMillis)
                    target to "Tonight 7 PM"
                }
                lower.contains("next week") || lower.contains("next monday") -> {
                    val target = TimeUtils.computePresetMillis(ReminderPreset.NEXT_WEEK, nowMillis)
                    target to "Next Monday"
                }
                isToday -> {
                    val target = TimeUtils.computePresetMillis(ReminderPreset.LATER_TODAY, nowMillis)
                    target to "Later today"
                }
                else -> null to null
            }
        }

        private fun buildResearchAdvice(
            lower: String,
            hasPhoto: Boolean,
            hasYouTube: Boolean,
            reminderLabel: String?,
            category: MemoryCategory,
            forChat: Boolean = false
        ): String {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val mealTimeAdvice = when {
                containsAny(lower, listOf("eat", "food", "hungry", "meal", "breakfast", "lunch", "dinner", "snack")) -> {
                    when (hour) {
                        in 5..10 -> buildString {
                            appendLine("Here are fresh breakfast suggestions for right now:")
                            appendLine("• Crispy avocado toast with soft-scrambled eggs & chili crunch")
                            appendLine("• Warm matcha oats with berries, honey, and toasted almonds")
                            appendLine("• Savory Japanese tamagoyaki & miso soup bowl")
                            if (forChat) append("May I know at what time so I can remember it for you?")
                        }.trim()
                        in 11..14 -> buildString {
                            appendLine("Here are great lunch suggestions for today:")
                            appendLine("• Teriyaki salmon or crispy tofu rice bowl with sesame greens")
                            appendLine("• Grilled pesto chicken & heirloom tomato flatbread")
                            appendLine("• Spicy garlic peanut noodles with cucumber & soft egg")
                            if (forChat) append("May I know at what time so I can remember it for you?")
                        }.trim()
                        in 15..17 -> buildString {
                            appendLine("Here are energizing afternoon snack ideas:")
                            appendLine("• Iced matcha latte with citrus yogurt & berry parfait")
                            appendLine("• Honeycrisp apple slices with roasted almond butter")
                            appendLine("• Crispy edamame & toasted nori rice crackers")
                            if (forChat) append("May I know at what time so I can remember it for you?")
                        }.trim()
                        in 18..21 -> buildString {
                            appendLine("Here are delicious dinner suggestions for tonight:")
                            appendLine("• Garlic butter pasta with blistered cherry tomatoes & basil")
                            appendLine("• Honey-soy glazed chicken thighs over steamed jasmine rice")
                            appendLine("• Creamy miso ramen with jammy egg, bok choy & crispy shallots")
                            if (forChat) append("May I know at what time so I can remember it for you?")
                        }.trim()
                        else -> buildString {
                            appendLine("Here are cozy late-night food ideas that stay light:")
                            appendLine("• Warm miso broth with silky tofu & scallions")
                            appendLine("• Honey chamomile tea with cinnamon toast")
                            appendLine("• Chilled berries & Greek yogurt drizzle")
                            if (forChat) append("May I know at what time so I can remember it for you?")
                        }.trim()
                    }
                }
                else -> ""
            }

            val specific = when {
                mealTimeAdvice.isNotBlank() -> mealTimeAdvice
                lower.contains("tomato") ->
                    "Culinary Tip: Roast ripe tomatoes at 400°F (205°C) with olive oil, smashed garlic, basil, and a pinch of salt—or simmer slowly with onion for a rich sauce." +
                        if (forChat) "\nMay I know at what time so I can remember it for you?" else ""
                containsAny(lower, listOf("cook", "recipe", "pasta", "chicken", "soup", "bake", "sauce", "egg", "rice", "kitchen")) ->
                    "Here are cooking suggestions: Prep your aromatics first, season in layers, and finish with lemon zest or chili crisp.\n" +
                        if (forChat) "May I know at what time so I can remember it for you?" else ""
                containsAny(lower, listOf("play", "game", "gaming", "minecraft", "roblox", "zelda", "fun")) ->
                    "Gaming & Play Ideas: Capture a quick build goal, boss strategy, or co-op session time so your crew stays synced." +
                        if (forChat) "\nMay I know at what time so I can remember it for you?" else ""
                containsAny(lower, listOf("dance", "dancing", "music", "song", "beat", "choreography", "piano", "guitar", "sing")) ->
                    "Music & Practice Ideas: Try the new Built-in Music Studio in Settings or attach a YouTube reference for your next session." +
                        if (forChat) "\nMay I know at what time so I can remember it for you?" else ""
                containsAny(lower, listOf("work", "code", "project", "task", "job", "meeting", "office")) ->
                    "Focus Strategy: Pick one 25-minute deep work sprint and set a self-recall for your next break." +
                        if (forChat) "\nMay I know at what time so I can remember it for you?" else ""
                containsAny(lower, listOf("coffee", "espresso", "tea", "matcha")) ->
                    "Brew Tip: Use freshly filtered water around 195–205°F (90–96°C) for coffee and steep green tea under 3 minutes."
                containsAny(lower, listOf("photo", "picture", "camera", "sunset", "portrait")) || hasPhoto ->
                    "Memory Tip: Pair photos with who/where captions and a self-reminder to revisit them later."
                containsAny(lower, listOf("study", "exam", "book", "read", "chapter", "research", "fact", "learn")) ->
                    "Recall Tip: Summarize 2–3 key takeaways in your own words and set a 48-hour spaced recall." +
                        if (forChat) "\nMay I know at what time so I can remember it for you?" else ""
                containsAny(lower, listOf("gym", "workout", "run", "fitness", "exercise", "water", "walk")) ->
                    "Fitness Suggestions: Mix 15 minutes of mobility, brisk cardio, or strength intervals—hydrate well after." +
                        if (forChat) "\nMay I know at what time so I can remember it for you?" else ""
                containsAny(lower, listOf("shop", "buy", "grocery", "groceries", "store", "market")) ->
                    "Shopping Note: Group items by aisle or priority and add a reminder before you head out." +
                        if (forChat) "\nMay I know at what time so I can remember it for you?" else ""
                containsAny(lower, listOf("travel", "trip", "flight", "hotel", "vacation", "drive")) ->
                    "Travel Note: Keep confirmation numbers, packing notes, and must-visit pins together in a shared album."
                containsAny(lower, listOf("sleep", "rest", "tired", "bed", "nap")) ->
                    "Rest Tip: Wind down with calm Ambient music in the Music Studio 30 minutes before sleep." +
                        if (forChat) "\nMay I know at what time so I can remember it for you?" else ""
                hasYouTube ->
                    "YouTube Memory: Play this clip anytime inside the app, or attach timestamp notes."
                else -> ""
            }

            if (forChat) return specific

            return when {
                specific.isNotBlank() && reminderLabel != null -> "$specific (Reminder set: $reminderLabel)"
                specific.isNotBlank() -> specific
                reminderLabel != null -> "Reminder detected ($reminderLabel) under ${category.displayName}."
                else -> "Indexed under ${category.displayName}. Ready to save or ask Gemini AI."
            }
        }

        private fun tokenize(text: String): List<String> {
            return text.split(Regex("[^a-z0-9]+"))
                .map { it.trim() }
                .filter { it.length >= 2 && it !in STOP_WORDS }
                .distinct()
        }

        private fun containsAny(text: String, needles: List<String>): Boolean {
            return needles.any { text.contains(it) }
        }

        fun searchMemoriesLocally(
            query: String,
            memories: List<MemoryItem>
        ): List<Pair<MemoryItem, String>> {
            val clean = query.trim().lowercase(Locale.US)
            if (clean.isBlank()) return emptyList()
            val tokens = tokenize(clean)
            return memories.mapNotNull { item ->
                val titleLower = item.title.lowercase(Locale.US)
                val contentLower = item.content.lowercase(Locale.US)
                val noteLower = item.aiNote.orEmpty().lowercase(Locale.US)
                val matchedReasons = mutableListOf<String>()
                var score = 0

                if (titleLower.contains(clean)) {
                    score += 8
                    matchedReasons.add("title match")
                }
                if (contentLower.contains(clean)) {
                    score += 5
                    matchedReasons.add("note match")
                }
                for (token in tokens) {
                    if (titleLower.contains(token)) score += 4
                    if (item.tags.any { it.lowercase(Locale.US).contains(token) }) {
                        score += 3
                        matchedReasons.add("#$token")
                    }
                    if (contentLower.contains(token) || noteLower.contains(token)) score += 2
                }
                if (containsAny(clean, listOf("photo", "picture", "image")) &&
                    (!item.photoUri.isNullOrBlank() || item.categoryEnum == MemoryCategory.PHOTOS)
                ) {
                    score += 3
                    matchedReasons.add("photo memory")
                }
                if (containsAny(clean, listOf("youtube", "video", "clip")) &&
                    (!item.youtubeUrl.isNullOrBlank() || item.categoryEnum == MemoryCategory.YOUTUBE)
                ) {
                    score += 3
                    matchedReasons.add("YouTube memory")
                }
                if (score <= 0) null
                else {
                    val reason = if (matchedReasons.isNotEmpty()) {
                        "Matched ${matchedReasons.distinct().take(3).joinToString(", ")}"
                    } else {
                        "Related in ${item.categoryEnum.displayName}"
                    }
                    Triple(item, reason, score)
                }
            }.sortedByDescending { it.third }
                .take(12)
                .map { it.first to it.second }
        }
    }
}

data class AssistantStreamChunk(
    val partialText: String,
    val isFinal: Boolean,
    val imageThumbnails: List<String> = emptyList()
)

data class ConversationalAutoMemory(
    val title: String,
    val content: String,
    val category: MemoryCategory,
    val tags: List<String>,
    val reminderAtMillis: Long,
    val reminderLabel: String
)
