package com.opensplit.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream

/**
 * Receipt attachments are no longer limited to photos: users can pick a PDF invoice, a plain
 * text/CSV statement, or another document. Images and PDF pages are sent to the vision model as
 * JPEG; text-like files are sent as text. Anything else is still uploaded as an attachment.
 */
object ReceiptDocuments {
    /** Types offered by the system document picker. */
    val PICKER_MIME_TYPES = arrayOf(
        "image/*",
        "application/pdf",
        "text/*",
        "application/json",
        "application/xml"
    )

    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif")

    fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /** ContentResolver MIME first, then the file extension, then octet-stream. */
    fun mimeType(context: Context, uri: Uri, name: String? = displayName(context, uri)): String {
        val fromResolver = context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() }
        if (fromResolver != null) return fromResolver
        return when (name?.substringAfterLast('.', "")?.lowercase()) {
            "pdf" -> "application/pdf"
            "txt", "csv", "tsv", "log" -> "text/plain"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic", "heif" -> "image/heic"
            else -> "application/octet-stream"
        }
    }

    fun isImage(mime: String, name: String?): Boolean =
        mime.startsWith("image/") || name?.substringAfterLast('.', "")?.lowercase() in IMAGE_EXTENSIONS

    fun isPdf(mime: String, name: String?): Boolean =
        mime == "application/pdf" || name?.endsWith(".pdf", ignoreCase = true) == true

    fun isText(mime: String, name: String?): Boolean {
        val ext = name?.substringAfterLast('.', "")?.lowercase()
        return mime.startsWith("text/") || mime == "application/json" || mime == "application/xml" ||
            ext in setOf("txt", "csv", "tsv", "log", "json", "xml")
    }

    /** Lower-cased extension, for the "what will AI read?" status text. */
    fun describe(mime: String, name: String?): String = when {
        isPdf(mime, name) -> "PDF"
        isImage(mime, name) -> "image"
        isText(mime, name) -> "text file"
        else -> "document"
    }

    /**
     * Renders up to [maxPages] pages of a PDF into one JPEG, so every vision provider can read it.
     * Returns null when the provider's file descriptor is not seekable or rendering fails; the
     * attachment itself is still kept in that case.
     */
    fun renderPdfForAi(
        context: Context,
        uri: Uri,
        maxPages: Int = 8,
        maxWidth: Int = 1400,
        maxPageHeight: Int = 2000
    ): ByteArray? = runCatching {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return@runCatching null
        descriptor.use {
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount !in 1..maxPages) return@runCatching null
                // Bound both the page bitmaps and the stitched image without dropping the last pages.
                val pageHeightBudget = minOf(maxPageHeight, 6000 / renderer.pageCount)
                val pages = ArrayList<Bitmap>()
                try {
                    for (index in 0 until renderer.pageCount) {
                        renderer.openPage(index).use { page ->
                            val scale = minOf(
                                maxWidth.toFloat() / page.width,
                                pageHeightBudget.toFloat() / page.height
                            )
                            val width = (page.width * scale).toInt().coerceAtLeast(1)
                            val height = (page.height * scale).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            Canvas(bitmap).drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            pages += bitmap
                        }
                    }
                    if (pages.isEmpty()) return@runCatching null
                    val combined = Bitmap.createBitmap(
                        pages.maxOf { it.width },
                        pages.sumOf { it.height },
                        Bitmap.Config.ARGB_8888
                    )
                    val canvas = Canvas(combined)
                    canvas.drawColor(Color.WHITE)
                    var top = 0
                    pages.forEach { page ->
                        canvas.drawBitmap(page, 0f, top.toFloat(), null)
                        top += page.height
                    }
                    ByteArrayOutputStream().use { out ->
                        combined.compress(Bitmap.CompressFormat.JPEG, 82, out)
                        out.toByteArray()
                    }.also { combined.recycle() }
                } finally {
                    pages.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
        }
    }.getOrNull()

    /** Reads the first [maxChars] characters of a text-like receipt/statement. */
    fun readText(context: Context, uri: Uri, maxChars: Int = 60_000): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).use { reader ->
                val builder = StringBuilder()
                val buffer = CharArray(4096)
                while (builder.length < maxChars) {
                    val read = reader.read(buffer, 0, minOf(buffer.size, maxChars - builder.length))
                    if (read <= 0) break
                    builder.append(buffer, 0, read)
                }
                builder.toString().trim().takeIf { it.isNotEmpty() }
            }
        }
    }.getOrNull()
}
