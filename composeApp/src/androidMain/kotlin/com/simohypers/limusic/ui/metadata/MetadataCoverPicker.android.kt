package com.simohypers.limusic.ui.metadata

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import android.util.Base64

@Composable
actual fun rememberMetadataCoverPicker(onResult: (String?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val encoded = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = context.contentResolver
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong()*bounds.outHeight <= 64_000_000)
                    var sample = 1
                    while (maxOf(bounds.outWidth,bounds.outHeight)/sample > 1440) sample *= 2
                    val bitmap = resolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample })
                    } ?: error("Invalid image")
                    try {
                        val edge = minOf(bitmap.width,bitmap.height)
                        val crop = Bitmap.createBitmap(bitmap,(bitmap.width-edge)/2,(bitmap.height-edge)/2,edge,edge)
                        try {
                            val size = minOf(720,edge)
                            val scaled = Bitmap.createScaledBitmap(crop,size,size,true)
                            try {
                                val out = ByteArrayOutputStream()
                                require(scaled.compress(Bitmap.CompressFormat.JPEG,88,out))
                                val bytes=out.toByteArray()
                                require(bytes.size <= 2*1024*1024)
                                Base64.encodeToString(bytes,Base64.NO_WRAP)
                            } finally { if (scaled !== crop) scaled.recycle() }
                        } finally { if (crop !== bitmap) crop.recycle() }
                    } finally { bitmap.recycle() }
                }.getOrNull()
            }
            callback(encoded)
        }
    }
    return { launcher.launch("image/*") }
}
