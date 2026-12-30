package dev.alpharemote.app.camera

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

object TransferStore {
    fun save(context: Context, name: String, mime: String, bytes: ByteArray): String {
        val safeName = name.replace(Regex("[\\\\/]+"), "_").ifBlank { "transfer.bin" }
        val movie = mime.startsWith("video/") || safeName.endsWith(".mp4", ignoreCase = true)
        if (Build.VERSION.SDK_INT >= 29) {
            val collection = if (movie) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, if (movie) "video/mp4" else "image/jpeg")
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    if (movie) "${Environment.DIRECTORY_MOVIES}/Alpha Remote" else "${Environment.DIRECTORY_PICTURES}/Alpha Remote",
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(collection, values)
                ?: throw SonyCameraException("The phone could not create a file for $safeName.")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw SonyCameraException("The phone could not write $safeName.")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri.toString()
        }

        val folder = File(
            Environment.getExternalStoragePublicDirectory(
                if (movie) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES,
            ),
            "Alpha Remote",
        )
        if (!folder.exists() && !folder.mkdirs()) {
            throw SonyCameraException("The phone could not open the Alpha Remote folder.")
        }
        val file = File(folder, safeName)
        file.writeBytes(bytes)
        return file.absolutePath
    }
}
