package com.classicmoments.studio

import android.content.Context
import java.io.File
import java.util.UUID

object CaptureStaging {
    fun directory(context: Context, albumId: String): File = File(context.filesDir,
        "pending-captures/${UUID.nameUUIDFromBytes(albumId.toByteArray(Charsets.UTF_8))}")
}
