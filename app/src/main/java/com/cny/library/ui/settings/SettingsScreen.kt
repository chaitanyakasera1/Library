package com.cny.library.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChromeReaderMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cny.library.data.settings.PageStyle
import com.cny.library.data.settings.ReaderPreferences
import com.cny.library.ui.theme.Parchment
import com.cny.library.ui.theme.WalnutDark
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Settings → Reading preferences: the defaults every book opens with. Quick changes made
 * inside the reader (text size, page turning, …) update these same settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(preferences: ReaderPreferences, onBack: () -> Unit) {
    val pageStyle by preferences.pageStyle.collectAsStateWithLifecycle()
    val readerMode by preferences.readerMode.collectAsStateWithLifecycle()
    val textSize by preferences.textSize.collectAsStateWithLifecycle()
    val serif by preferences.serif.collectAsStateWithLifecycle()
    val speed by preferences.autoScrollSpeed.collectAsStateWithLifecycle()
    var confirmReset by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = WalnutDark,
                    titleContentColor = Parchment,
                    navigationIconContentColor = Parchment,
                ),
                title = { Text("Settings", fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Reading preferences",
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Every book opens with these settings. Quick changes you make while reading are saved here too.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                SettingCard(
                    title = "Page turning",
                    description = if (pageStyle == PageStyle.Book) {
                        "One page at a time. Swipe or tap the edge of the page to turn it, like a paper book."
                    } else {
                        "Pages flow top to bottom in one continuous scroll."
                    },
                ) {
                    Choice(
                        options = listOf(
                            ChoiceOption("Scroll", Icons.Filled.SwapVert),
                            ChoiceOption("Book", Icons.Filled.AutoStories),
                        ),
                        selected = if (pageStyle == PageStyle.Book) 1 else 0,
                        onSelect = { preferences.setPageStyle(if (it == 1) PageStyle.Book else PageStyle.Scroll) },
                    )
                }

                SettingCard(
                    title = "Open books in",
                    description = if (readerMode) {
                        "Reader mode: the book's text, reflowed to fit your screen at your text size."
                    } else {
                        "The original PDF pages, exactly as they were designed."
                    },
                ) {
                    Choice(
                        options = listOf(
                            ChoiceOption("Original pages", Icons.Filled.Description),
                            ChoiceOption("Reader mode", Icons.Filled.ChromeReaderMode),
                        ),
                        selected = if (readerMode) 1 else 0,
                        onSelect = { preferences.setReaderMode(it == 1) },
                    )
                }

                SettingCard(title = "Text", description = "Used in reader mode.") {
                    LabeledSlider(
                        label = "Size",
                        valueLabel = "${textSize.roundToInt()}",
                        value = textSize,
                        range = ReaderPreferences.MIN_TEXT_SIZE..ReaderPreferences.MAX_TEXT_SIZE,
                        onValueChange = { preferences.setTextSize(it.roundToInt().toFloat()) },
                    )
                    Spacer(Modifier.size(4.dp))
                    Choice(
                        options = listOf(ChoiceOption("Serif"), ChoiceOption("Sans serif")),
                        selected = if (serif) 0 else 1,
                        onSelect = { preferences.setSerif(it == 0) },
                        optionFont = { i -> if (i == 0) FontFamily.Serif else FontFamily.SansSerif },
                    )
                    Spacer(Modifier.size(4.dp))
                    TextPreview(textSize, serif, book = pageStyle == PageStyle.Book)
                }

                SettingCard(
                    title = if (pageStyle == PageStyle.Book) "Auto page turn speed" else "Auto-scroll speed",
                    description = if (pageStyle == PageStyle.Book) {
                        "How quickly pages turn on their own when you start auto page turn."
                    } else {
                        "How fast the page moves when you start auto-scroll."
                    },
                ) {
                    LabeledSlider(
                        label = "Speed",
                        valueLabel = formatSpeed(speed),
                        value = speed,
                        range = ReaderPreferences.MIN_SPEED..ReaderPreferences.MAX_SPEED,
                        onValueChange = { v ->
                            val step = ReaderPreferences.SPEED_STEP
                            preferences.setAutoScrollSpeed((v / step).roundToInt() * step)
                        },
                    )
                }

                OutlinedButton(
                    onClick = { confirmReset = true },
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 16.dp),
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Reset to defaults")
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            icon = { Icon(Icons.Filled.RestartAlt, contentDescription = null) },
            title = { Text("Reset reading preferences?") },
            text = { Text("Page turning, text size, typeface, reader mode and auto-scroll speed go back to their original settings.") },
            confirmButton = {
                TextButton(onClick = {
                    preferences.resetToDefaults()
                    confirmReset = false
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SettingCard(title: String, description: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

private class ChoiceOption(val label: String, val icon: ImageVector? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Choice(
    options: List<ChoiceOption>,
    selected: Int,
    onSelect: (Int) -> Unit,
    optionFont: (Int) -> FontFamily? = { null },
) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, option ->
            SegmentedButton(
                selected = i == selected,
                onClick = { onSelect(i) },
                shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                icon = {
                    if (option.icon != null && i != selected) {
                        Icon(option.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    } else {
                        SegmentedButtonDefaults.Icon(active = i == selected)
                    }
                },
            ) {
                Text(option.label, fontFamily = optionFont(i))
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

/** A few lines set in the chosen size and typeface, on book paper when book mode is on. */
@Composable
private fun TextPreview(textSize: Float, serif: Boolean, book: Boolean) {
    val surface = MaterialTheme.colorScheme.surface
    val light = surface.luminance() > 0.5f
    val paper = if (book && light) Color(0xFFFAF4E8) else MaterialTheme.colorScheme.surfaceContainerLowest
    val ink = if (light) Color(0xFF2B2420) else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = paper,
        shadowElevation = if (book) 2.dp else 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            "Rain tapped at the window while the reading lamp glowed warm. " +
                "She turned the page and settled in for one more chapter.",
            style = TextStyle(
                fontFamily = if (serif) FontFamily.Serif else FontFamily.SansSerif,
                fontSize = textSize.sp,
                lineHeight = (textSize * 1.6f).sp,
                textAlign = if (book) TextAlign.Justify else TextAlign.Start,
            ),
            color = ink,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .background(paper)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        )
    }
}

private fun formatSpeed(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}×" else String.format(Locale.US, "%.2f×", speed).replace("0×", "×")
