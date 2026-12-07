package work.flamme.wouahmail.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.ui.theme.AvatarTintsDark
import work.flamme.wouahmail.ui.theme.AvatarTintsLight
import work.flamme.wouahmail.ui.theme.FontSize
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

/** Up to two initials: "Claire Fontaine" → "CF", "bureau@x.fr" → "B". */
fun avatarInitials(name: String): String {
    val cleaned = name.trim().trim('"', '\'', '(', '<', '>', ')')
    if (cleaned.isEmpty()) return "?"
    val isAddress = cleaned.contains('@') && !cleaned.contains(' ')
    val local = if (isAddress) cleaned.substringBefore('@') else cleaned
    val words = local.split(Regex("[\\s._-]+")).map { w -> w.filter { it.isLetterOrDigit() } }.filter { it.isNotEmpty() }
    if (words.isEmpty()) return "?"
    val letters = if (isAddress) listOf(words[0].take(1)) else listOf(words[0].take(1), if (words.size > 1) words.last().take(1) else "")
    return letters.joinToString("").uppercase()
}

fun avatarTintIndex(name: String): Int {
    var hash = 0
    name.trim().lowercase().codePoints().forEach { hash = hash * 31 + it }
    return Math.floorMod(hash, AvatarTintsLight.size)
}

/** Bitmap from a content:// or file path, decoded off the main thread (null when unreadable). */
@Composable
fun rememberBitmap(uri: String?, maxSize: Int = 512): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, uri) {
        value = if (uri == null) null else withContext(Dispatchers.IO) {
            runCatching {
                val parsed = Uri.parse(uri)
                val open = { if (parsed.scheme == null || parsed.scheme == "file") java.io.File(parsed.path ?: uri).inputStream() else context.contentResolver.openInputStream(parsed)!! }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                open().use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= maxSize && bounds.outHeight / (sample * 2) >= maxSize) sample *= 2
                open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }?.asImageBitmap()
            }.getOrNull()
        }
    }
    return bitmap
}

/** The contact's photo when there is one, otherwise initials on a soft tint; optional counter. */
@Composable
fun Avatar(name: String, size: Dp = 40.dp, imageUri: String? = null, badge: Int = 0, badgeRing: Color = colors.background) {
    Box(Modifier.size(size)) {
        val bitmap = rememberBitmap(imageUri, 256)
        if (bitmap != null && work.flamme.wouahmail.avatars.isLogoPicture(imageUri)) {
            // Logos are drawn to be seen whole: a rounded square on white, nothing cut off.
            val shape = RoundedCornerShape(size * 0.26f)
            Image(
                bitmap, name,
                Modifier.size(size).background(Color.White, shape).clip(shape).border(1.dp, colors.border, shape),
                contentScale = ContentScale.Fit,
            )
        } else if (bitmap != null) {
            Image(bitmap, name, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
        } else {
            val tints = if (colors.isDark) AvatarTintsDark else AvatarTintsLight
            val tint = tints[avatarTintIndex(name)]
            val initials = avatarInitials(name)
            val fs = (size.value * (if (initials.length > 1) 0.36f else 0.42f)).sp
            Box(Modifier.size(size).clip(CircleShape).background(tint.bg), contentAlignment = Alignment.Center) {
                Text(initials, color = tint.fg, fontSize = fs, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp)
            }
        }
        if (badge >= 2) {
            val d = maxOf(18f, size.value * 0.38f).dp
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = d * 0.22f, y = -d * 0.18f)
                    .defaultMinSize(d, d).height(d).clip(CircleShape).background(badgeRing).padding(2.dp)
                    .clip(CircleShape).background(colors.primary).padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (badge > 99) "99+" else badge.toString(), style = badgeNumberStyle((d.value * 0.5f).sp, colors.onPrimary))
            }
        }
    }
}

/**
 * A number centred on its glyphs, not on the font's line box (which leaves
 * room for accents above and descenders below, so digits sit too low).
 */
fun badgeNumberStyle(size: androidx.compose.ui.unit.TextUnit, color: Color) = androidx.compose.ui.text.TextStyle(
    color = color, fontSize = size, fontWeight = FontWeight.Bold, lineHeight = size,
    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
        androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
    ),
)

@Composable
fun Badge(count: Int, max: Int = 99) {
    if (count <= 0) return
    Box(
        Modifier.defaultMinSize(minWidth = 18.dp).height(18.dp).clip(RoundedCornerShape(Radius.pill)).background(colors.unreadBadge).padding(horizontal = Spacing.xs),
        contentAlignment = Alignment.Center,
    ) { Text(if (count > max) "$max+" else count.toString(), style = badgeNumberStyle(FontSize.xs, colors.onPrimary)) }
}

data class BarAction(val icon: ImageVector, val label: String, val tint: Color? = null, val alert: Boolean = false, val onClick: () -> Unit)

/** Android messaging-style top bar: brand title left, icon actions right. */
@Composable
fun AppBar(
    title: String,
    brand: Boolean = false,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: List<BarAction> = emptyList(),
    onTitleClick: (() -> Unit)? = null,
    background: Color = colors.background,
) {
    Row(
        Modifier.fillMaxWidth().background(background).heightIn(min = 58.dp).padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = colors.text) }
        leading?.invoke()
        Column(
            Modifier.weight(1f).let { if (onTitleClick != null) it.clickable(onClick = onTitleClick) else it }
                .padding(start = if (onBack == null && leading == null) Spacing.md else 0.dp),
        ) {
            Text(
                title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (brand) colors.brand else colors.text,
                fontSize = if (brand) 26.sp else FontSize.lg, lineHeight = if (brand) 32.sp else 24.sp,
                fontWeight = if (brand) FontWeight.Bold else FontWeight.SemiBold,
                letterSpacing = if (brand) (-0.6).sp else (-0.2).sp,
            )
            if (subtitle != null) Text(subtitle, style = Type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions.forEach { a ->
            Box {
                IconButton(onClick = a.onClick) { Icon(a.icon, a.label, tint = a.tint ?: colors.text) }
                if (a.alert) Box(Modifier.align(Alignment.TopEnd).offset((-9).dp, 9.dp).size(10.dp).clip(CircleShape).background(background).padding(2.dp).clip(CircleShape).background(colors.danger))
            }
        }
    }
}

@Composable
fun SearchPill(placeholder: String = "Rechercher", onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = Spacing.lg).padding(bottom = Spacing.sm).fillMaxWidth().height(44.dp)
            .clip(RoundedCornerShape(Radius.pill)).background(colors.surfaceAlt).clickable(onClick = onClick).padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(Icons.Default.Search, null, tint = colors.textSecondary, modifier = Modifier.size(22.dp))
        Text(placeholder, style = Type.body, color = colors.textSecondary, maxLines = 1)
    }
}

data class ChipOption<T>(val value: T, val label: String, val count: Int = 0, val icon: ImageVector? = null)

@Composable
fun <T> FilterChips(options: List<ChipOption<T>>, value: T, onChange: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clipScroll().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.lg).padding(bottom = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        options.forEach { o ->
            val selected = o.value == value
            Row(
                Modifier.height(32.dp).clip(RoundedCornerShape(Radius.pill))
                    .background(if (selected) colors.primaryContainer else colors.background)
                    .border(1.dp, if (selected) colors.primaryContainer else colors.border, RoundedCornerShape(Radius.pill))
                    .clickable { onChange(o.value) }.padding(horizontal = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val fg = if (selected) colors.onPrimaryContainer else colors.chipText
                o.icon?.let { Icon(it, null, tint = fg, modifier = Modifier.size(15.dp)) }
                Text(o.label, style = Type.caption, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = fg)
                if (o.count > 0) Text(if (o.count > 999) "999+" else o.count.toString(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) colors.primary else colors.textMuted)
            }
        }
    }
}

@Composable
fun Fab(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(56.dp).shadow(6.dp, RoundedCornerShape(18.dp), ambientColor = Color(0xFF1D2780), spotColor = Color(0xFF1D2780))
            .clip(RoundedCornerShape(18.dp)).background(colors.fab).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = colors.onFab) }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, description: String? = null, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxSize().padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = colors.primary, modifier = Modifier.size(28.dp))
        }
        Text(title, style = Type.subtitle, color = colors.text, textAlign = TextAlign.Center, modifier = Modifier.padding(top = Spacing.sm))
        if (description != null) Text(description, style = Type.body.copy(lineHeight = 21.sp), color = colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 300.dp))
        if (action != null) Box(Modifier.padding(top = Spacing.md)) { action() }
    }
}

@Composable
fun SyncRing(ratio: Float, size: Dp = 44.dp, stroke: Dp = 4.dp, showLabel: Boolean = true) {
    val track = colors.primaryContainer
    val fill = colors.primary
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = stroke.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            drawArc(track, 0f, 360f, false, Offset(s / 2, s / 2), arcSize, style = Stroke(s))
            drawArc(fill, -90f, 360f * ratio.coerceIn(0f, 1f), false, Offset(s / 2, s / 2), arcSize, style = Stroke(s, cap = StrokeCap.Round))
        }
        if (showLabel) Text("${(ratio.coerceIn(0f, 1f) * 100).toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
    }
}

enum class ButtonKind { PRIMARY, SECONDARY, GHOST, DANGER }

@Composable
fun AppButton(label: String, modifier: Modifier = Modifier, kind: ButtonKind = ButtonKind.PRIMARY, icon: ImageVector? = null, enabled: Boolean = true, loading: Boolean = false, onClick: () -> Unit) {
    val (bg, fg) = when (kind) {
        ButtonKind.PRIMARY -> colors.primary to colors.onPrimary
        ButtonKind.SECONDARY -> colors.primaryContainer to colors.onPrimaryContainer
        ButtonKind.GHOST -> Color.Transparent to colors.primary
        ButtonKind.DANGER -> colors.dangerContainer to colors.danger
    }
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(Radius.pill)).background(if (enabled) bg else bg.copy(alpha = 0.5f))
            .clickable(enabled = enabled && !loading, onClick = onClick).padding(horizontal = Spacing.xl),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
    ) {
        if (loading) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
        else icon?.let { Icon(it, null, tint = fg, modifier = Modifier.size(20.dp)) }
        Text(label, color = fg, style = Type.bodySemibold)
    }
}

@Composable
fun Divider(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    Box(modifier.padding(start = inset).fillMaxWidth().height(1.dp).background(colors.separator))
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = Type.label, color = colors.textSecondary, modifier = modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm))
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.press(onClick: () -> Unit, onLongClick: (() -> Unit)? = null) = combinedClickable(onClick = onClick, onLongClick = onLongClick)

@Composable
fun RowScope.Grow() = Spacer(Modifier.weight(1f))
