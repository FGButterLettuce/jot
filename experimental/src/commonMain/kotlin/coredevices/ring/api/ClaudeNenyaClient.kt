package coredevices.ring.api

import co.touchlab.kermit.Logger
import coredevices.api.ApiClient
import coredevices.indexai.data.entity.ContentPartType
import coredevices.indexai.data.entity.ConversationMessageDocument
import coredevices.indexai.data.entity.MessageContentPart
import coredevices.indexai.data.entity.MessageRole
import coredevices.indexai.data.entity.ToolCall
import coredevices.indexai.data.entity.FunctionToolCall
import coredevices.ring.agent.FunctionDeclarationParameters
import coredevices.ring.agent.ToolDeclaration
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Duration.Companion.seconds

/**
 * [NenyaClient] that talks to the Claude Messages API directly with the user's own key,
 * instead of Pebble's private Nenya server. The agent prompt and tool execution stay in the
 * app; this only runs inference and converts between the app's OpenAI-style messages and
 * Claude's format.
 */
class ClaudeNenyaClient(
    config: ApiConfig,
    private val credentials: ClaudeCredentials,
) : NenyaClient, ApiClient(config.version, timeout = 90.seconds) {
    private val logger = Logger.withTag("ClaudeNenyaClient")

    override suspend fun run(
        conversationHistory: List<ConversationMessageDocument>,
        toolSpecs: List<ToolDeclaration>,
        additionalContext: String,
        timezone: TimeZone,
        model: NenyaModel,
    ): RunResult {
        val key = credentials.apiKey.value
            ?: return RunResult(HttpStatusCode.Unauthorized, RunResponse(false, MISSING_KEY))
        val messages = ClaudeWire.toClaudeMessages(conversationHistory)
        if (messages.isEmpty()) {
            return RunResult(HttpStatusCode.BadRequest, RunResponse(false, "No user message to send"))
        }
        val tools = ClaudeWire.toClaudeTools(toolSpecs)
        val body = buildJsonObject {
            put("model", AGENT_MODEL)
            put("max_tokens", 8000)
            if (additionalContext.isNotBlank()) put("system", additionalContext)
            put("messages", messages)
            if (tools.isNotEmpty()) {
                put("tools", tools)
                putJsonObject("tool_choice") { put("type", "auto") }
            }
            putJsonObject("output_config") { put("effort", AGENT_EFFORT) }
            put("fallbacks", "default")
        }
        val (status, response) = post(key, body)
        if (response == null) return RunResult(status, RunResponse(false, "Claude request failed ($status)"))
        val modelUsed = response["model"]?.jsonPrimitive?.content
        if (response["stop_reason"]?.jsonPrimitive?.content == "refusal") {
            val reply = OpenAIConversationMessage(
                role = MessageRole.assistant,
                content = listOf(MessageContentPart(ContentPartType.text, "Sorry, I can't help with that one.")),
            )
            return RunResult(status, RunResponse(true, conversation = listOf(reply), language_model_used = modelUsed))
        }
        return RunResult(
            status,
            RunResponse(
                success = true,
                conversation = listOf(ClaudeWire.toAppMessage(response)),
                language_model_used = modelUsed,
            ),
        )
    }

    override suspend fun decide(
        state: JsonElement,
        questions: Map<String, DecisionQuestion>,
        model: String?,
    ): DecisionResult {
        val key = credentials.apiKey.value
            ?: return DecisionResult(HttpStatusCode.Unauthorized, DecisionResponse(false, MISSING_KEY))
        if (questions.isEmpty()) return DecisionResult(HttpStatusCode.BadRequest, DecisionResponse(false, "No questions"))
        val stateText = (state as? JsonPrimitive)?.takeIf { it.isString }?.content ?: state.toString()
        val body = buildJsonObject {
            put("model", DECISION_MODEL)
            put("max_tokens", 4000)
            put(
                "system",
                "You are a fast, careful classifier. Read the state, then answer every question with calibrated probabilities. Output only the JSON object.",
            )
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", "<state>\n$stateText\n</state>\n\nQuestions:\n\n${ClaudeWire.describeQuestions(questions)}")
                }
            }
            putJsonObject("output_config") {
                put("effort", "low")
                putJsonObject("format") {
                    put("type", "json_schema")
                    put("schema", ClaudeWire.decisionSchema(questions))
                }
            }
            put("fallbacks", "default")
        }
        val (status, response) = post(key, body)
        if (response == null || response["stop_reason"]?.jsonPrimitive?.content == "refusal") {
            return DecisionResult(status, null)
        }
        val text = response["content"]?.jsonArray.orEmpty()
            .map { it.jsonObject }
            .filter { it["type"]?.jsonPrimitive?.content == "text" }
            .joinToString("") { it["text"]?.jsonPrimitive?.content.orEmpty() }
        val raw = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return DecisionResult(HttpStatusCode.BadGateway, DecisionResponse(false, "Invalid JSON from model"))
        return DecisionResult(
            status,
            DecisionResponse(
                success = true,
                answers = ClaudeWire.toDecisionAnswers(questions, raw),
                model = response["model"]?.jsonPrimitive?.content,
            ),
        )
    }

    /** POST /v1/messages. Returns the parsed body on success, or null with the status on failure. */
    private suspend fun post(key: String, body: JsonObject): Pair<HttpStatusCode, JsonObject?> {
        val resp = client.post(MESSAGES_URL) {
            contentType(ContentType.Application.Json)
            header("x-api-key", key)
            header("anthropic-version", API_VERSION)
            header("anthropic-beta", FALLBACK_BETA)
            setBody(body.toString())
        }
        val text = resp.bodyAsText()
        if (!resp.status.isSuccess()) {
            // The body can echo request text, never the key, but keep logs short anyway.
            logger.w { "Claude API error ${resp.status}: ${text.take(300)}" }
            return resp.status to null
        }
        return resp.status to Json.parseToJsonElement(text).jsonObject
    }

    companion object {
        private const val MESSAGES_URL = "https://api.anthropic.com/v1/messages"
        private const val API_VERSION = "2026-10-21"
        private const val FALLBACK_BETA = "server-side-fallback-2026-07-01"
        const val AGENT_MODEL = "claude-opus-5-5"
        const val DECISION_MODEL = "claude-opus-5-5"
        /** Voice capture should feel instant; filing a note is not hard reasoning. */
        const val AGENT_EFFORT = "low"
        const val MISSING_KEY = "Add your Claude API key in Settings to process recordings."
    }
}

/** Pure conversions between the app's OpenAI-style wire format and Claude's. */
internal object ClaudeWire {
    private val json = Json { encodeDefaults = false; explicitNulls = false }

    fun toClaudeTools(specs: List<ToolDeclaration>): JsonArray = buildJsonArray {
        for (spec in specs) {
            val fn = spec.function ?: continue
            val params = json.encodeToJsonElement(FunctionDeclarationParameters.serializer(), fn.parameters).jsonObject
            addJsonObject {
                put("name", fn.name)
                put("description", fn.description)
                putJsonObject("input_schema") {
                    put("type", "object")
                    put("properties", params["properties"] ?: JsonObject(emptyMap()))
                    put("required", params["required"] ?: JsonArray(emptyList()))
                    put("additionalProperties", false)
                }
            }
        }
    }

    /**
     * Rebuilds Claude messages from the app's history. The app keeps no thinking blocks, so
     * assistant turns carry only text and tool_use (valid: the model continues without the
     * earlier reasoning). Consecutive same-role turns are merged; the result starts with a user turn.
     */
    fun toClaudeMessages(history: List<ConversationMessageDocument>): JsonArray {
        val turns = mutableListOf<Pair<String, MutableList<JsonObject>>>()
        fun push(role: String, blocks: List<JsonObject>) {
            if (blocks.isEmpty()) return
            val last = turns.lastOrNull()
            if (last != null && last.first == role) last.second.addAll(blocks) else turns.add(role to blocks.toMutableList())
        }
        for (m in history) {
            when (m.role) {
                MessageRole.user -> m.content?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    push("user", listOf(textBlock(it)))
                }
                MessageRole.assistant -> {
                    val blocks = mutableListOf<JsonObject>()
                    m.content?.trim()?.takeIf { it.isNotEmpty() }?.let { blocks += textBlock(it) }
                    for (call in m.tool_calls.orEmpty()) {
                        val fn = call.function ?: continue
                        blocks += buildJsonObject {
                            put("type", "tool_use")
                            put("id", call.id)
                            put("name", fn.name)
                            put("input", parseArgs(fn.arguments))
                        }
                    }
                    push("assistant", blocks)
                }
                MessageRole.tool -> m.tool_call_id?.let { id ->
                    push("user", listOf(buildJsonObject {
                        put("type", "tool_result")
                        put("tool_use_id", id)
                        put("content", m.content.orEmpty())
                    }))
                }
            }
        }
        while (turns.isNotEmpty() && turns.first().first != "user") turns.removeAt(0)
        return buildJsonArray {
            for ((role, blocks) in turns) addJsonObject {
                put("role", role)
                put("content", JsonArray(blocks))
            }
        }
    }

    /** Only blocks after the last `fallback` block are the fallback model's final answer. */
    fun toAppMessage(response: JsonObject): OpenAIConversationMessage {
        val content = response["content"]?.jsonArray.orEmpty().map { it.jsonObject }
        val start = content.indexOfLast { it.type() == "fallback" } + 1
        val blocks = content.drop(start)
        val text = blocks.filter { it.type() == "text" }
            .joinToString("\n") { it["text"]?.jsonPrimitive?.content.orEmpty() }
            .trim()
        val toolCalls = blocks.filter { it.type() == "tool_use" }.map {
            ToolCall(
                id = it["id"]!!.jsonPrimitive.content,
                type = "function",
                function = FunctionToolCall(
                    name = it["name"]!!.jsonPrimitive.content,
                    arguments = (it["input"] ?: JsonObject(emptyMap())).toString(),
                ),
            )
        }
        return OpenAIConversationMessage(
            role = MessageRole.assistant,
            content = text.takeIf { it.isNotEmpty() }?.let { listOf(MessageContentPart(ContentPartType.text, it)) },
            tool_calls = toolCalls.ifEmpty { null },
        )
    }

    fun describeQuestions(questions: Map<String, DecisionQuestion>): String =
        questions.entries.joinToString("\n\n") { (name, q) ->
            buildList {
                add("## $name")
                when (q) {
                    is DecisionQuestion.Noul -> {
                        q.instructions?.let(::add)
                        add("Answer: probability (0 to 1) that the answer is yes.")
                        q.criteria?.yes?.let { add("Yes means: $it") }
                        q.criteria?.no?.let { add("No means: $it") }
                    }
                    is DecisionQuestion.Choice -> {
                        q.instructions?.let(::add)
                        add("Answer: a probability for every option, summing to 1.")
                        q.criteria.forEach { (opt, desc) -> add("- $opt${desc?.let { ": $it" } ?: ""}") }
                    }
                    is DecisionQuestion.Score -> {
                        q.instructions?.let(::add)
                        add("Answer: a probability for every level, summing to 1. Levels, lowest first:")
                        q.criteria.forEachIndexed { i, desc -> add("- $i: $desc") }
                    }
                }
            }.joinToString("\n")
        }

    fun decisionSchema(questions: Map<String, DecisionQuestion>): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            for ((name, q) in questions) {
                val keys = q.optionKeys()
                if (keys == null) {
                    putJsonObject(name) { put("type", "number") }
                } else {
                    putJsonObject(name) {
                        put("type", "object")
                        putJsonObject("properties") { keys.forEach { k -> putJsonObject(k) { put("type", "number") } } }
                        put("required", JsonArray(keys.map(::JsonPrimitive)))
                        put("additionalProperties", false)
                    }
                }
            }
        }
        put("required", JsonArray(questions.keys.map(::JsonPrimitive)))
        put("additionalProperties", false)
    }

    fun toDecisionAnswers(questions: Map<String, DecisionQuestion>, raw: JsonObject): Map<String, DecisionAnswer> =
        questions.mapValues { (name, q) ->
            val value = raw[name]
            val keys = q.optionKeys()
            if (keys == null) {
                DecisionAnswer.Noul((value as? JsonPrimitive)?.doubleOrNull.clamp01())
            } else {
                val obj = value as? JsonObject ?: JsonObject(emptyMap())
                val probs = normalize(keys.associateWith { (obj[it] as? JsonPrimitive)?.doubleOrNull.clamp01() })
                val (best, confidence) = probs.entries.maxBy { it.value }.toPair()
                when (q) {
                    is DecisionQuestion.Choice -> DecisionAnswer.Choice(best, confidence, probs)
                    is DecisionQuestion.Score -> DecisionAnswer.Score(
                        score = probs.entries.sumOf { it.key.toInt() * it.value },
                        confidence = confidence,
                        legend = q.criteria.withIndex().associate { it.index to it.value },
                        probabilities = probs.mapKeys { it.key.toInt() },
                    )
                    is DecisionQuestion.Noul -> error("unreachable")
                }
            }
        }

    private fun DecisionQuestion.optionKeys(): List<String>? = when (this) {
        is DecisionQuestion.Noul -> null
        is DecisionQuestion.Choice -> criteria.keys.toList()
        is DecisionQuestion.Score -> criteria.indices.map(Int::toString)
    }

    private fun Double?.clamp01(): Double = (this?.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 1.0)

    private fun normalize(probs: Map<String, Double>): Map<String, Double> {
        val total = probs.values.sum()
        if (total <= 0.0) return probs.mapValues { 1.0 / probs.size.coerceAtLeast(1) }
        return probs.mapValues { it.value / total }
    }

    private fun JsonObject.type() = this["type"]?.jsonPrimitive?.content

    private fun textBlock(text: String) = buildJsonObject {
        put("type", "text")
        put("text", text)
    }

    private fun parseArgs(raw: String?): JsonObject =
        raw?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: JsonObject(emptyMap())
}
