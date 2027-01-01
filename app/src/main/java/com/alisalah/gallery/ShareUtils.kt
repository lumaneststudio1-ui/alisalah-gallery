package com.alisalah.gallery

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.alisalah.gallery.data.PhotoItem

fun sharePhotos(context: Context, items: List<PhotoItem>) {
    if (items.isEmpty()) return
    val shareable = items.filterNot { it.isRootFile }
    if (shareable.isEmpty()) {
        Toast.makeText(
            context,
            "صور وضع الروت لا يمكن مشاركتها مباشرة — احفظ الصورة ضمن المعرض أولاً",
            Toast.LENGTH_LONG
        ).show()
        return
    }
    if (shareable.size != items.size) {
        Toast.makeText(
            context,
            "تم استثناء صور وضع الروت من المشاركة",
            Toast.LENGTH_SHORT
        ).show()
    }
    runCatching {
        val uris = ArrayList<Uri>(shareable.size)
        shareable.forEach { uris.add(Uri.parse(it.uri)) }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = shareable.first().mimeType.ifBlank { "image/*" }
                putExtra(Intent.EXTRA_STREAM, uris.first())
                putExtra(Intent.EXTRA_SUBJECT, shareable.first().displayName)
                clipData = ClipData.newRawUri(shareable.first().displayName, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                putExtra(Intent.EXTRA_SUBJECT, "صور من معرضي")
                val clip = ClipData.newRawUri("صور", uris.first())
                for (i in 1 until uris.size) clip.addItem(ClipData.Item(uris[i]))
                clipData = clip
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(intent, "مشاركة ${shareable.size} صورة")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }.onFailure {
        Toast.makeText(context, "تعذرت المشاركة", Toast.LENGTH_SHORT).show()
    }
}

fun sharePdfDocument(context: Context, uri: Uri, mimeType: String?, displayName: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType?.takeIf { it.isNotBlank() } ?: "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, displayName)
            clipData = ClipData.newRawUri(displayName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "مشاركة الملف")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }.onFailure {
        Toast.makeText(context, "تعذرت المشاركة", Toast.LENGTH_SHORT).show()
    }
}
