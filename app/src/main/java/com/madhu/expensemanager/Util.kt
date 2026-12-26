package com.madhu.expensemanager

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File

private const val MAX_IMPORT_BYTES = 10 * 1024 * 1024 // 10 MB

sealed class ReadTextResult {
    data class Ok(val text: String) : ReadTextResult()
    data object TooLarge : ReadTextResult()
    data object Error : ReadTextResult()
}

fun toast(context: Context, msg: String) {
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}

fun shareText(context: Context, filename: String, text: String, mime: String) {
    try {
        val dir = File(context.cacheDir, "exports")
        // Clear previous plaintext exports so financial snapshots do not accumulate in cache.
        if (dir.exists()) {
            dir.listFiles()?.forEach { old -> runCatching { old.delete() } }
        }
        dir.mkdirs()
        val safeName = File(filename).name.ifEmpty { "export.txt" }
        val file = File(dir, safeName)
        file.writeText(text, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Save or send file"))
    } catch (e: Exception) {
        toast(context, "Export failed: " + (e.message ?: "unknown error"))
    }
}

fun readUriText(context: Context, uri: Uri, maxBytes: Int = MAX_IMPORT_BYTES): ReadTextResult = try {
    val stream = context.contentResolver.openInputStream(uri) ?: return ReadTextResult.Error
    stream.use { input ->
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return ReadTextResult.TooLarge
            out.write(buffer, 0, read)
        }
        ReadTextResult.Ok(out.toString(Charsets.UTF_8.name()))
    }
} catch (e: Exception) {
    ReadTextResult.Error
}
