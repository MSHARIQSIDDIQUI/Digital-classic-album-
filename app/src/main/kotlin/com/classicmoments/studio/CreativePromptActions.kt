package com.classicmoments.studio

import android.content.*
import android.net.Uri
import androidx.core.content.IntentCompat
import com.classicmoments.albums.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal object CreativePromptActions {
    fun copy(context: Context, prompt: String) {
        require(prompt.isNotBlank())
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("Creative reference prompt", prompt))
    }
    suspend fun share(context: Context, original: AlbumMedia, source: File,
        reference: CreativeReference?, referenceFile: File?, prompt: String, kind: String): Intent = withContext(Dispatchers.IO) {
        require(kind in listOf("original", "reference", "both"))
        val intents = mutableListOf<Intent>()
        if (kind != "reference") intents += if (original.isVideo) VideoExport.share(context, source, original) else PhotoExport.share(context, source, original)
        if (kind != "original") {
            requireNotNull(reference); requireNotNull(referenceFile); require(referenceFile.isFile)
            val media = AlbumMedia(referenceFile.nameWithoutExtension, "Style reference.${referenceFile.extension}", reference.mimeType,
                referenceFile.name, referenceFile.length(), 0)
            intents += if (reference.isVideo) VideoExport.share(context, referenceFile, media) else PhotoExport.share(context, referenceFile, media)
        }
        if (intents.size == 1) return@withContext intents.single().apply { putExtra(Intent.EXTRA_TEXT, prompt) }
        val uris = ArrayList(intents.map { requireNotNull(IntentCompat.getParcelableExtra(it, Intent.EXTRA_STREAM, Uri::class.java)) })
        val type = if (!original.isVideo && reference?.isVideo != true) "image/*" else if (original.isVideo && reference?.isVideo == true) "video/*" else "*/*"
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            this.type = type; putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris); putExtra(Intent.EXTRA_TEXT, prompt)
            clipData = ClipData("Original and reference", arrayOf(type), ClipData.Item(uris[0])).apply { addItem(ClipData.Item(uris[1])) }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
