package work.flamme.wouahmail.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect

/**
 * Clips to `shape` at draw time. Replaces `androidx.compose.ui.draw.clip`, whose
 * graphics layers, reused after a tab switch, could come back with a square outline
 * (round avatars and badges turned square on the phone).
 */
fun Modifier.clip(shape: Shape): Modifier =
    if (shape === RectangleShape) this.drawWithCache { onDrawWithContent { clipRect { this@onDrawWithContent.drawContent() } } }
    else this.drawWithCache {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        onDrawWithContent { clipPath(path) { this@onDrawWithContent.drawContent() } }
    }

/**
 * Keeps a scrolling list inside its bounds. Compose's own scroll clip uses the same
 * reusable graphics layer and could stop clipping: rows then slid over the top bar.
 */
fun Modifier.clipScroll(): Modifier = clip(RectangleShape)
