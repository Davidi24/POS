package com.saporini.mobile_desktop.core.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
actual fun PlatformVerticalScrollbar(state: ScrollState, modifier: Modifier) =
    VerticalScrollbar(adapter = rememberScrollbarAdapter(state), modifier = modifier)

@Composable
actual fun PlatformSolidScrollbar(state: ScrollState, modifier: Modifier) =
    VerticalScrollbar(adapter = rememberScrollbarAdapter(state), modifier = modifier,
        style = androidx.compose.foundation.defaultScrollbarStyle().copy(
            unhoverColor = androidx.compose.ui.graphics.Color(0xFFB4B7B1),
            hoverColor = androidx.compose.ui.graphics.Color(0xFF8A8D87)))

@Composable
actual fun PlatformVerticalScrollbar(state: LazyListState, modifier: Modifier) =
    VerticalScrollbar(adapter = rememberScrollbarAdapter(state), modifier = modifier)

actual val PlatformScrollbarRoom: Dp = 10.dp
