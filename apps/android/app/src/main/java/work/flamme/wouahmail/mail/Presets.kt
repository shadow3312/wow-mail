package work.flamme.wouahmail.mail

/**
 * Mail services reachable over IMAP/SMTP, with their settings and how to get
 * an app password (Gmail included: no Google OAuth, no verification needed).
 */
data class MailServicePreset(
    val id: String,
    val name: String,
    val domains: List<String>,
    val imap: ServerSettings,
    val smtp: ServerSettings,
    val appPasswordRequired: Boolean,
    val appPasswordUrl: String? = null,
    val hint: String? = null,
    val color: Long,
    val monogram: String,
)

private fun ssl(host: String, port: Int = 993) = ServerSettings(host, port, Security.SSL)
private fun starttls(host: String, port: Int = 587) = ServerSettings(host, port, Security.STARTTLS)

val GMAIL = MailServicePreset(
    id = "gmail", name = "Gmail", domains = listOf("gmail.com", "googlemail.com"),
    imap = ssl("imap.gmail.com"), smtp = ssl("smtp.gmail.com", 465),
    appPasswordRequired = true, appPasswordUrl = "https://myaccount.google.com/apppasswords",
    hint = "Compte Google › Sécurité › Mots de passe des applications", color = 0xFFEA4335, monogram = "G",
)

val MAIL_SERVICES = listOf(
    GMAIL,
    MailServicePreset("yahoo", "Yahoo Mail", listOf("yahoo.com", "yahoo.fr", "ymail.com", "rocketmail.com"), ssl("imap.mail.yahoo.com"), ssl("smtp.mail.yahoo.com", 465), true, "https://login.yahoo.com/account/security/app-passwords", "Sécurité du compte › Mot de passe d’application", 0xFF6001D2, "Y!"),
    MailServicePreset("icloud", "iCloud Mail", listOf("icloud.com", "me.com", "mac.com"), ssl("imap.mail.me.com"), starttls("smtp.mail.me.com"), true, "https://account.apple.com/account/manage", "Connexion et sécurité › Mots de passe pour app", 0xFF0A84FF, ""),
    MailServicePreset("orange", "Orange", listOf("orange.fr", "wanadoo.fr"), ssl("imap.orange.fr"), ssl("smtp.orange.fr", 465), false, color = 0xFFFF7900, monogram = "O"),
    MailServicePreset("free", "Free", listOf("free.fr"), ssl("imap.free.fr"), ssl("smtp.free.fr", 465), false, color = 0xFFCD1E25, monogram = "F"),
    MailServicePreset("sfr", "SFR", listOf("sfr.fr", "neuf.fr", "cegetel.net"), ssl("imap.sfr.fr"), ssl("smtp.sfr.fr", 465), false, color = 0xFFE2001A, monogram = "SFR"),
    MailServicePreset("laposte", "La Poste", listOf("laposte.net"), ssl("imap.laposte.net"), ssl("smtp.laposte.net", 465), false, color = 0xFFFFC90E, monogram = "LP"),
    MailServicePreset("gmx", "GMX", listOf("gmx.fr", "gmx.com", "gmx.net", "gmx.de"), ssl("imap.gmx.net"), starttls("mail.gmx.net"), false, hint = "Activez l’accès IMAP dans les paramètres GMX", color = 0xFF1C449B, monogram = "GMX"),
    MailServicePreset("zoho", "Zoho Mail", listOf("zoho.com", "zohomail.com", "zoho.eu"), ssl("imap.zoho.eu"), ssl("smtp.zoho.eu", 465), false, hint = "Activez l’accès IMAP dans Zoho Mail", color = 0xFFE42527, monogram = "Z"),
    MailServicePreset("fastmail", "Fastmail", listOf("fastmail.com", "fastmail.fm"), ssl("imap.fastmail.com"), ssl("smtp.fastmail.com", 465), true, "https://app.fastmail.com/settings/security/devicekeys", "Paramètres › Confidentialité et sécurité › Mots de passe d’app", 0xFF0067B9, "FM"),
    MailServicePreset("ovh", "OVHcloud", emptyList(), ssl("ssl0.ovh.net"), ssl("ssl0.ovh.net", 465), false, hint = "Pour une adresse sur votre propre domaine hébergé chez OVH", color = 0xFF123F6D, monogram = "OVH"),
)

/** Shown greyed out with « Bientôt disponible » (Microsoft requires its own sign-in). */
data class ComingSoon(val id: String, val name: String, val color: Long, val monogram: String)

val COMING_SOON_SERVICES = listOf(
    ComingSoon("outlook", "Outlook / Hotmail", 0xFF0078D4, "O"),
    ComingSoon("microsoft365", "Microsoft 365", 0xFFD83B01, "M"),
)

fun domainOf(email: String) = email.trim().lowercase().substringAfter('@', "")
fun presetForAddress(email: String) = MAIL_SERVICES.firstOrNull { domainOf(email) in it.domains }
fun presetById(id: String?) = MAIL_SERVICES.firstOrNull { it.id == id }
fun isMicrosoftAddress(email: String) = Regex("^(outlook|hotmail|live|msn)\\.[a-z.]+$").matches(domainOf(email))

fun guessSettings(email: String): Pair<ServerSettings, ServerSettings> {
    val domain = domainOf(email)
    return ssl("imap.$domain") to ssl("smtp.$domain", 465)
}
