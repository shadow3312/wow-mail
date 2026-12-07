package work.flamme.wouahmail.core

/** Notification rule matching: the most specific enabled rule wins. */
data class RuleContext(val senderAddress: String, val subject: String, val isVip: Boolean = false)

data class RuleDecision(
    val notify: Boolean,
    val soundId: String?,
    val vibrationMode: VibrationMode,
    val specificity: Int,
    val matchedRuleId: String?,
    val reason: String,
)

fun ruleSpecificity(type: RuleMatchType) = when (type) {
    RuleMatchType.SENDER -> 5
    RuleMatchType.VIP -> 4
    RuleMatchType.DOMAIN -> 3
    RuleMatchType.SUBJECT -> 2
    RuleMatchType.ALL -> 1
}

private fun matchLabel(type: RuleMatchType) = when (type) {
    RuleMatchType.SENDER -> "expéditeur"
    RuleMatchType.DOMAIN -> "domaine"
    RuleMatchType.SUBJECT -> "objet"
    RuleMatchType.VIP -> "VIP"
    RuleMatchType.ALL -> "globale"
}

fun matchRule(rule: NotificationRule, ctx: RuleContext): Boolean = when (rule.matchType) {
    RuleMatchType.SENDER -> isSameAddress(ctx.senderAddress, rule.matchValue)
    RuleMatchType.DOMAIN -> {
        val expected = rule.matchValue.trim().removePrefix("@").lowercase()
        expected.isNotEmpty() && extractDomain(ctx.senderAddress) == expected
    }
    RuleMatchType.SUBJECT -> ctx.subject.lowercase().contains(rule.matchValue.trim().lowercase())
    RuleMatchType.VIP -> ctx.isVip
    RuleMatchType.ALL -> true
}

fun evaluateRules(rules: List<NotificationRule>, ctx: RuleContext, defaultSound: String?, defaultVibration: VibrationMode): RuleDecision {
    var winner: NotificationRule? = null
    var specificity = 0
    for (rule in rules) {
        if (!rule.enabled || !matchRule(rule, ctx)) continue
        val candidate = ruleSpecificity(rule.matchType)
        val w = winner
        if (w == null || candidate > specificity || (candidate == specificity && rule.createdAt > w.createdAt)) {
            winner = rule
            specificity = candidate
        }
    }
    val w = winner ?: return RuleDecision(true, defaultSound, defaultVibration, 0, null, "Réglages par défaut")
    if (w.action == RuleAction.SILENT) {
        return RuleDecision(false, null, VibrationMode.NONE, specificity, w.id, "Silencieux via règle ${matchLabel(w.matchType)}")
    }
    return RuleDecision(true, w.soundId ?: defaultSound, w.vibrationMode, specificity, w.id, "Règle ${matchLabel(w.matchType)} appliquée")
}
