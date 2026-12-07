package work.flamme.wouahmail.ui.screens

import android.accounts.AccountManager
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.core.GmailHelp
import work.flamme.wouahmail.ui.components.TextInput
import work.flamme.wouahmail.ui.components.clip
import work.flamme.wouahmail.ui.openLink
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

/**
 * Gmail without Google sign-in: four guided steps to an app password. Links open
 * the right Google account, the phone's accounts prefill the address, the code is
 * pasted in one tap and the usual Google password never leaves the phone.
 */
@Composable
internal fun GmailSteps(
    email: String,
    onEmail: (String) -> Unit,
    onEmailDone: () -> Unit,
    password: String,
    onPassword: (String) -> Unit,
) {
    val context = LocalContext.current
    var showPassword by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    // Workspace: the company's admin may have turned app passwords off.
    var workspace by remember { mutableStateOf(false) }
    val domain = email.trim().lowercase().substringAfter('@', "")
    LaunchedEffect(domain) {
        workspace = false
        if (domain.contains('.') && domain != "gmail.com" && domain != "googlemail.com") {
            delay(600)
            workspace = withContext(Dispatchers.IO) { runCatching { GmailHelp.isGoogleMx(mxHosts(domain)) }.getOrDefault(false) }
        }
    }
    // The phone's Google accounts, through the system chooser (no permission).
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.let { onEmail(it); onEmailDone() }
    }
    // Back from Google's page: offer to paste when the clipboard holds text (read only on tap).
    var clipHasText by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val check = { clipHasText = clipboardHasText(context) }
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) check() }
        lifecycle.addObserver(observer)
        check()
        onDispose { lifecycle.removeObserver(observer) }
    }
    var pasteHint by remember { mutableStateOf<String?>(null) }
    val warning = GmailHelp.checkBeforeConnect(password)

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(colors.primaryContainer).padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Timer, null, tint = colors.primary, modifier = Modifier.size(20.dp))
            Text(
                "Environ 2 minutes. Google n’accepte pas votre mot de passe habituel dans une app : on crée un code réservé à Wouah Mail, révocable à tout moment.",
                Modifier.weight(1f), style = Type.caption, color = colors.onPrimaryContainer,
            )
        }

        Step(1, "Votre adresse Gmail") {
            TextInput(email, onEmail, Modifier.fillMaxWidth(), placeholder = "nom@gmail.com",
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false))
            Action(Icons.Default.AccountCircle, "Choisir un compte du téléphone") {
                runCatching { chooser.launch(AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null)) }
            }
            if (workspace) Hint(Icons.Outlined.Business, "Compte professionnel Google Workspace. Si les mots de passe d’application n’apparaissent pas à l’étape 3, votre administrateur les a désactivés : demandez-lui de les autoriser.")
        }

        Step(2, "Activer la validation en deux étapes") {
            StepText("Obligatoire pour créer le code. Déjà activée ? Passez directement à l’étape 3.")
            Action(null, "Ouvrir la validation en deux étapes") { openLink(context, GmailHelp.accountUrl("signinoptions/twosv", email)) }
        }

        Step(3, "Créer le mot de passe d’application") {
            StepText("Donnez-lui un nom, puis touchez « Créer ». Si Google répond « Le paramètre recherché n’est pas disponible », c’est que l’étape 2 n’est pas encore faite.")
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Text(GmailHelp.APP_NAME, Modifier.clip(RoundedCornerShape(Radius.sm)).background(colors.surface).padding(horizontal = Spacing.sm, vertical = 4.dp),
                    style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.text)
                Action(Icons.Default.ContentCopy, if (copied) "Nom copié" else "Copier le nom") { copyText(context, GmailHelp.APP_NAME); copied = true }
            }
            Action(null, "Créer le mot de passe d’application") { openLink(context, GmailHelp.accountUrl("apppasswords", email)) }
        }

        Step(4, "Coller le code de 16 lettres") {
            TextInput(password, { onPassword(it); pasteHint = null }, Modifier.fillMaxWidth(), placeholder = "abcd efgh ijkl mnop",
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                visual = if (showPassword) VisualTransformation.None else PasswordVisualTransformation()) {
                Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (showPassword) "Masquer le code" else "Afficher le code",
                    tint = colors.textMuted, modifier = Modifier.size(22.dp).clickable { showPassword = !showPassword })
            }
            if (clipHasText) Action(Icons.Default.ContentPaste, "Coller le code copié") {
                val text = readClipboard(context)
                if (text != null && GmailHelp.isAppPassword(text)) { onPassword(GmailHelp.normalise(text)); pasteHint = null }
                else pasteHint = "Le texte copié n’est pas un code de 16 lettres. Copiez le code affiché par Google, puis réessayez."
            }
            (pasteHint ?: warning)?.let { Hint(Icons.Outlined.Info, it, danger = true) }
        }
    }
}

@Composable
private fun Step(number: Int, title: String, content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
            Text("$number", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.onPrimary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(title, style = Type.bodySemibold, color = colors.text)
            content()
        }
    }
}

@Composable
private fun StepText(text: String) = Text(text, style = Type.caption, color = colors.textSecondary)

@Composable
private fun Action(icon: androidx.compose.ui.graphics.vector.ImageVector?, label: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(Radius.pill)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = colors.link, modifier = Modifier.size(18.dp))
        Text(if (icon == null) "$label ›" else label, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.link)
    }
}

@Composable
private fun Hint(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, danger: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(if (danger) colors.dangerContainer else colors.surfaceAlt).padding(Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Icon(icon, null, tint = if (danger) colors.danger else colors.textSecondary, modifier = Modifier.size(18.dp))
        Text(text, style = Type.caption, color = colors.text)
    }
}

private fun clipboard(context: Context) = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

/** Only the description: no « pasted from clipboard » notice, nothing read. */
private fun clipboardHasText(context: Context): Boolean = runCatching {
    clipboard(context)?.primaryClipDescription?.let { it.hasMimeType("text/*") } == true
}.getOrDefault(false)

private fun readClipboard(context: Context): String? = runCatching {
    clipboard(context)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}.getOrNull()

private fun copyText(context: Context, text: String) {
    runCatching { clipboard(context)?.setPrimaryClip(ClipData.newPlainText("Nom", text)) }
}

/** MX hosts of a domain over DNS-over-HTTPS (Android has no MX lookup). */
private fun mxHosts(domain: String): List<String> {
    val c = java.net.URL("https://cloudflare-dns.com/dns-query?name=$domain&type=MX").openConnection() as java.net.HttpURLConnection
    c.connectTimeout = 5000; c.readTimeout = 5000
    c.setRequestProperty("Accept", "application/dns-json")
    return try {
        if (c.responseCode != 200) return emptyList()
        val answers = org.json.JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("Answer") ?: return emptyList()
        (0 until answers.length()).map { answers.getJSONObject(it).optString("data") }
    } finally { c.disconnect() }
}
