package com.simohypers.limusic.ui.metadata

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simohypers.limusic.domain.data.model.metadata.MirrorTrack
import com.simohypers.limusic.domain.data.model.metadata.parseMetadataMirror
import com.simohypers.limusic.domain.manager.DataStoreManager
import org.koin.compose.koinInject
import kotlin.io.encoding.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn

data class MirrorDisplay(
    val source: String = "",
    val revision: String = "",
    val tracks: Map<String, MirrorTrack> = emptyMap(),
    val covers: Map<String, String> = emptyMap(),
)
val LocalMetadataMirror = staticCompositionLocalOf { MirrorDisplay() }

@Composable
fun ProvideMetadataMirror(content: @Composable () -> Unit) {
    val store = koinInject<DataStoreManager>()
    val displayFlow = remember(store) {
        store.metadataMirror.map { raw ->
            parseMetadataMirror(raw)?.let { MirrorDisplay(it.source, it.revision, it.tracks, it.covers) } ?: MirrorDisplay()
        }.flowOn(Dispatchers.Default)
    }
    val map by displayFlow.collectAsStateWithLifecycle(initialValue = MirrorDisplay())
    CompositionLocalProvider(LocalMetadataMirror provides map, content = content)
}

@Composable
fun mirrorCover(id: String?, fallback: String?): Any? {
    val covers = LocalMetadataMirror.current.covers
    val cover = id?.let { covers[it] }
    return remember(cover, fallback) { cover?.let { runCatching { Base64.decode(it) }.getOrNull() } ?: fallback }
}

/** A local JPEG takes precedence over its catalog URL. Never pin the replacement to the
 * catalog cache key: editing the image must not resurrect the old cover from Coil. */
fun coil3.request.ImageRequest.Builder.coverData(model: Any?, urlKey: String? = model as? String): coil3.request.ImageRequest.Builder {
    data(model)
    if (model is ByteArray) {
        diskCachePolicy(coil3.request.CachePolicy.DISABLED)
        memoryCachePolicy(coil3.request.CachePolicy.DISABLED)
        diskCacheKey(null)
    } else {
        diskCachePolicy(coil3.request.CachePolicy.ENABLED)
        if (urlKey != null) diskCacheKey(urlKey)
    }
    return this
}
