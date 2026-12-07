package work.flamme.wouahmail.ui.components

import work.flamme.wouahmail.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

/** Rounded text input with a placeholder (forms, compose, search). */
@Composable
fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    visual: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    bordered: Boolean = true,
    background: Color = colors.surface,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.let { if (bordered) it.clip(RoundedCornerShape(Radius.md)).background(background).border(1.dp, colors.border, RoundedCornerShape(Radius.md)) else it }
            .padding(horizontal = if (bordered) Spacing.md else 0.dp, vertical = if (bordered) Spacing.md else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = Type.body, color = colors.textMuted)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth(), textStyle = Type.body.copy(color = colors.text),
                cursorBrush = SolidColor(colors.primary), keyboardOptions = keyboard, visualTransformation = visual, singleLine = singleLine,
            )
        }
        trailing?.invoke()
    }
}

@Composable
fun Field(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.textSecondary)
        content()
    }
}

@Composable
fun Notice(icon: ImageVector, text: String, background: Color = colors.surfaceAlt, tint: Color = colors.textSecondary, content: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(background).padding(Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (text.isNotEmpty()) Text(text, style = Type.caption, color = tint)
            content?.invoke()
        }
    }
}

/** Card with rounded corners on the grouped background (settings, forms). */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.lg)).background(colors.card).border(1.dp, colors.separator, RoundedCornerShape(Radius.lg))) { content() }
}

private val LOGOS = mapOf(
    "svc_fastmail" to R.drawable.svc_fastmail,
    "svc_free" to R.drawable.svc_free,
    "svc_free_wide" to R.drawable.svc_free_wide,
    "svc_gmail" to R.drawable.svc_gmail,
    "svc_gmx" to R.drawable.svc_gmx,
    "svc_gmx_wide" to R.drawable.svc_gmx_wide,
    "svc_icloud" to R.drawable.svc_icloud,
    "svc_laposte" to R.drawable.svc_laposte,
    "svc_laposte_wide" to R.drawable.svc_laposte_wide,
    "svc_microsoft365" to R.drawable.svc_microsoft365,
    "svc_orange" to R.drawable.svc_orange,
    "svc_outlook" to R.drawable.svc_outlook,
    "svc_ovh" to R.drawable.svc_ovh,
    "svc_ovh_wide" to R.drawable.svc_ovh_wide,
    "svc_sfr" to R.drawable.svc_sfr,
    "svc_yahoo" to R.drawable.svc_yahoo,
    "svc_yahoo_wide" to R.drawable.svc_yahoo_wide,
    "svc_zoho" to R.drawable.svc_zoho,
    "svc_zoho_wide" to R.drawable.svc_zoho_wide,
)

private fun logoRes(name: String) = LOGOS[name] ?: 0

/** The service's real logo on a white rounded tile (or a coloured monogram). */
@Composable
fun ServiceLogo(id: String, color: Long, monogram: String, size: Dp = 44.dp, muted: Boolean = false, wide: Boolean = false) {
    val wordmark = if (wide) logoRes("svc_${id}_wide") else 0
    val square = logoRes("svc_$id")
    val width = if (wide) size * 2.4f else size
    Box(
        Modifier.width(width).height(size).alpha(if (muted) 0.45f else 1f).clip(RoundedCornerShape(size * 0.24f))
            .background(if (wordmark != 0 || square != 0) Color.White else Color(color)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            wordmark != 0 -> Image(painterResource(wordmark), null, Modifier.width(width).height(size), contentScale = ContentScale.Fit)
            square != 0 -> Image(painterResource(square), null, Modifier.size(size * 0.8f), contentScale = ContentScale.Fit)
            else -> Text(monogram, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * if (monogram.length > 2) 0.28f else 0.4f).sp)
        }
    }
}
