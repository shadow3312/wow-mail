package work.flamme.wouahmail.core

/**
 * Help for the Gmail app-password onboarding: what the user typed, what Gmail
 * answered, in plain words. No Google API, no permission: only the IMAP replies.
 */
object GmailHelp {
    const val APP_NAME = "Wouah Mail"

    /** A Google app password: 16 letters, shown as « abcd efgh ijkl mnop ». */
    fun normalise(typed: String): String = typed.filterNot { it.isWhitespace() }

    fun isAppPassword(typed: String): Boolean = normalise(typed).let { it.length == 16 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' } }

    /** Digits or symbols: the usual Google password, which must not leave the phone. */
    fun looksLikeAccountPassword(typed: String): Boolean {
        val s = normalise(typed)
        return s.isNotEmpty() && !isAppPassword(s) && s.any { !it.isLetter() }
    }

    /** What to show under the field before connecting; null when it looks right. */
    fun checkBeforeConnect(typed: String): String? {
        val s = normalise(typed)
        return when {
            s.isEmpty() -> null
            isAppPassword(s) -> null
            looksLikeAccountPassword(s) ->
                "Ceci ressemble à votre mot de passe Google habituel. Gmail le refusera : il faut le code de 16 lettres créé à l’étape 3. Par sécurité, Wouah Mail ne l’envoie pas."
            else -> "Un mot de passe d’application Gmail fait 16 lettres. Celui-ci en fait ${s.length} : vérifiez qu’il est copié en entier."
        }
    }

    /** Gmail's IMAP answer (whole cause chain) to a clear instruction. */
    fun explain(serverText: String, typed: String): String {
        val t = serverText.lowercase()
        return when {
            "application-specific password" in t || "app password" in t || "apppassword" in t ->
                "Gmail attend un mot de passe d’application, pas votre mot de passe habituel. Créez-le à l’étape 3, puis collez le code de 16 lettres."
            "not enabled for imap" in t || "imap access is disabled" in t || "imap use" in t ->
                "L’accès IMAP est désactivé pour ce compte. Pour un compte professionnel, c’est votre administrateur qui doit l’autoriser."
            "web login required" in t || "log in via your web browser" in t || "webloginrequired" in t ->
                "Google a bloqué la connexion par précaution. Ouvrez Gmail dans votre navigateur, confirmez que c’est bien vous, puis réessayez."
            "too many" in t || "rate" in t && "limit" in t ->
                "Trop d’essais d’affilée : Gmail bloque quelques minutes. Patientez un peu avant de réessayer."
            "invalid credentials" in t || "authenticationfailed" in t || "auth" in t || "refusé" in t ->
                if (!isAppPassword(typed)) checkBeforeConnect(typed) ?: "Gmail refuse ce code."
                else "Gmail refuse ce code. Il a peut-être été mal copié ou supprimé : créez-en un nouveau à l’étape 3 et collez-le ici. Vérifiez aussi que l’adresse est celle du compte où vous l’avez créé."
            "unknownhost" in t || "unable to resolve" in t || "connexion" in t || "connect" in t || "timeout" in t || "socket" in t ->
                "Impossible de joindre Gmail. Vérifiez votre connexion internet puis réessayez."
            else -> serverText
        }
    }

    /** Google account pages, opened directly on the right account. */
    fun accountUrl(path: String, email: String): String {
        val base = "https://myaccount.google.com/$path"
        val who = email.trim()
        return if ('@' in who) "$base?authuser=${java.net.URLEncoder.encode(who, "UTF-8")}" else base
    }

    /** Google hosts the mail of this domain (Workspace) when its MX points to Google. */
    fun isGoogleMx(mxHosts: List<String>): Boolean = mxHosts.any { h ->
        val host = h.trim().trimEnd('.').lowercase().substringAfterLast(' ')
        host.endsWith("google.com") || host.endsWith("googlemail.com")
    }
}

/** Every message of an error and its causes, for matching the server's words. */
fun Throwable.fullText(): String = generateSequence(this) { e ->
    (e as? javax.mail.MessagingException)?.nextException?.takeIf { it !== e } ?: e.cause?.takeIf { it !== e }
}.take(8).mapNotNull { it.message }.joinToString(" | ")
