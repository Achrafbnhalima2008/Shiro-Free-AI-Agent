package com.freeai.agent.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class WebFetchTool(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) : AgentTool {
    override val name: String = "web_fetch"
    override val displayNameAr: String = "قارئ صفحات الويب"
    override val description: String =
        "Fetches a public HTTP/HTTPS webpage or JSON API and extracts clean readable text (up to 3500 chars)."
    override val descriptionAr: String =
        "قراءة محتوى الروابط العامة وصفحات الويب أو واجهات JSON وتلخيصها."
    override val parameterSchemaHint: String = """{"url": "https://example.com"}"""

    override suspend fun execute(arguments: JsonObject): ToolResult = withContext(Dispatchers.IO) {
        val rawUrl = arguments["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (rawUrl.isEmpty()) {
            return@withContext ToolResult("خطأ: يجب تمرير رابط url صالح.", isError = true)
        }
        val normalizedUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
            rawUrl
        } else {
            "https://$rawUrl"
        }

        val lower = normalizedUrl.lowercase()
        if (lower.contains("://localhost") || lower.contains("://127.") || lower.contains("://0.0.0.0")) {
            return@withContext ToolResult("ممنوع الوصول إلى العناوين المحلية لأسباب أمنية.", isError = true)
        }

        try {
            val request = Request.Builder()
                .url(normalizedUrl)
                .header("User-Agent", "FreeAIAgentAndroid/1.0")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext ToolResult(
                        "فشل جلب الصفحة (HTTP ${response.code}): ${response.message}",
                        isError = true
                    )
                }

                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val cleaned = if (contentType.contains("html") || body.trimStart().startsWith("<")) {
                    extractReadableTextFromHtml(body)
                } else {
                    body.trim()
                }

                val clipped = if (cleaned.length > MAX_CHARS) {
                    cleaned.take(MAX_CHARS) + "\n...[تم اقتطاع باقي النص]"
                } else {
                    cleaned
                }

                if (clipped.isBlank()) {
                    ToolResult("تم جلب الصفحة لكنها لا تحتوي على نص مقروء.")
                } else {
                    ToolResult("URL: $normalizedUrl\n\n$clipped")
                }
            }
        } catch (e: Exception) {
            ToolResult("خطأ أثناء جلب الرابط $normalizedUrl: ${e.message}", isError = true)
        }
    }

    companion object {
        private const val MAX_CHARS = 3500

        fun extractReadableTextFromHtml(html: String): String {
            val titleMatch = Regex("(?is)<title[^>]*>(.*?)</title>").find(html)
            val title = titleMatch?.groupValues?.getOrNull(1)?.replace(Regex("\\s+"), " ")?.trim()

            val stripped = html
                .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
                .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
                .replace(Regex("(?is)<noscript[^>]*>.*?</noscript>"), " ")
                .replace(Regex("(?is)<(br|p|div|li|h[1-6]|tr)[^>]*>"), "\n")
                .replace(Regex("(?is)<[^>]+>"), " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .lines()
                .map { it.replace(Regex("\\s+"), " ").trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")

            return if (!title.isNullOrBlank()) {
                "Title: $title\n\n$stripped"
            } else {
                stripped
            }
        }
    }
}
