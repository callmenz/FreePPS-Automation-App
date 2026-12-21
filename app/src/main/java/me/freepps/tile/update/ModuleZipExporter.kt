package me.freepps.tile.update

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.OutputStream

internal object ModuleZipExporter {
    private const val MIME_ZIP = "application/zip"
    private val safeName = Regex("[^A-Za-z0-9._-]")

    fun hasLegacyStoragePermission(context: Context): Boolean =
        Build.VERSION.SDK_INT > Build.VERSION_CODES.P ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED

    suspend fun exportToDownloads(
        context: Context,
        source: File,
        suggestedName: String,
    ): Pair<Uri, String> = withContext(Dispatchers.IO) {
        check(source.isFile) { "模块压缩包不存在。" }
        val name = sanitizeName(suggestedName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            exportToMediaStore(context, source, name)
        } else {
            exportToLegacyDownloads(source, name)
        }
    }

    suspend fun copyToSaf(context: Context, source: File, destination: Uri): String =
        withContext(Dispatchers.IO) {
            check(source.isFile) { "模块压缩包不存在。" }
            val resolver = context.contentResolver
            var completed = false
            try {
                val output = resolver.openOutputStream(destination, "w")
                    ?: throw IllegalStateException("无法写入所选保存位置。")
                source.inputStream().use { input ->
                    output.use { copyCancellable(input, it) }
                }
                completed = true
                displayName(context, destination) ?: source.name
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                if (!completed) {
                    // ACTION_CREATE_DOCUMENT returns a newly created, collision-safe document.
                    runCatching { resolver.delete(destination, null, null) }
                }
            }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun exportToMediaStore(
        context: Context,
        source: File,
        baseName: String,
    ): Pair<Uri, String> {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val name = collisionSafeMediaName(context, collection, baseName)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, MIME_ZIP)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("无法在 Download 中创建模块压缩包。")
        var published = false
        try {
            val output = resolver.openOutputStream(uri, "w")
                ?: throw IllegalStateException("无法写入 Download 中的模块压缩包。")
            source.inputStream().use { input ->
                output.use { copyCancellable(input, it) }
            }
            currentCoroutineContext().ensureActive()
            val publishedCount = resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                null,
                null,
            )
            check(publishedCount == 1) { "无法完成 Download 文件发布。" }
            published = true
            return uri to name
        } finally {
            if (!published) {
                // Delete only the MediaStore row inserted by this operation.
                runCatching { resolver.delete(uri, null, null) }
            }
        }
    }

    private suspend fun exportToLegacyDownloads(source: File, baseName: String): Pair<Uri, String> {
        val directory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("无法访问公共 Download 文件夹。")
        }
        val outputFile = collisionSafeFile(directory, baseName)
        var completed = false
        try {
            source.inputStream().use { input ->
                outputFile.outputStream().use { copyCancellable(input, it) }
            }
            completed = true
            return Uri.fromFile(outputFile) to outputFile.name
        } finally {
            if (!completed) outputFile.delete()
        }
    }

    private suspend fun copyCancellable(input: java.io.InputStream, output: OutputStream) {
        val context = currentCoroutineContext()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            context.ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
        }
        output.flush()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun collisionSafeMediaName(context: Context, collection: Uri, name: String): String {
        val resolver = context.contentResolver
        fun exists(candidate: String): Boolean = resolver.query(
            collection,
            arrayOf(MediaStore.Downloads.DISPLAY_NAME),
            "${MediaStore.Downloads.DISPLAY_NAME} = ?",
            arrayOf(candidate),
            null,
        )?.use { it.moveToFirst() } == true
        return uniqueName(name, ::exists)
    }

    private fun collisionSafeFile(directory: File, name: String): File {
        val (stem, extension) = splitExtension(name)
        for (index in 0..999) {
            val candidateName = if (index == 0) name else "$stem ($index)$extension"
            val candidate = File(directory, candidateName)
            if (candidate.createNewFile()) return candidate
        }
        throw IllegalStateException("Download 文件夹中存在过多同名压缩包。")
    }

    private fun uniqueName(name: String, exists: (String) -> Boolean): String {
        val (stem, extension) = splitExtension(name)
        for (index in 0..999) {
            val candidate = if (index == 0) name else "$stem ($index)$extension"
            if (!exists(candidate)) return candidate
        }
        throw IllegalStateException("Download 文件夹中存在过多同名压缩包。")
    }

    private fun splitExtension(name: String): Pair<String, String> {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
    }

    private fun sanitizeName(input: String): String {
        val cleaned = input.substringAfterLast('/').substringAfterLast('\\').replace(safeName, "_")
        if (!cleaned.endsWith(".zip", ignoreCase = true)) return "FreePPS-module.zip"
        val stem = cleaned.dropLast(4).take(130).ifBlank { "FreePPS-module" }
        return "$stem.zip"
    }

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) null
                else cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            }
}
