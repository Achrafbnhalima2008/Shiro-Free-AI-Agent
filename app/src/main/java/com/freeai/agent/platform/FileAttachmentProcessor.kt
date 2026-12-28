package com.freeai.agent.platform

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.freeai.agent.data.model.FileAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class FileAttachmentProcessor(private val context: Context) {

    suspend fun processUri(uri: Uri): FileAttachment = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        var displayName = "attachment"
        var sizeBytes = 0L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
            }
        }

        val ext = displayName.substringAfterLast('.', "").lowercase()
        val isImage = mimeType.startsWith("image/") || ext in IMAGE_EXTENSIONS
        val isAudio = mimeType.startsWith("audio/") || ext in AUDIO_EXTENSIONS
        val isTextLike = mimeType.startsWith("text/") ||
            mimeType.contains("json") ||
            mimeType.contains("xml") ||
            mimeType.contains("javascript") ||
            mimeType.contains("csv") ||
            ext in TEXT_EXTENSIONS

        val extractedText: String? = when {
            isTextLike -> readTextSafely(uri)
            isImage -> describeImage(uri, displayName, mimeType, sizeBytes)
            isAudio -> "[ملف صوتي مرفق: $displayName | النوع: $mimeType | الحجم: ${formatFileSize(sizeBytes)}]"
            else -> tryExtractPrintableSnippet(uri, displayName, mimeType, sizeBytes)
        }

        FileAttachment(
            displayName = displayName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            extractedText = extractedText,
            isImage = isImage,
            isAudio = isAudio
        )
    }

    suspend fun saveCustomBackgroundImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val target = File(context.filesDir, "custom_background_${System.currentTimeMillis()}.jpg")
            // Remove older custom backgrounds to keep storage tidy
            context.filesDir.listFiles { file ->
                file.name.startsWith("custom_background_")
            }?.forEach { it.delete() }

            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            target.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun readTextSafely(uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val bytes = ByteArray(MAX_READ_BYTES)
                val count = stream.read(bytes)
                if (count <= 0) return ""
                val text = String(bytes, 0, count, Charsets.UTF_8)
                if (text.length > MAX_TEXT_CHARS) {
                    text.take(MAX_TEXT_CHARS) + "\n...[تم اقتطاع باقي الملف]"
                } else {
                    text
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun describeImage(uri: Uri, name: String, mime: String, size: Long): String {
        val dims = try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
            if (opts.outWidth > 0 && opts.outHeight > 0) "${opts.outWidth}x${opts.outHeight}" else "غير معروف"
        } catch (_: Exception) {
            "غير معروف"
        }
        return "[صورة مرفقة: $name | الأبعاد: $dims | النوع: $mime | الحجم: ${formatFileSize(size)}. ملاحظة: النماذج المجانية النصية الحالية تقرأ بيانات الصورة المرفقة ولا تدعم الرؤية المباشرة ما لم يتم تزويد وصف نصي.]"
    }

    private fun tryExtractPrintableSnippet(uri: Uri, name: String, mime: String, size: Long): String {
        val snippet = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArray(32_768)
                val read = stream.read(buffer)
                if (read <= 0) "" else {
                    val raw = String(buffer, 0, read, Charsets.UTF_8)
                    val printable = raw.filter { it == '\n' || it == '\t' || it.code >= 32 }
                    if (printable.length > read * 0.65) printable.take(3000) else ""
                }
            }.orEmpty()
        } catch (_: Exception) {
            ""
        }
        return if (snippet.isNotBlank()) {
            "[محتوى مستخرج من $name ($mime)]:\n$snippet"
        } else {
            "[ملف مرفق: $name | النوع: $mime | الحجم: ${formatFileSize(size)}]"
        }
    }

    companion object {
        private const val MAX_READ_BYTES = 128 * 1024
        private const val MAX_TEXT_CHARS = 6000

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
        private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "m4a", "ogg", "opus", "aac", "amr")
        private val TEXT_EXTENSIONS = setOf(
            "txt", "md", "json", "csv", "xml", "html", "htm", "css", "js", "ts",
            "kt", "kts", "java", "py", "c", "cpp", "h", "sh", "yaml", "yml",
            "toml", "ini", "gradle", "properties", "sql", "log", "php", "rb", "go", "rs"
        )

        fun formatFileSize(bytes: Long): String {
            return when {
                bytes <= 0L -> "0 B"
                bytes < 1024L -> "$bytes B"
                bytes < 1024L * 1024L -> "${"%.1f".format(bytes / 1024.0)} KB"
                else -> "${"%.2f".format(bytes / (1024.0 * 1024.0))} MB"
            }
        }
    }
}
