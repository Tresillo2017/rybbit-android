package app.rybbitclient.core.ui.glass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.backdropBlur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.unit.dp

/** Space taken by the floating chrome over a screen. Scroll content pads by this so it can pass underneath. */
val LocalChromePadding = compositionLocalOf { PaddingValues() }

private val BLUR_RADIUS = 22.dp
private const val GLASS_ALPHA = 0.68f
private const val EDGE_ALPHA = 0.35f

/**
 * Frosted surface for chrome that floats over scrolling content: blurs whatever is behind it and lays a
 * translucent tint on top. Backdrop blur needs Android 12; older versions get an opaque surface instead.
 */
@Composable
fun Modifier.glass(shape: Shape, outlined: Boolean = true): Modifier {
    val colors = MaterialTheme.colorScheme
    val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val tint = if (blurs) colors.surfaceContainer.copy(alpha = GLASS_ALPHA) else colors.surfaceContainer
    val frosted = if (blurs) {
        backdropBlur { blurRadiusSpec = BlurRadiusSpec.uniform(BLUR_RADIUS); edgeTreatment = BlurredEdgeTreatment(shape) }
    } else {
        this
    }
    val filled = frosted.clip(shape).background(tint)
    return if (outlined) filled.border(1.dp, colors.outlineVariant.copy(alpha = EDGE_ALPHA), shape) else filled
}
