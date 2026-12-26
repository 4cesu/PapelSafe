package io.github.x4cesu.papelsafe.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.x4cesu.papelsafe.kit.AppException
import io.github.x4cesu.papelsafe.kit.FileVault
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_SIDE = 2400
private const val QUALITY = 88
private const val MAX_INPUT_BYTES = 60 * 1024 * 1024
private const val PDF_PAGE_WIDTH = 595

/** Brings photos and PDFs into the vault, and prepares copies for sharing. */
class Pictures(private val context: Context, private val vault: FileVault) {
    private val camera = File(context.cacheDir, "camera")
    private val shared = File(context.cacheDir, "shared")

    /** A place for the camera app to write to. It is deleted as soon as the photo is in the vault. */
    fun newPhoto(): Uri {
        camera.mkdirs()
        val file = File(camera, "photo-${System.currentTimeMillis()}.jpg")
        file.createNewFile()
        return FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }

    /** Left behind when Android stopped the app while the camera was open. A young photo may still be on its way. */
    fun deleteOldPhotos() {
        val limit = System.currentTimeMillis() - 60 * 60 * 1000
        camera.listFiles().orEmpty().filter { it.lastModified() < limit }.forEach(File::delete)
    }

    fun deletePhotos() {
        camera.deleteRecursively()
    }

    fun deleteTemporaryFiles() {
        camera.deleteRecursively()
        shared.deleteRecursively()
    }

    suspend fun addPhoto(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            addImage(readAll(uri))
        } finally {
            camera.deleteRecursively()
        }
    }

    /** Photos and PDFs. Each PDF page becomes a picture. */
    suspend fun add(uris: List<Uri>, room: Int): List<String> = withContext(Dispatchers.IO) {
        val added = ArrayList<String>()
        try {
            uris.forEach { uri ->
                if (context.contentResolver.getType(uri) == "application/pdf") addPdf(uri, room - added.size, added) else added += addImage(readAll(uri))
                if (added.size > room) throw AppException("A paper can have up to $MAX_PAGES pages.")
            }
            added
        } catch (e: Exception) {
            added.forEach(vault::delete)
            throw when (e) {
                is IOException, is SecurityException -> AppException("This file could not be opened. A PDF with a password cannot be added.", e)
                else -> e
            }
        }
    }

    private fun readAll(uri: Uri): ByteArray {
        val input: InputStream = context.contentResolver.openInputStream(uri) ?: throw IOException("No input")
        return input.use {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                if (output.size() > MAX_INPUT_BYTES) throw AppException("This file is too large.")
            }
            output.toByteArray()
        }
    }

    /** Made smaller and saved again, which also removes the place and other hidden details of the photo. */
    private fun addImage(bytes: ByteArray): String {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 0 || size.outHeight <= 0) throw AppException("This file is not a picture that can be opened.")
        var sample = 1
        while (max(size.outWidth, size.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw AppException("This file is not a picture that can be opened.")
        val scale = min(1f, MAX_SIDE.toFloat() / max(raw.width, raw.height))
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotationOf(bytes))
        }
        return save(Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true))
    }

    private fun rotationOf(bytes: ByteArray): Float = try {
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (_: IOException) {
        0f
    }

    private fun addPdf(uri: Uri, room: Int, added: MutableList<String>) {
        val file = context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("No file")
        file.use {
            PdfRenderer(it).use { pdf ->
                if (pdf.pageCount > room) throw AppException("This PDF has ${pdf.pageCount} pages. A paper can have up to $MAX_PAGES.")
                repeat(pdf.pageCount) { index ->
                    pdf.openPage(index).use { page ->
                        val scale = MAX_SIDE.toFloat() / max(page.width, page.height)
                        val bitmap = Bitmap.createBitmap(max(1, (page.width * scale).toInt()), max(1, (page.height * scale).toInt()), Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        added += save(bitmap)
                    }
                }
            }
        }
    }

    private fun save(bitmap: Bitmap): String {
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, output)
        return vault.add(output.toByteArray())
    }

    /** [maxSide] keeps small previews from using much memory. */
    suspend fun load(name: String, maxSide: Int = MAX_SIDE): Bitmap? = withContext(Dispatchers.IO) {
        val bytes = vault.read(name) ?: return@withContext null
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var sample = 1
        while (max(size.outWidth, size.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample; inMutable = true })
    }

    /** One page becomes a JPEG, several become a PDF. The copy lives in the cache until the next start. */
    suspend fun copyToShare(pages: List<String>, mark: String): Uri = withContext(Dispatchers.IO) {
        shared.deleteRecursively()
        shared.mkdirs()
        // A neutral name, because the name of the paper may be private.
        val file = File(shared, if (pages.size == 1) "document.jpg" else "document.pdf")
        if (pages.size == 1) {
            val bitmap = marked(pages.first(), mark)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        } else {
            writePdf(pages, mark, file)
        }
        FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }

    private suspend fun writePdf(pages: List<String>, mark: String, file: File) {
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { index, name ->
                val bitmap = marked(name, mark)
                val height = max(1, PDF_PAGE_WIDTH * bitmap.height / bitmap.width)
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(PDF_PAGE_WIDTH, height, index + 1).create())
                page.canvas.drawBitmap(bitmap, null, android.graphics.Rect(0, 0, PDF_PAGE_WIDTH, height), Paint(Paint.FILTER_BITMAP_FLAG))
                pdf.finishPage(page)
            }
            file.outputStream().use(pdf::writeTo)
        } finally {
            pdf.close()
        }
    }

    /** The mark is part of the picture, repeated across it, so it cannot simply be cut off. */
    private suspend fun marked(name: String, mark: String): Bitmap {
        val bitmap = load(name) ?: throw AppException("This page cannot be opened anymore.")
        if (mark.isBlank()) return bitmap
        val result = if (bitmap.isMutable) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val textSize = min(result.width, result.height) / 18f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 160, 20, 20); this.textSize = textSize; isFakeBoldText = true }
        val outline = Paint(fill).apply { color = Color.argb(110, 255, 255, 255); style = Paint.Style.STROKE; strokeWidth = textSize / 9 }
        val step = fill.measureText(mark) + textSize * 2
        canvas.rotate(-28f, result.width / 2f, result.height / 2f)
        val reach = (result.width + result.height).toFloat()
        var y = -reach / 2
        var row = 0
        while (y < reach) {
            var x = -reach / 2 - (row++ % 2) * step / 2
            while (x < reach) {
                canvas.drawText(mark, x, y, outline)
                canvas.drawText(mark, x, y, fill)
                x += step
            }
            y += textSize * 5
        }
        return result
    }
}
