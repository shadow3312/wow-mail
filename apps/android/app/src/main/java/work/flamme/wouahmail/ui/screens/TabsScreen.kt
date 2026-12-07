package work.flamme.wouahmail.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import work.flamme.wouahmail.core.ConversationFilter
import work.flamme.wouahmail.core.ConversationTab
import work.flamme.wouahmail.core.MailboxId
import work.flamme.wouahmail.core.mailbox
import work.flamme.wouahmail.data.ListOptions
import work.flamme.wouahmail.ui.rememberQuery
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.colors

fun mailboxTitle(id: MailboxId) = mailbox(id).label

private data class TabMeta(val tab: ConversationTab, val title: String, val icon: ImageVector, val activeIcon: ImageVector)

private val TABS = listOf(
    TabMeta(ConversationTab.DISCUSSIONS, "Discussions", Icons.AutoMirrored.Outlined.Chat, Icons.AutoMirrored.Filled.Chat),
    TabMeta(ConversationTab.ACTUS, "Actus", Icons.Outlined.Campaign, Icons.Filled.Campaign),
    TabMeta(ConversationTab.GROUPES, "Groupes", Icons.Outlined.Groups, Icons.Filled.Groups),
    TabMeta(ConversationTab.FAVORIS, "Favoris", Icons.Outlined.StarBorder, Icons.Filled.Star),
)

/** The four conversation tabs and the bottom navigation bar with unread badges. */
@Composable
fun TabsScreen(initial: ConversationTab) {
    var current by rememberSaveable { mutableStateOf(initial) }
    val holder = rememberSaveableStateHolder()
    // Unread conversation count per tab (Favoris has none).
    val badges by rememberQuery(emptyMap<ConversationTab, Int>()) { m ->
        val account = m.activeAccountId()
        listOf(ConversationTab.DISCUSSIONS, ConversationTab.ACTUS, ConversationTab.GROUPES)
            .associateWith { m.conversationCounts(ListOptions(tab = it, accountId = account)).unread }
    }
    Column(Modifier.fillMaxSize().background(colors.background)) {
        Box(Modifier.weight(1f)) {
            holder.SaveableStateProvider(current.key) {
                val meta = TABS.first { it.tab == current }
                ConversationListScreen(tab = current, title = meta.title)
            }
        }
        Row(
            Modifier.fillMaxWidth().background(colors.surface).navigationBarsPadding().padding(top = Spacing.sm, bottom = Spacing.sm),
        ) {
            TABS.forEach { meta ->
                val focused = meta.tab == current
                Column(
                    Modifier.weight(1f).clickable(remember = MutableInteractionSource(), indication = null) { current = meta.tab },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        Modifier.width(64.dp).height(32.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (focused) colors.primaryContainer else androidx.compose.ui.graphics.Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (focused) meta.activeIcon else meta.icon, meta.title, tint = if (focused) colors.onPrimaryContainer else colors.textSecondary, modifier = Modifier.size(24.dp))
                        val badge = badges[meta.tab] ?: 0
                        if (badge > 0) {
                            Box(
                                Modifier.align(Alignment.TopEnd).offset(x = (-8).dp, y = 1.dp).heightIn(min = 18.dp).widthIn(min = 18.dp)
                                    .clip(RoundedCornerShape(9.dp)).border(2.dp, colors.surface, RoundedCornerShape(9.dp)).background(colors.unreadBadge)
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text(if (badge > 99) "99+" else badge.toString(), style = work.flamme.wouahmail.ui.components.badgeNumberStyle(10.sp, colors.onPrimary)) }
                        }
                    }
                    Text(
                        meta.title, fontSize = 12.sp, letterSpacing = 0.1.sp, lineHeight = 16.sp,
                        fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                        color = if (focused) colors.text else colors.textSecondary,
                    )
                }
            }
        }
    }
}

private fun Modifier.clickable(remember: MutableInteractionSource, indication: Nothing?, onClick: () -> Unit) =
    this.clickable(interactionSource = remember, indication = indication, onClick = onClick)
