package com.example.ui.theme

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Multi-layered atmospheric Liquid Glass canvas:
 * Light mode combines `#F4F7FC` ice-blue & `#E9EFF8` wash with blurred ambient blue, white, and pale lavender orbs.
 * Dark mode combines `#080B14` & `#111827` with soft sapphire & deep indigo atmospheric lighting.
 */
@Composable
fun IosBackdrop(
    modifier: Modifier = Modifier,
    grouped: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = LocalFolioColors.current
    val topBg by animateColorAsState(
        targetValue = if (grouped) c.background else c.groupedBackground,
        label = "liquidBgTop",
    )
    val bottomBg by animateColorAsState(
        targetValue = if (grouped) c.groupedBackground else c.background,
        label = "liquidBgBottom",
    )

    Box(
        modifier = modifier.background(
            brush = if (c.isBrutalist) {
                SolidColor(c.background)
            } else {
                Brush.verticalGradient(colors = listOf(topBg, bottomBg, topBg))
            },
        ),
    ) {
        if (c.isBrutalist) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val step = 28.dp.toPx()
                val stroke = 1.dp.toPx()
                var x = 0f
                while (x <= size.width) {
                    drawLine(
                        color = BrutalistGridLine,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = stroke,
                    )
                    x += step
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(
                        color = BrutalistGridLine,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                    )
                    y += step
                }
            }
        } else {
            // Dedicated blurred abstract ambient layer (light = ice-blue & lavender, dark = whitish/off-white frost)
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .blur(radius = 58.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded),
            ) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            if (c.isLight) c.gradientBlue.copy(alpha = 0.42f) else c.gradientBlue.copy(alpha = 0.14f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.14f),
                        radius = size.width * 0.72f,
                    ),
                    radius = size.width * 0.72f,
                    center = Offset(size.width * 0.88f, size.height * 0.14f),
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            if (c.isLight) Color.White.copy(alpha = 0.85f) else Color(0xFFF6F7FB).copy(alpha = 0.11f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.16f, size.height * 0.22f),
                        radius = size.width * 0.65f,
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * 0.16f, size.height * 0.22f),
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            if (c.isLight) c.lavenderGlow.copy(alpha = 0.52f) else c.lavenderGlow.copy(alpha = 0.48f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.12f, size.height * 0.64f),
                        radius = size.width * 0.62f,
                    ),
                    radius = size.width * 0.62f,
                    center = Offset(size.width * 0.12f, size.height * 0.64f),
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            if (c.isLight) c.ambientGlow.copy(alpha = 0.34f) else c.ambientGlow.copy(alpha = 0.45f),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.82f, size.height * 0.88f),
                        radius = size.width * 0.68f,
                    ),
                    radius = size.width * 0.68f,
                    center = Offset(size.width * 0.82f, size.height * 0.88f),
                )
            }
        }

        content()
    }
}

@Composable
fun IosHairlineDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 0.dp,
) {
    val c = LocalFolioColors.current
    HorizontalDivider(
        modifier = modifier.padding(start = if (c.isBrutalist) 0.dp else startIndent),
        thickness = if (c.isBrutalist) 1.5.dp else 0.6.dp,
        color = c.separator,
    )
}

@Composable
fun appleCardBorder(accentColor: Color? = null): BorderStroke {
    val c = LocalFolioColors.current
    return when {
        c.isBrutalist -> BorderStroke(2.dp, accentColor ?: BrutalistBlack)
        accentColor != null -> BorderStroke(1.dp, accentColor)
        else -> BorderStroke(
            width = 0.85.dp,
            brush = Brush.verticalGradient(
                colors = listOf(
                    c.innerHighlight,
                    c.glassBorder,
                    c.glassBorder.copy(alpha = if (c.isLight) 0.45f else 0.7f),
                ),
            ),
        )
    }
}

/**
 * Multi-layered Apple Liquid Glass container.
 * Reserves the strongest frosted backdrop-blur diffusion layer for hero/important cards (`elevated = true`)
 * while keeping list items cleanly translucent (`elevated = false`) so the interface remains airy and legible.
 */
@Composable
fun AppleCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    elevated: Boolean = false,
    accentBorder: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalFolioColors.current
    val resolvedShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else shape
    val baseFill = if (elevated) c.elevatedSurface else c.cardSurface

    if (c.isBrutalist) {
        Column(
            modifier = modifier
                .clip(resolvedShape)
                .background(baseFill)
                .border(border = appleCardBorder(accentBorder), shape = resolvedShape),
            content = content,
        )
        return
    }

    val sheenBrush = Brush.verticalGradient(
        colors = listOf(
            if (c.isLight) Color.White.copy(alpha = if (elevated) 0.68f else 0.48f) else Color.White.copy(alpha = if (elevated) 0.14f else 0.09f),
            baseFill,
            if (c.isLight) c.groupedBackground.copy(alpha = 0.28f) else c.groupedBackground.copy(alpha = 0.26f),
        ),
    )

    Box(
        modifier = modifier
            .shadow(
                elevation = if (elevated) 14.dp else 6.dp,
                shape = resolvedShape,
                ambientColor = c.ambientGlow,
                spotColor = if (c.isLight) c.ambientGlow else Color.Black.copy(alpha = 0.55f),
            )
            .clip(resolvedShape),
    ) {
        // Frosted underlayer with subtle blur diffusion reserved for elevated/important glass cards
        if (elevated) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur(radius = 22.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                if (c.isLight) Color.White.copy(alpha = 0.55f) else Color(0x24F3F5FA),
                                c.ambientGlow.copy(alpha = if (c.isLight) 0.18f else 0.16f),
                                if (c.isLight) c.background.copy(alpha = 0.62f) else c.groupedBackground.copy(alpha = 0.52f),
                            ),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(sheenBrush)
                .border(border = appleCardBorder(accentBorder), shape = resolvedShape)
                .drawBehind {
                    // Subtle top inner light reflection edge
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                c.innerHighlight.copy(alpha = if (c.isLight) 0.9f else 0.35f),
                                Color.Transparent,
                            ),
                        ),
                        start = Offset(size.width * 0.08f, 1.5f),
                        end = Offset(size.width * 0.92f, 1.5f),
                        strokeWidth = 2f,
                    )
                },
            content = content,
        )
    }
}

/**
 * Glass Inset Grouped section with muted header/footer and single shared translucent glass container.
 */
@Composable
fun IosSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    elevated: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalFolioColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        if (!header.isNullOrBlank()) {
            Text(
                text = header.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = if (c.isBrutalist) c.primaryInk else c.secondaryInk,
                modifier = Modifier.padding(horizontal = if (c.isBrutalist) 4.dp else 14.dp, vertical = 6.dp),
            )
        }
        AppleCard(shape = RoundedCornerShape(18.dp), elevated = elevated) {
            content()
        }
        if (!footer.isNullOrBlank()) {
            Text(
                text = footer,
                style = MaterialTheme.typography.bodySmall,
                color = c.secondaryInk,
                modifier = Modifier.padding(horizontal = if (c.isBrutalist) 4.dp else 14.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * Translucent Liquid Glass squircle icon badge with soft blue sheen.
 */
@Composable
fun IosIconBadge(
    icon: ImageVector,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    iconTint: Color = Color.White,
    size: Dp = 32.dp,
    iconSize: Dp = 17.dp,
) {
    val c = LocalFolioColors.current
    val badgeShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(10.dp)
    val effectiveTint = if (c.isBrutalist && backgroundColor == BrutalistElectricYellow) {
        BrutalistBlack
    } else {
        iconTint
    }

    Box(
        modifier = modifier
            .size(size)
            .then(
                if (c.isBrutalist) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = 4.dp,
                        shape = badgeShape,
                        ambientColor = backgroundColor.copy(alpha = 0.35f),
                        spotColor = backgroundColor.copy(alpha = 0.35f),
                    )
                }
            )
            .clip(badgeShape)
            .background(
                brush = if (c.isBrutalist) {
                    SolidColor(backgroundColor)
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            backgroundColor.copy(alpha = 0.88f),
                            backgroundColor,
                        ),
                    )
                },
            )
            .border(
                width = if (c.isBrutalist) 1.5.dp else 0.75.dp,
                color = if (c.isBrutalist) BrutalistBlack else c.innerHighlight.copy(alpha = if (c.isLight) 0.7f else 0.28f),
                shape = badgeShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = effectiveTint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Clean grouped list row inside a shared Liquid Glass section (avoids nesting individual glass cards per row).
 */
@Composable
fun IosGroupedRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    leadingBadgeColor: Color? = null,
    trailingValue: String? = null,
    showChevron: Boolean = false,
    titleColor: Color? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = LocalFolioColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            if (leadingBadgeColor != null) {
                IosIconBadge(icon = leadingIcon, backgroundColor = leadingBadgeColor)
            } else {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor ?: c.primaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.secondaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (!trailingValue.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.bodyMedium,
                color = c.secondaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (trailing != null) {
            Spacer(modifier = Modifier.width(10.dp))
            trailing()
        }

        if (showChevron) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = c.tertiaryInk,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Floating translucent Liquid Glass Top Header with vertically and horizontally centered title
 * (when top-level) and an optional silent 6-second continuous hold trigger on the title text.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IosLargeNavHeader(
    title: String,
    modifier: Modifier = Modifier,
    annotatedTitle: AnnotatedString? = null,
    backLabel: String? = null,
    onBackClick: (() -> Unit)? = null,
    backTestTag: String? = null,
    titleTestTag: String? = null,
    onTitleLongClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = LocalFolioColors.current
    val shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(24.dp)

    val titleHoldModifier = if (onTitleLongClick != null) {
        Modifier.pointerInput(onTitleLongClick) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                val releasedBeforeSixSeconds = withTimeoutOrNull(6_000L) {
                    waitForUpOrCancellation()
                }
                if (releasedBeforeSixSeconds == null) {
                    onTitleLongClick()
                    waitForUpOrCancellation()
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .then(
                if (c.isBrutalist) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = 12.dp,
                        shape = shape,
                        ambientColor = c.ambientGlow,
                        spotColor = if (c.isLight) c.ambientGlow else Color.Black.copy(alpha = 0.55f),
                    )
                }
            )
            .clip(shape),
    ) {
        if (!c.isBrutalist) {
            // Blurred Liquid Glass lens background
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur(radius = 28.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                if (c.isLight) Color.White.copy(alpha = 0.70f) else Color(0x28F3F5FA),
                                c.navBarSurface,
                            ),
                        ),
                    ),
            )
        }

        if (onBackClick != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .background(
                        brush = if (c.isBrutalist) {
                            SolidColor(c.navBarSurface)
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    if (c.isLight) Color.White.copy(alpha = 0.58f) else Color(0x22F6F7FA),
                                    c.cardSurface,
                                ),
                            )
                        },
                    )
                    .border(border = appleCardBorder(), shape = shape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val backShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50)
                val backInk = if (c.isBrutalist) c.primaryInk else c.accent
                Row(
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .clip(backShape)
                        .background(c.inputFill)
                        .border(if (c.isBrutalist) 1.5.dp else 0.75.dp, c.glassBorder, backShape)
                        .clickable(onClick = onBackClick)
                        .then(if (backTestTag != null) Modifier.testTag(backTestTag) else Modifier)
                        .padding(start = 6.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = backLabel ?: "Back",
                        tint = backInk,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = backLabel ?: "Back",
                        style = MaterialTheme.typography.titleSmall,
                        color = backInk,
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                if (annotatedTitle != null) {
                    Text(
                        text = annotatedTitle,
                        style = MaterialTheme.typography.displaySmall,
                        color = c.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 2.dp)
                            .then(titleHoldModifier)
                            .then(if (titleTestTag != null) Modifier.testTag(titleTestTag) else Modifier),
                    )
                } else {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.displaySmall,
                        color = c.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 2.dp)
                            .then(titleHoldModifier)
                            .then(if (titleTestTag != null) Modifier.testTag(titleTestTag) else Modifier),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    content = actions,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .background(
                        brush = if (c.isBrutalist) {
                            SolidColor(c.navBarSurface)
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    if (c.isLight) Color.White.copy(alpha = 0.58f) else Color(0x22F6F7FA),
                                    c.cardSurface,
                                ),
                            )
                        },
                    )
                    .border(border = appleCardBorder(), shape = shape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (annotatedTitle != null) {
                    Text(
                        text = annotatedTitle,
                        style = MaterialTheme.typography.displaySmall,
                        color = c.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 52.dp, vertical = 2.dp)
                            .then(titleHoldModifier)
                            .then(if (titleTestTag != null) Modifier.testTag(titleTestTag) else Modifier),
                    )
                } else {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.displaySmall,
                        color = c.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 52.dp, vertical = 2.dp)
                            .then(titleHoldModifier)
                            .then(if (titleTestTag != null) Modifier.testTag(titleTestTag) else Modifier),
                    )
                }

                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    content = actions,
                )
            }
        }
    }
}

/**
 * Floating translucent Liquid Glass Top Navigation Bar for pushed sub-screens.
 */
@Composable
fun IosTopBar(
    title: String,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    backLabel: String = "Back",
    backTestTag: String? = null,
    includeStatusBarInsets: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = LocalFolioColors.current
    val shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(22.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (includeStatusBarInsets) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .then(
                if (c.isBrutalist) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = 10.dp,
                        shape = shape,
                        ambientColor = c.ambientGlow,
                        spotColor = if (c.isLight) c.ambientGlow else Color.Black.copy(alpha = 0.55f),
                    )
                }
            )
            .clip(shape),
    ) {
        if (!c.isBrutalist) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .blur(radius = 26.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    .background(c.navBarSurface),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .background(
                    brush = if (c.isBrutalist) {
                        SolidColor(c.navBarSurface)
                    } else {
                        Brush.verticalGradient(
                            colors = listOf(
                                if (c.isLight) Color.White.copy(alpha = 0.56f) else Color.White.copy(alpha = 0.11f),
                                c.cardSurface,
                            ),
                        )
                    },
                )
                .border(border = appleCardBorder(), shape = shape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val backShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(50)
            val backInk = if (c.isBrutalist) c.primaryInk else c.accent
            Row(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(backShape)
                    .background(c.inputFill)
                    .border(if (c.isBrutalist) 1.5.dp else 0.75.dp, c.glassBorder, backShape)
                    .clickable(onClick = onBackClick)
                    .then(if (backTestTag != null) Modifier.testTag(backTestTag) else Modifier)
                    .padding(start = 6.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = backLabel,
                    tint = backInk,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = backLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = backInk,
                    maxLines = 1,
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = c.primaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = trailing,
            )
        }
    }
}

/**
 * Minimal frosted glass Search Bar capsule with soft white border highlight (or crisp black-bordered bar in Brutalist UI).
 */
@Composable
fun IosSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    val shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .then(
                if (c.isBrutalist) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = 5.dp,
                        shape = shape,
                        ambientColor = c.ambientGlow.copy(alpha = 0.18f),
                        spotColor = if (c.isLight) c.ambientGlow.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.4f),
                    )
                }
            )
            .clip(shape)
            .background(
                brush = if (c.isBrutalist) {
                    SolidColor(c.inputFill)
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            if (c.isLight) Color.White.copy(alpha = 0.56f) else Color.White.copy(alpha = 0.10f),
                            c.inputFill,
                        ),
                    )
                },
            )
            .border(border = appleCardBorder(), shape = shape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = if (c.isBrutalist) c.primaryInk else c.secondaryInk,
                modifier = Modifier.size(19.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = c.secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.primaryInk),
                    cursorBrush = SolidColor(c.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Filled.Cancel,
                    contentDescription = "Clear search",
                    tint = if (c.isBrutalist) c.primaryInk else c.tertiaryInk,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .clickable { onValueChange("") },
                )
            }
        }
    }
}

/**
 * Clean translucent glass input field with soft highlight border.
 */
@Composable
fun IosTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 5,
    readOnly: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val c = LocalFolioColors.current
    val shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(14.dp)
    Column(modifier = modifier) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (c.isBrutalist) c.primaryInk else c.secondaryInk,
                modifier = Modifier.padding(start = 4.dp, bottom = 5.dp),
            )
        }
        TextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = c.tertiaryInk,
                )
            },
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            readOnly = readOnly,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            shape = shape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = c.inputFill,
                unfocusedContainerColor = c.inputFill,
                disabledContainerColor = c.secondaryFill,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedTextColor = c.primaryInk,
                unfocusedTextColor = c.primaryInk,
                cursorColor = c.accent,
            ),
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .fillMaxWidth()
                .border(if (c.isBrutalist) 2.dp else 0.75.dp, c.glassBorder, shape),
        )
    }
}

/**
 * Primary CTA button (Liquid Glass gradient in Light/Dark, stark Cobalt/Yellow block in Brutalist UI).
 */
@Composable
fun IosPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color? = null,
    contentColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val c = LocalFolioColors.current
    val shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(16.dp)
    val resolvedContentColor = contentColor ?: when {
        c.isBrutalist && containerColor == BrutalistElectricYellow -> BrutalistBlack
        c.isBrutalist -> Color.White
        c.isLight || containerColor != null -> Color.White
        else -> Color(0xFF041C0A)
    }
    val gradientBrush = when {
        !enabled -> SolidColor(c.secondaryFill)
        c.isBrutalist -> SolidColor(containerColor ?: c.accent)
        containerColor != null -> Brush.verticalGradient(
            colors = listOf(containerColor.copy(alpha = 0.9f), containerColor),
        )
        c.isLight -> Brush.linearGradient(
            colors = listOf(c.gradientBlue, c.accent, c.deepBlue),
            start = Offset(0f, 0f),
            end = Offset(700f, 320f),
        )
        else -> Brush.linearGradient(
            colors = listOf(Color(0xFF4BE06E), c.accent, c.deepBlue),
            start = Offset(0f, 0f),
            end = Offset(700f, 320f),
        )
    }

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = if (enabled) resolvedContentColor else c.tertiaryInk,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = c.tertiaryInk,
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp,
        ),
        modifier = modifier
            .heightIn(min = 50.dp)
            .then(
                if (c.isBrutalist) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = if (enabled) 12.dp else 0.dp,
                        shape = shape,
                        ambientColor = c.ambientGlow,
                        spotColor = c.accent.copy(alpha = 0.45f),
                    )
                }
            )
            .clip(shape)
            .background(brush = gradientBrush)
            .border(
                width = if (c.isBrutalist) 2.dp else 0.85.dp,
                color = when {
                    c.isBrutalist -> BrutalistBlack
                    enabled -> c.innerHighlight.copy(alpha = 0.65f)
                    else -> c.glassBorder
                },
                shape = shape,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * Secondary button (frosted glass wash in Light/Dark, crisp bordered warm beige block in Brutalist UI).
 */
@Composable
fun IosTintedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tintColor: Color? = null,
    washColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val c = LocalFolioColors.current
    val shape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(14.dp)
    val tint = tintColor ?: if (c.isBrutalist) c.primaryInk else c.accent
    val wash = washColor ?: if (c.isBrutalist) c.groupedBackground else c.accentWash

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        contentPadding = contentPadding,
        colors = ButtonDefaults.buttonColors(
            containerColor = wash,
            contentColor = tint,
            disabledContainerColor = c.secondaryFill,
            disabledContentColor = c.tertiaryInk,
        ),
        border = BorderStroke(
            width = if (c.isBrutalist) 2.dp else 0.85.dp,
            color = if (c.isBrutalist) BrutalistBlack else if (enabled) c.glassBorder else c.separator,
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp,
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(
                if (c.isBrutalist) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = if (enabled && c.isLight) 4.dp else 0.dp,
                        shape = shape,
                        ambientColor = c.ambientGlow.copy(alpha = 0.2f),
                        spotColor = c.ambientGlow.copy(alpha = 0.2f),
                    )
                }
            ),
        content = content,
    )
}

/**
 * Floating circular / Brutalist square action button (`+`, Copy, Refresh, Sign Out).
 */
@Composable
fun IosIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
) {
    val c = LocalFolioColors.current
    val btnShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else CircleShape
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(44.dp)
            .then(
                if (c.isBrutalist) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = if (c.isLight) 6.dp else 2.dp,
                        shape = btnShape,
                        ambientColor = c.ambientGlow,
                        spotColor = if (c.isLight) c.ambientGlow else Color.Black.copy(alpha = 0.45f),
                    )
                }
            )
            .clip(btnShape)
            .background(
                brush = if (c.isBrutalist) {
                    SolidColor(BrutalistCardSurface)
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            if (c.isLight) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f),
                            c.inputFill,
                        ),
                    )
                },
            )
            .border(if (c.isBrutalist) 2.dp else 0.85.dp, c.glassBorder, btnShape),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: if (c.isBrutalist) c.primaryInk else c.accent,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * Pill switch in Light/Dark; geometric stark black-bordered switch in Brutalist UI.
 */
@Composable
fun IosSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = LocalFolioColors.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) c.accent else c.secondaryFill,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "liquidSwitchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "liquidSwitchThumb",
    )

    val trackShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else CircleShape
    val thumbShape = if (c.isBrutalist) RoundedCornerShape(2.dp) else CircleShape

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 54.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onValueChange = onCheckedChange,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 52.dp, height = 32.dp)
                .then(
                    if (c.isBrutalist) {
                        Modifier
                    } else {
                        Modifier.shadow(
                            elevation = if (checked && enabled) 6.dp else 0.dp,
                            shape = trackShape,
                            ambientColor = c.ambientGlow,
                            spotColor = c.accent.copy(alpha = 0.4f),
                        )
                    }
                )
                .clip(trackShape)
                .background(trackColor)
                .border(if (c.isBrutalist) 2.dp else 0.75.dp, c.glassBorder, trackShape)
                .padding(if (c.isBrutalist) 4.dp else 2.5.dp),
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(if (c.isBrutalist) 24.dp else 27.dp)
                    .then(
                        if (c.isBrutalist) {
                            Modifier
                        } else {
                            Modifier.shadow(elevation = if (enabled) 3.dp else 0.dp, shape = thumbShape)
                        }
                    )
                    .clip(thumbShape)
                    .background(
                        brush = if (c.isBrutalist) {
                            SolidColor(if (checked) BrutalistElectricYellow else BrutalistBlack)
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (enabled) 1f else 0.75f),
                                    Color(0xFFF3F5F8).copy(alpha = if (enabled) 0.95f else 0.7f),
                                ),
                            )
                        },
                    )
                    .then(
                        if (c.isBrutalist && checked) {
                            Modifier.border(1.5.dp, BrutalistBlack, thumbShape)
                        } else {
                            Modifier
                        }
                    ),
            )
        }
    }
}

/**
 * Segmented Control: frosted glass pill in Light/Dark, stark black-bordered yellow/beige selector in Brutalist UI.
 */
@Composable
fun <T> AppleSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    val trackShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(if (c.isBrutalist) c.groupedBackground else c.inputFill)
            .border(if (c.isBrutalist) 2.dp else 0.8.dp, c.glassBorder, trackShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (c.isBrutalist) 4.dp else 3.dp),
            horizontalArrangement = Arrangement.spacedBy(if (c.isBrutalist) 4.dp else 3.dp),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val pillShape = if (c.isBrutalist) RoundedCornerShape(2.dp) else RoundedCornerShape(11.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .then(
                            when {
                                isSelected && c.isBrutalist -> {
                                    Modifier
                                        .clip(pillShape)
                                        .background(BrutalistElectricYellow)
                                        .border(1.5.dp, BrutalistBlack, pillShape)
                                }
                                isSelected -> {
                                    Modifier
                                        .shadow(
                                            elevation = 6.dp,
                                            shape = pillShape,
                                            ambientColor = c.ambientGlow,
                                            spotColor = if (c.isLight) c.ambientGlow else Color.Black.copy(alpha = 0.45f),
                                        )
                                        .clip(pillShape)
                                        .background(
                                            brush = Brush.verticalGradient(
                                                colors = if (c.isLight) {
                                                    listOf(Color.White.copy(alpha = 0.94f), Color.White.copy(alpha = 0.72f))
                                                } else {
                                                    listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.10f))
                                                },
                                            ),
                                        )
                                        .border(0.75.dp, c.glassBorder, pillShape)
                                }
                                else -> Modifier.clip(pillShape)
                            }
                        )
                        .clickable { onSelect(value) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected || c.isBrutalist) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (isSelected || c.isBrutalist) c.primaryInk else c.secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

@Immutable
data class IosTabItem<T>(
    val key: T,
    val label: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector,
    val badgeCount: Int = 0,
    val showDot: Boolean = false,
    val testTag: String,
)

/**
 * Floating translucent Liquid Glass Tab Capsule in Light/Dark, stark bordered architectural tab bar in Brutalist UI.
 */
@Composable
fun <T> IosBottomTabBar(
    items: List<IosTabItem<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalFolioColors.current
    val capsuleShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(30.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .then(
                    if (c.isBrutalist) {
                        Modifier
                    } else {
                        Modifier.shadow(
                            elevation = 18.dp,
                            shape = capsuleShape,
                            ambientColor = c.ambientGlow,
                            spotColor = if (c.isLight) c.ambientGlow else Color.Black.copy(alpha = 0.65f),
                        )
                    }
                )
                .clip(capsuleShape),
        ) {
            if (!c.isBrutalist) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .blur(radius = 28.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                        .background(c.tabBarSurface),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        brush = if (c.isBrutalist) {
                            SolidColor(c.tabBarSurface)
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(
                                    if (c.isLight) Color.White.copy(alpha = 0.64f) else Color.White.copy(alpha = 0.14f),
                                    c.tabBarSurface,
                                ),
                            )
                        },
                    )
                    .border(border = appleCardBorder(), shape = capsuleShape)
                    .padding(horizontal = if (c.isBrutalist) 6.dp else 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(if (c.isBrutalist) 6.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    val isSelected = item.key == selected
                    val tint by animateColorAsState(
                        targetValue = when {
                            c.isBrutalist && isSelected -> BrutalistBlack
                            c.isBrutalist -> c.secondaryInk
                            isSelected -> c.accent
                            else -> c.secondaryInk
                        },
                        label = "tabTint",
                    )
                    val activePillShape = if (c.isBrutalist) RoundedCornerShape(2.dp) else RoundedCornerShape(22.dp)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(activePillShape)
                            .then(
                                when {
                                    isSelected && c.isBrutalist -> {
                                        Modifier
                                            .background(BrutalistElectricYellow)
                                            .border(1.5.dp, BrutalistBlack, activePillShape)
                                    }
                                    isSelected -> {
                                        Modifier
                                            .background(
                                                brush = Brush.verticalGradient(
                                                    colors = if (c.isLight) {
                                                        listOf(Color.White.copy(alpha = 0.78f), c.accentWash)
                                                    } else {
                                                        listOf(Color(0x28F3F5FA), c.accent.copy(alpha = 0.16f))
                                                    },
                                                ),
                                            )
                                            .border(0.75.dp, c.glassBorder, activePillShape)
                                    }
                                    else -> Modifier
                                }
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelect(item.key) },
                            )
                            .testTag(item.testTag)
                            .padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = if (isSelected || c.isBrutalist) item.activeIcon else item.inactiveIcon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                                    .size(22.dp),
                            )
                            if (item.badgeCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 2.dp, y = (-3).dp)
                                        .clip(if (c.isBrutalist) RoundedCornerShape(2.dp) else CircleShape)
                                        .background(c.negative)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (item.badgeCount > 9) "9+" else item.badgeCount.toString(),
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = 11.sp,
                                    )
                                }
                            } else if (item.showDot) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = (-2).dp, y = 0.dp)
                                        .size(8.dp)
                                        .clip(if (c.isBrutalist) RoundedCornerShape(2.dp) else CircleShape)
                                        .background(if (c.isBrutalist) BrutalistRed else c.accent),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = if (isSelected || c.isBrutalist) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Centered Alert Dialog (Liquid Glass with Android 12+ blur in Light/Dark, stark black-bordered card in Brutalist UI).
 */
@Composable
fun IosAlertDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    confirmEnabled: Boolean = true,
    confirmDestructive: Boolean = false,
    confirmTestTag: String? = null,
    dismissLabel: String? = "Cancel",
    onDismissButtonClick: () -> Unit = onDismissRequest,
    bodyContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = LocalFolioColors.current
    val dialogShape = if (c.isBrutalist) RoundedCornerShape(4.dp) else RoundedCornerShape(22.dp)

    Dialog(onDismissRequest = onDismissRequest) {
        val dialogView = LocalView.current
        SideEffect {
            val window = (dialogView.parent as? DialogWindowProvider)?.window
            if (!c.isBrutalist && window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.attributes = window.attributes.apply {
                        blurBehindRadius = 42
                    }
                }
            }
        }

        Surface(
            modifier = modifier
                .widthIn(min = 280.dp, max = 340.dp)
                .then(
                    if (c.isBrutalist) {
                        Modifier
                    } else {
                        Modifier.shadow(
                            elevation = 22.dp,
                            shape = dialogShape,
                            ambientColor = c.ambientGlow,
                            spotColor = if (c.isLight) c.ambientGlow else Color.Black.copy(alpha = 0.7f),
                        )
                    }
                ),
            shape = dialogShape,
            color = when {
                c.isBrutalist -> BrutalistCardSurface
                c.isLight -> Color(0xECFFFFFF)
                else -> Color(0xEC16181D)
            },
            border = if (c.isBrutalist) BorderStroke(2.5.dp, BrutalistBlack) else appleCardBorder(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = c.primaryInk,
                        textAlign = TextAlign.Center,
                    )
                    if (!message.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.secondaryInk,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (bodyContent != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        bodyContent()
                    }
                }

                IosHairlineDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!dismissLabel.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onDismissButtonClick),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = dismissLabel,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = if (c.isBrutalist) FontWeight.Bold else FontWeight.Normal,
                                ),
                                color = if (c.isBrutalist) c.primaryInk else c.accent,
                            )
                        }
                        VerticalDivider(
                            modifier = Modifier.height(48.dp),
                            thickness = if (c.isBrutalist) 1.5.dp else 0.6.dp,
                            color = c.separator,
                        )
                    }

                    val confirmColor = when {
                        !confirmEnabled -> c.tertiaryInk
                        confirmDestructive -> c.negative
                        else -> c.accent
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable(enabled = confirmEnabled, onClick = onConfirm)
                            .then(if (confirmTestTag != null) Modifier.testTag(confirmTestTag) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = confirmLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = confirmColor,
                        )
                    }
                }
            }
        }
    }
}
