package com.ankitpolar.pcdrop

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream

class MobileStorage(context: Context) {
    private val resolver = context.contentResolver

    fun sharedFile(idx: Int, uri: Uri): SharedFile {
        var name = "file_$idx"
        var size = -1L
        resolver.query(uri, null, null, null, null)?.use { c ->
            val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
            if (c.moveToFirst()) {
                if (nameIdx >= 0) name = c.getString(nameIdx) ?: name
                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
            }
        }
        return SharedFile(idx.toString(), safeName(name), size) {
            checkNotNull(resolver.openInputStream(uri)) { "Cannot open $name" }
        }
    }

    private fun safeName(name: String) = name.substringAfterLast('/').substringAfterLast('\\')
        .filterNot { it.isISOControl() }.trim().takeUnless { it.isEmpty() || it == "." || it == ".." }
        ?: "received.bin"

    fun save(file: IncomingFile, input: InputStream) {
        val name = safeName(file.name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Just Drop it")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
            try {
                checkNotNull(resolver.openOutputStream(uri)).use { copyExactly(input, it, file.size) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                check(resolver.update(uri, values, null, null) == 1)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Just Drop it")
            dir.mkdirs()
            val base = File(dir, name)
            var dest = base
            var n = 1
            while (!dest.createNewFile()) {
                val suffix = if (base.extension.isEmpty()) "" else "." + base.extension
                dest = File(dir, "${base.nameWithoutExtension} (${n++})$suffix")
            }
            try {
                dest.outputStream().use { copyExactly(input, it, file.size) }
            } catch (e: Exception) {
                dest.delete()
                throw e
            }
        }
    }
}
