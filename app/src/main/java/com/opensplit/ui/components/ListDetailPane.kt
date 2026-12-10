package com.opensplit.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Side-by-side list and detail on expanded widths; the list alone on narrower windows,
 * where callers open the detail full screen instead.
 */
@Composable
fun <T : Any> ListDetailPane(
    wide: Boolean,
    detailKey: T?,
    list: @Composable () -> Unit,
    detail: @Composable (T) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    if (!wide) { list(); return }
    Row(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(0.42f).fillMaxHeight()) { list() }
        VerticalDivider()
        Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
            AnimatedContent(
                targetState = detailKey,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "detailPane"
            ) { key ->
                if (key != null) detail(key) else DetailPlaceholder(placeholder)
            }
        }
    }
}

@Composable
private fun DetailPlaceholder(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
