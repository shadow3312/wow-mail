package work.flamme.wouahmail.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import work.flamme.wouahmail.WouahApp
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

enum class PermissionId { NOTIFICATIONS, BATTERY, CONTACTS }

data class PermissionState(
    val id: PermissionId, val label: String, val description: String, val icon: ImageVector,
    val granted: Boolean, val vital: Boolean,
)

fun readPermissions(context: Context, realtimeOn: Boolean): List<PermissionState> {
    val notifications = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val battery = runCatching { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(true)
    val contacts = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    return listOf(
        PermissionState(PermissionId.NOTIFICATIONS, "Notifications", "Être prévenu à l’arrivée d’un mail", Icons.Default.NotificationsActive, notifications, true),
        PermissionState(PermissionId.BATTERY, "Batterie sans restriction", "Empêche Android de couper la réception en arrière-plan", Icons.Default.BatteryChargingFull, battery, realtimeOn),
        PermissionState(PermissionId.CONTACTS, "Contacts", "Affiche le nom et la photo de vos contacts", Icons.Default.Contacts, contacts, false),
    )
}

class PermissionsHandle(val states: List<PermissionState>, val missingVital: Boolean, val request: (PermissionId) -> Unit)

/** Live permission states, re-read when the app comes back to the foreground. */
@SuppressLint("BatteryLife")
@Composable
fun rememberPermissions(realtimeOn: Boolean): PermissionsHandle {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        tick++
        if (granted) {
            val app = context.applicationContext as WouahApp
            app.mail.contacts.refresh()
            app.mail.refreshNames()
        }
    }
    val states = remember(tick, realtimeOn) { readPermissions(context, realtimeOn) }
    return PermissionsHandle(states, states.any { it.vital && !it.granted }) { id ->
        when (id) {
            PermissionId.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            PermissionId.CONTACTS -> launcher.launch(Manifest.permission.READ_CONTACTS)
            PermissionId.BATTERY -> runCatching {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
            }.onFailure { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }
}

/** One card per permission: what it is for, its state, and a button to grant it. */
@Composable
fun PermissionList(states: List<PermissionState>, onRequest: (PermissionId) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        states.forEach { s ->
            val missingVital = !s.granted && s.vital
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(colors.card).border(1.dp, colors.separator, RoundedCornerShape(Radius.md)).padding(Spacing.md),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(if (s.granted) colors.primaryContainer else if (missingVital) colors.dangerContainer else colors.surfaceAlt),
                    contentAlignment = Alignment.Center,
                ) { Icon(s.icon, null, tint = if (s.granted) colors.primary else if (missingVital) colors.danger else colors.textSecondary, modifier = Modifier.size(22.dp)) }
                Column(Modifier.weight(1f)) {
                    // One text so « essentiel » wraps with the label instead of being squeezed.
                    val muted = colors.textMuted
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append(s.label)
                            if (s.vital) {
                                pushStyle(androidx.compose.ui.text.SpanStyle(fontSize = Type.caption.fontSize, fontWeight = FontWeight.SemiBold, color = muted))
                                append("\u00A0\u00A0·\u00A0essentiel")
                                pop()
                            }
                        },
                        style = Type.bodySemibold, color = colors.text,
                    )
                    Text(s.description, style = Type.caption, color = colors.textSecondary)
                }
                if (s.granted) {
                    Row(Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.surfaceAlt).padding(horizontal = Spacing.sm, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Check, null, tint = colors.success, modifier = Modifier.size(16.dp))
                        Text("Accordée", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.success)
                    }
                } else {
                    Text("Autoriser", Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.primary).clickable { onRequest(s.id) }.padding(horizontal = Spacing.md, vertical = 6.dp),
                        style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.onPrimary)
                }
            }
        }
    }
}
