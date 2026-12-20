package io.github.sudantha1.nexus.ui.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sudantha1.nexus.core.model.ReaderArticle
import io.github.sudantha1.nexus.core.model.ReaderBlockType
import io.github.sudantha1.nexus.ui.theme.NexusIcons

/**
 * Full-screen distraction-free Reader Mode audited for RTL (Arabic/Thaana/Hebrew)
 * and complex Indic/Sinhala Unicode diacritics with generous 1.75x line height.
 */
@Composable
fun ReaderModeOverlay(
    article: ReaderArticle,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)

    // 0 = Slate Dark, 1 = Pure AMOLED, 2 = Warm Paper
    var surfaceTone by rememberSaveable { mutableIntStateOf(0) }
    var fontSizeSp by rememberSaveable { mutableFloatStateOf(17f) }

    val bgColor = when (surfaceTone) {
        1 -> Color(0xFF000000)
        2 -> Color(0xFFF4F1EA)
        else -> Color(0xFF101317)
    }
    val fgColor = when (surfaceTone) {
        2 -> Color(0xFF181A1D)
        else -> Color(0xFFECEFF3)
    }
    val mutedColor = when (surfaceTone) {
        2 -> Color(0xFF5A5E66)
        else -> Color(0xFF969FA9)
    }

    val direction = if (article.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = bgColor,
        contentColor = fgColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Minimal monochrome reader toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Slate" to 0, "AMOLED" to 1, "Paper" to 2).forEach { (label, idx) ->
                        FilterChip(
                            selected = surfaceTone == idx,
                            onClick = { surfaceTone = idx },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { fontSizeSp = (fontSizeSp - 1.5f).coerceAtLeast(13f) }) {
                        Text("A−", color = fgColor)
                    }
                    TextButton(onClick = { fontSizeSp = (fontSizeSp + 1.5f).coerceAtMost(28f) }) {
                        Text("A+", color = fgColor)
                    }
                    IconButton(onClick = onClose) {
                        Icon(NexusIcons.Close, contentDescription = "Close Reader Mode", tint = fgColor)
                    }
                }
            }

            HorizontalDivider(color = mutedColor.copy(alpha = 0.2f))

            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = listOfNotNull(
                                    article.siteName.takeIf { it.isNotBlank() },
                                    "${article.estimatedMinutes} min read",
                                    article.lang.takeIf { it.isNotBlank() }?.uppercase(),
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.labelLarge,
                                color = mutedColor,
                            )
                            Text(
                                text = article.title,
                                fontSize = (fontSizeSp + 7f).sp,
                                lineHeight = ((fontSizeSp + 7f) * 1.45f).sp,
                                fontWeight = FontWeight.SemiBold,
                                color = fgColor,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                                    textDirection = TextDirection.Content,
                                ),
                            )
                            if (article.byline.isNotBlank()) {
                                Text(
                                    text = article.byline,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mutedColor,
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }

                    items(article.blocks) { block ->
                        when (block.type) {
                            ReaderBlockType.HEADING -> {
                                Text(
                                    text = block.text,
                                    fontSize = (fontSizeSp + 3f).sp,
                                    lineHeight = ((fontSizeSp + 3f) * 1.5f).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fgColor,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                                        textDirection = TextDirection.Content,
                                    ),
                                )
                            }
                            ReaderBlockType.QUOTE -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            width = 1.dp,
                                            color = mutedColor.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(10.dp),
                                        )
                                        .padding(14.dp),
                                ) {
                                    Text(
                                        text = block.text,
                                        fontSize = fontSizeSp.sp,
                                        lineHeight = (fontSizeSp * 1.72f).sp,
                                        color = mutedColor,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                                            textDirection = TextDirection.Content,
                                        ),
                                    )
                                }
                            }
                            ReaderBlockType.CODE -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            mutedColor.copy(alpha = 0.12f),
                                            RoundedCornerShape(10.dp),
                                        )
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        text = block.text,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = (fontSizeSp - 2f).sp,
                                        lineHeight = ((fontSizeSp - 2f) * 1.55f).sp,
                                        color = fgColor,
                                    )
                                }
                            }
                            ReaderBlockType.LIST_ITEM -> {
                                Text(
                                    text = "•  ${block.text}",
                                    fontSize = fontSizeSp.sp,
                                    lineHeight = (fontSizeSp * 1.75f).sp,
                                    color = fgColor,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                                        textDirection = TextDirection.Content,
                                    ),
                                )
                            }
                            ReaderBlockType.PARAGRAPH -> {
                                Text(
                                    text = block.text,
                                    fontSize = fontSizeSp.sp,
                                    lineHeight = (fontSizeSp * 1.75f).sp,
                                    color = fgColor,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                                        textDirection = TextDirection.Content,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
