package com.classicmoments.studio

import android.content.Context
import com.classicmoments.albums.PhotoCutout
import java.io.File

internal object PhotoCutoutFiles {
    fun directory(context: Context) = File(context.cacheDir, "photo-cutouts").apply { check(mkdirs() || isDirectory) }
    fun file(context: Context, name: String): File {
        PhotoCutout(name) // Validates the basename before resolving it.
        return File(directory(context), name)
    }
    fun prune(context: Context) {
        directory(context).listFiles()?.filter { it.isFile && System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
    }
}
