package com.simohypers.limusic.ui.component

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simohypers.limusic.ui.icon.LimusicIcons
import com.simohypers.limusic.ui.icon.ThumbDown
import com.simohypers.limusic.ui.icon.ThumbDownOutlined
import com.simohypers.limusic.viewModel.SharedViewModel
import limusic.composeapp.generated.resources.Res
import limusic.composeapp.generated.resources.dislike
import limusic.composeapp.generated.resources.remove_dislike
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun PlayerDislike(tint: Color = LocalContentColor.current) {
    val player = koinInject<SharedViewModel>()
    val rating by player.playerDislike.collectAsStateWithLifecycle()
    val (id, disliked) = rating ?: return
    val sending by player.sendingDislike.collectAsStateWithLifecycle()
    IconButton(
        modifier = Modifier.size(40.dp),
        enabled = !sending,
        onClick = { player.togglePlayerDislike(id, disliked) },
    ) {
        Icon(
            if (disliked) LimusicIcons.ThumbDown else LimusicIcons.ThumbDownOutlined,
            contentDescription = stringResource(if (disliked) Res.string.remove_dislike else Res.string.dislike),
            tint = if (disliked) MaterialTheme.colorScheme.primary else tint,
            modifier = Modifier.size(22.dp),
        )
    }
}
