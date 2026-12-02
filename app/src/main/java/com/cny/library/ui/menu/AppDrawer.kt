package com.cny.library.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cny.library.data.auth.User
import com.cny.library.ui.theme.Amber
import com.cny.library.ui.theme.Walnut
import com.cny.library.ui.theme.WalnutDark

enum class MenuSection(val title: String) { Library("Library"), App("App") }

/**
 * Every entry in the side menu. To add a feature: add an entry here, then handle it in
 * the `when` inside ShelfScreen's onMenuItemClick (the compiler will point you there).
 * Set [comingSoon] to show a "Soon" badge until the feature is built.
 */
enum class MenuItem(
    val label: String,
    val icon: ImageVector,
    val section: MenuSection,
    val comingSoon: Boolean = false,
) {
    Shelf("My Shelf", Icons.AutoMirrored.Filled.LibraryBooks, MenuSection.Library),
    ContinueReading("Continue reading", Icons.Filled.AutoStories, MenuSection.Library),
    Favorites("Favorites", Icons.Filled.Favorite, MenuSection.Library, comingSoon = true),
    Collections("Collections", Icons.Filled.CollectionsBookmark, MenuSection.Library, comingSoon = true),
    Settings("Settings", Icons.Filled.Settings, MenuSection.App, comingSoon = true),
    Help("Help & feedback", Icons.AutoMirrored.Filled.HelpOutline, MenuSection.App, comingSoon = true),
    About("About", Icons.Filled.Info, MenuSection.App),
}

data class LibraryStats(val total: Int, val reading: Int, val finished: Int)

@Composable
fun AppDrawer(
    user: User?,
    stats: LibraryStats,
    selected: MenuItem,
    continueReadingTitle: String?,
    onItemClick: (MenuItem) -> Unit,
    onLogout: () -> Unit,
) {
    ModalDrawerSheet(
        drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    ) {
        DrawerHeader(user, stats)

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            MenuSection.entries.forEachIndexed { i, section ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                Text(
                    section.title.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = MaterialTheme.typography.labelSmall.letterSpacing * 1.5f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
                )
                MenuItem.entries.filter { it.section == section }.forEach { item ->
                    val subtitle = when (item) {
                        MenuItem.ContinueReading -> continueReadingTitle ?: "Nothing in progress"
                        else -> null
                    }
                    DrawerEntry(
                        item = item,
                        subtitle = subtitle,
                        selected = item == selected,
                        onClick = { onItemClick(item) },
                    )
                }
            }
        }

        HorizontalDivider()
        NavigationDrawerItem(
            label = { Text("Log out") },
            icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
            selected = false,
            onClick = onLogout,
            colors = NavigationDrawerItemDefaults.colors(
                unselectedIconColor = MaterialTheme.colorScheme.error,
                unselectedTextColor = MaterialTheme.colorScheme.error,
            ),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        Text(
            "Library · v1.0",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        )
    }
}

@Composable
private fun DrawerHeader(user: User?, stats: LibraryStats) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(listOf(WalnutDark, Walnut, Amber.copy(alpha = 0.9f))),
                RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
            )
    ) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.18f),
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        initials(user?.name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                user?.name ?: "Reader",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            user?.email?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip(stats.total, "Books", Modifier.weight(1f))
                StatChip(stats.reading, "Reading", Modifier.weight(1f))
                StatChip(stats.finished, "Finished", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatChip(value: Int, label: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.15f),
        modifier = modifier,
    ) {
        Column(
            Modifier.padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                value.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun DrawerEntry(item: MenuItem, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = {
            Column {
                Text(item.label)
                subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        icon = { Icon(item.icon, contentDescription = null) },
        badge = if (item.comingSoon) {
            {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        "Soon",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        } else null,
        selected = selected,
        onClick = onClick,
        modifier = Modifier.padding(vertical = 2.dp),
    )
}

private fun initials(name: String?): String {
    val parts = name.orEmpty().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "R"
        parts.size == 1 -> parts[0].take(1).uppercase()
        else -> (parts[0].take(1) + parts.last().take(1)).uppercase()
    }
}
