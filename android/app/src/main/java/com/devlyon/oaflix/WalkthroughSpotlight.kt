package com.devlyon.oaflix

import android.graphics.RectF
import android.view.ViewGroup
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView

internal data class WalkthroughUi(val session: WalkthroughSession, val revision: Int, val mandatory: Boolean)
@Composable
internal fun currentViewerWalkthrough():WalkthroughUi? {
    var target:android.content.Context=androidx.compose.ui.platform.LocalContext.current
    while(target is android.content.ContextWrapper && target !is MainActivity){
        val base=target.baseContext
        if(base===target)break
        target=base
    }
    return (target as? MainActivity)?.viewerWalkthroughUi
}

/** Attach to the real actionable native control. No fake click or completion. */
@Composable
internal fun Modifier.walkthroughSpotlight(step: String, title: String, instruction: String,
    accent: Int, visible: Boolean = true): Modifier {
    val guide = currentViewerWalkthrough()
    val active = visible && guide?.session?.current == step
    if (!active) return this
    val root = LocalView.current.rootView as? ViewGroup
    var bounds by remember { mutableStateOf<RectF?>(null) }
    val targetAvailable = bounds?.let { !it.isEmpty } == true
    var overlay by remember { mutableStateOf<FeatureSpotlight?>(null) }
    DisposableEffect(active, root, targetAvailable, title, instruction) {
        val session = guide?.session
        if (active && root != null && targetAvailable && session != null) {
            val layer = FeatureSpotlight(root, { bounds }, "${session.number} of ${session.total} · $title", instruction, accent,
                mandatory = guide?.mandatory == true, onSkip = if (guide?.mandatory == true) null else ({ session.skip() })) { session.advance() }
            layer.install(); overlay = layer
            onDispose { layer.remove(); overlay = null }
        } else onDispose {}
    }
    LaunchedEffect(guide?.revision, overlay) { if (guide?.session?.complete == true) overlay?.finishAction() }
    return this.onGloballyPositioned { point ->
        val rect = point.boundsInWindow()
        bounds = RectF(rect.left, rect.top, rect.right, rect.bottom)
    }
}
