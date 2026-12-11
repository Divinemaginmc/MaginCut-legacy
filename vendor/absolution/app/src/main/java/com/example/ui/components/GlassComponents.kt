package com.example.ui.components

import com.example.engine.studio.absEditable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.AppSettings
import com.example.model.BackdropMode
import com.example.engine.theme.frostedGlass
import com.example.util.BitmapStudioUtils
import com.example.ui.theme.CapCutSkyWashMid
import com.example.ui.theme.CapCutSkyWashTop
import com.example.ui.theme.GoogleBlue
import com.example.ui.theme.GoogleGreen
import com.example.ui.theme.GoogleRed
import com.example.ui.theme.GoogleYellow
import com.example.ui.theme.IchigoCrimson
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.IchigoGold
import com.example.ui.theme.IchigoViolet
import com.example.ui.theme.NeonIndigoCanvas
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.NeonViolet

val LocalCardOpacity = compositionLocalOf { 0.96f }
val LocalHasBackdropMedia = compositionLocalOf { false }

/**
 * Transformative atmospheric backdrop supporting:
 * - Clean Studio (CapCut airy sky-blue top wash in Light, clean dark surface in Dark)
 * - Bundled neon anime wallpaper
 * - Custom Gallery photo via Photo Picker
 * Plus user-controlled Blur, Dim scrim, Card Opacity, and the faint "ABSOLUTION" watermark.
 */
@Composable
fun AtmosphericBackdrop(
    settings: AppSettings = AppSettings(),
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val context = LocalContext.current
    val bgColor = MaterialTheme.colorScheme.background
    val isLight = bgColor.luminance() > 0.5f

    // Deluxe Glow is its own wallpaper choice now: every other choice (CapCut Sky, Clean Studio, art, photo)
    // is drawn exactly as picked, whatever the theme.
    val deluxeBackdrop = settings.backdropMode == BackdropMode.DELUXE_GLOW
    val deluxePalette by com.example.engine.theme.ThemeEngine.palette.collectAsState()

    val hasMediaBackdrop = settings.backdropMode == BackdropMode.ICHIGO_ARTWORK ||
        (settings.backdropMode == BackdropMode.CUSTOM_PHOTO && !settings.customBackdropUri.isNullOrBlank())

    val effectiveCardOpacity = if (hasMediaBackdrop) settings.cardOpacity.coerceIn(0.55f, 1.0f) else 1.0f

    // Wallpaper sampling for dynamic text contrast (bundled art and custom photos).
    val wallpaper = if (settings.backdropMode == BackdropMode.ICHIGO_ARTWORK) {
        rememberPreparedWallpaper(resId = R.drawable.bg_nexus_pink, blurDp = settings.backdropBlurDp)
    } else null
    val artLuminance = rememberBitmapLuminance("res:${R.drawable.bg_nexus_pink}", wallpaper)
    val photoUri = settings.customBackdropUri?.takeIf { settings.backdropMode == BackdropMode.CUSTOM_PHOTO }
    val photoLuminance = rememberPhotoLuminance(photoUri)
    val userDim = if (isLight) {
        (settings.backdropDimAlpha + 0.28f).coerceIn(0.28f, 0.88f)
    } else {
        settings.backdropDimAlpha.coerceIn(0.10f, 0.85f)
    }
    val tone = remember(settings.backdropMode, artLuminance, photoLuminance, isLight, userDim, bgColor, deluxeBackdrop) {
        when {
            deluxeBackdrop -> WallpaperContrast.resolve(bgColor.luminance(), !isLight, 0f)
            // Bright airy sky: dark text straight on it, no scrim needed (the dark Nexus cards stand out).
            settings.backdropMode == BackdropMode.CAPCUT_SKY -> WallpaperContrast.resolve(WallpaperContrast.CAPCUT_SKY_LUMINANCE, !isLight, 0f)
            settings.backdropMode == BackdropMode.ICHIGO_ARTWORK -> WallpaperContrast.resolve(artLuminance, !isLight, userDim)
            settings.backdropMode == BackdropMode.CUSTOM_PHOTO && photoUri != null -> WallpaperContrast.resolve(photoLuminance, !isLight, userDim)
            else -> WallpaperContrast.resolve(bgColor.luminance(), !isLight, 0f)
        }
    }
    val animatedScrim by animateFloatAsState(
        targetValue = tone.scrimAlpha,
        animationSpec = androidx.compose.animation.core.tween(360),
        label = "wallpaper_scrim"
    )
    val wallpaperText by androidx.compose.animation.animateColorAsState(
        targetValue = tone.text,
        animationSpec = androidx.compose.animation.core.tween(360),
        label = "wallpaper_text"
    )
    val baseScheme = MaterialTheme.colorScheme
    val applyTone = hasMediaBackdrop || (settings.backdropMode == BackdropMode.CAPCUT_SKY && !deluxeBackdrop)
    val toneScheme = remember(baseScheme, wallpaperText, tone.textMuted, applyTone) {
        if (applyTone) baseScheme.copy(onBackground = wallpaperText) else baseScheme
    }
    // Status/navigation bar icons follow the wallpaper too (dark icons on the bright sky).
    SystemBarIconsEffect(darkIcons = !tone.lightText)

    CompositionLocalProvider(
        LocalCardOpacity provides effectiveCardOpacity,
        LocalHasBackdropMedia provides hasMediaBackdrop,
        LocalWallpaperTone provides tone
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(bgColor)
        ) {
            if (deluxeBackdrop) {
                com.example.engine.theme.DeluxeBackdrop(deluxePalette, Modifier.fillMaxSize())
            } else when (settings.backdropMode) {
                BackdropMode.DELUXE_GLOW -> {
                    com.example.engine.theme.DeluxeBackdrop(deluxePalette, Modifier.fillMaxSize())
                }

                BackdropMode.CAPCUT_SKY -> {
                    CapCutSkyWallpaper(modifier = Modifier.fillMaxSize())
                }

                BackdropMode.CLEAN_SURFACE -> {
                    if (isLight) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(290.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            CapCutSkyWashTop.copy(alpha = 0.72f),
                                            CapCutSkyWashMid.copy(alpha = 0.42f),
                                            bgColor.copy(alpha = 0f)
                                        )
                                    )
                                )
                        )
                    }
                }

                BackdropMode.ICHIGO_ARTWORK -> {
                    val wallpaperAlpha by animateFloatAsState(
                        targetValue = if (wallpaper != null) 1f else 0f,
                        animationSpec = androidx.compose.animation.core.tween(280),
                        label = "wallpaper_fade_in"
                    )
                    if (wallpaper != null) {
                        Image(
                            bitmap = wallpaper,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = wallpaperAlpha }
                        )
                    }
                    // Contrast scrim: strength comes from the measured wallpaper (see WallpaperContrast),
                    // deeper toward the bottom where cards and the nav sit, plus Nexus pink glows.
                    val s = animatedScrim
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        tone.scrim.copy(alpha = s),
                                        tone.scrim.copy(alpha = (s + 0.06f).coerceAtMost(0.92f)),
                                        tone.scrim.copy(alpha = (s + 0.22f).coerceIn(0.2f, 0.94f))
                                    )
                                )
                            )
                            .drawBehind {
                                drawRect(
                                    Brush.radialGradient(
                                        colors = listOf(NeonMagenta.copy(alpha = 0.18f), Color.Transparent),
                                        center = Offset(0f, size.height * 0.10f),
                                        radius = size.maxDimension * 0.55f
                                    )
                                )
                                drawRect(
                                    Brush.radialGradient(
                                        colors = listOf(NeonViolet.copy(alpha = 0.14f), Color.Transparent),
                                        center = Offset(size.width, size.height * 0.92f),
                                        radius = size.maxDimension * 0.55f
                                    )
                                )
                            }
                    )
                }

                BackdropMode.CUSTOM_PHOTO -> {
                    val uri = settings.customBackdropUri
                    if (!uri.isNullOrBlank()) {
                        val blurModifier = if (settings.backdropBlurDp > 0.5f) {
                            Modifier.blur(settings.backdropBlurDp.dp)
                        } else {
                            Modifier
                        }
                        AsyncImage(
                            model = remember(uri, context) {
                                ImageRequest.Builder(context).data(uri).crossfade(false).build()
                            },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(blurModifier)
                        )
                        // Scrim colour and strength follow the photo's measured brightness.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(tone.scrim.copy(alpha = animatedScrim))
                        )
                    }
                }
            }

            // Faint Watermark Layer ("ABSOLUTION" or user-customized in Settings)
            if (settings.watermarkEnabled && settings.watermarkText.isNotBlank()) {
                val watermarkColor = if (tone.lightText) Color.White else MaterialTheme.colorScheme.primary
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(settings.watermarkOpacity.coerceIn(0.02f, 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = settings.watermarkText.uppercase(),
                        fontSize = 42.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 10.sp,
                        color = watermarkColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.rotate(-22f)
                    )
                }
            }

            MaterialTheme(colorScheme = toneScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
                CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides if (applyTone) wallpaperText else MaterialTheme.colorScheme.onBackground
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * Crisp card/surface respecting backdrop transparency when image/artwork backdrops are active.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = nexusCutShape(10.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    shadowElevation: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val cardOpacity = LocalCardOpacity.current
    val resolvedColor = remember(containerColor, cardOpacity) {
        if (cardOpacity < 0.99f) {
            containerColor.copy(alpha = (containerColor.alpha * cardOpacity).coerceIn(0.45f, 1f))
        } else {
            containerColor
        }
    }
    val borderStroke = remember(borderColor) { BorderStroke(1.dp, borderColor) }
    val interactiveModifier = if (onClick != null) {
        Modifier
            .clip(shape)
            .clickable(onClick = onClick)
    } else {
        Modifier
    }

    if (com.example.engine.theme.LocalFrostedGlass.current) {
        // Deluxe: a see-through frosted pane. The caller's colour survives only as a faint tint; no shadow,
        // because an elevation shadow shows through translucent glass as a dark smudge.
        val tint = containerColor.copy(alpha = (containerColor.alpha * 0.22f).coerceAtMost(0.22f))
        Surface(
            color = Color.Transparent,
            shape = shape,
            modifier = modifier.frostedGlass(shape, tint).then(interactiveModifier),
            content = content
        )
        return
    }

    Surface(
        color = resolvedColor,
        shape = shape,
        shadowElevation = shadowElevation,
        border = borderStroke,
        modifier = modifier.then(interactiveModifier),
        content = content
    )
}

/**
 * Small crisp 4-color Google "G" emblem drawn cleanly on Canvas without external bitmaps.
 */
@Composable
fun GoogleGLogo(
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val strokeWidth = this.size.minDimension * 0.22f
        val inset = strokeWidth / 2f
        val arcSize = Size(this.size.width - strokeWidth, this.size.height - strokeWidth)
        val topLeft = Offset(inset, inset)

        // Top red arc
        drawArc(
            color = GoogleRed,
            startAngle = -145f,
            sweepAngle = 105f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Left yellow arc
        drawArc(
            color = GoogleYellow,
            startAngle = 140f,
            sweepAngle = 78f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Bottom green arc
        drawArc(
            color = GoogleGreen,
            startAngle = 35f,
            sweepAngle = 108f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Right blue arc
        drawArc(
            color = GoogleBlue,
            startAngle = -5f,
            sweepAngle = 52f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
        )
        // Horizontal blue crossbar
        val cy = this.size.height / 2f
        drawLine(
            color = GoogleBlue,
            start = Offset(this.size.width * 0.50f, cy),
            end = Offset(this.size.width - inset * 0.6f, cy),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}

/**
 * App logo with clean 1:1 crop and crisp border.
 */
@Composable
fun GlowingBrandLogo(
    size: Dp,
    cornerRadius: Dp = 14.dp,
    @Suppress("UNUSED_PARAMETER") glowIntensity: Float = 0.35f,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderColor = MaterialTheme.colorScheme.outline

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.absEditable("brand.logo", "Absolution logo").size(size)
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_absolute_magin_icon),
            contentDescription = "Absolution logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .aspectRatio(1f)
                .clip(shape)
                .border(width = 1.dp, color = borderColor, shape = shape)
        )
    }
}

/**
 * Resilient user profile picture that always renders an anime neon gradient + bold initial
 * fallback behind Coil AsyncImage and gracefully reveals the fallback if the URI fails or is blank.
 */
@Composable
fun ProfileAvatar(
    avatarUri: String?,
    displayName: String,
    size: Dp,
    borderWidth: Dp = 1.5.dp,
    borderColor: Color = IchigoCyan,
    borderBrush: Brush? = null,
    showBrandLogoFallback: Boolean = false,
    contentDescription: String = "Profile picture",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var loadFailed by remember(avatarUri) { mutableStateOf(false) }
    val initial = remember(displayName) {
        displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
    }
    val gradientColors = remember(displayName) {
        when ((displayName.hashCode() and 0x7fffffff) % 3) {
            0 -> listOf(Color(0xFF0A2239), Color(0xFF1D4E89), Color(0xFF06B6D4))
            1 -> listOf(Color(0xFF280D2B), Color(0xFF831843), Color(0xFFFF2A5F))
            else -> listOf(Color(0xFF1A103D), Color(0xFF4C1D95), Color(0xFF06B6D4))
        }
    }

    val borderModifier = if (borderWidth > 0.dp) {
        if (borderBrush != null) {
            Modifier.border(width = borderWidth, brush = borderBrush, shape = CircleShape)
        } else {
            Modifier.border(width = borderWidth, color = borderColor, shape = CircleShape)
        }
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.absEditable("avatar", "Profile avatars")
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(gradientColors))
            .then(borderModifier)
    ) {
        if (showBrandLogoFallback && displayName.isBlank()) {
            Image(
                painter = painterResource(id = R.drawable.ic_absolute_magin_icon),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else {
            Text(
                text = initial,
                fontSize = (size.value * 0.40f).coerceIn(11f, 34f).sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                textAlign = TextAlign.Center
            )
        }

        val dataImageBitmap = remember(avatarUri) {
            if (avatarUri?.startsWith("data:image", ignoreCase = true) == true) {
                BitmapStudioUtils.decodeDataImageUri(avatarUri)?.asImageBitmap()
            } else {
                null
            }
        }

        if (dataImageBitmap != null) {
            Image(
                bitmap = dataImageBitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else if (!avatarUri.isNullOrBlank() &&
            !avatarUri.startsWith("data:image", ignoreCase = true) &&
            !loadFailed
        ) {
            AsyncImage(
                model = remember(avatarUri, context) {
                    ImageRequest.Builder(context)
                        .data(avatarUri)
                        .crossfade(true)
                        .build()
                },
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                onSuccess = { loadFailed = false },
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        }
    }
}

data class FloatingNavDestination<T>(
    val route: T,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0,
    val testTag: String,
    val guideTarget: GuideTarget? = null
)

/**
 * Pinterest-style compact floating navigation: a centred row of separate rounded glass tiles
 * (icon + label) that floats just above the system navigation bar instead of a full-width pill.
 * Selection changes are smooth colour/glow crossfades (no bouncy springs); the Plus shuriken does a
 * single eased half-turn.
 */
@Composable
fun <T> FloatingGlassNavBar(
    destinations: List<FloatingNavDestination<T>>,
    currentRoute: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var shurikenSpinTarget by remember { mutableFloatStateOf(0f) }
    val shurikenRotation by animateFloatAsState(
        targetValue = shurikenSpinTarget,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 620,
            easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
        ),
        label = "nav_shuriken_spin"
    )

    val frosted = com.example.engine.theme.LocalFrostedGlass.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
    ) {
        destinations.forEach { dest ->
            val selected = dest.route == currentRoute
            val isShurikenAdd = dest.testTag == "nav_tab_add"
            val selectFraction by animateFloatAsState(
                targetValue = if (selected) 1f else 0f,
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = 280,
                    easing = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                ),
                label = "nav_select_${dest.testTag}"
            )
            val tintColor = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.66f), Color.White, selectFraction)
            val tileShape = nexusCutShape(11.dp)

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 62.dp, height = 56.dp)
                    .let { mod ->
                        if (dest.guideTarget != null) mod.registerGuideTarget(dest.guideTarget) else mod
                    }
                    // Deluxe: frosted glass tiles, no shadow (it would show through the glass as a smudge).
                    .let { if (frosted) it else it.shadow(10.dp, tileShape, clip = false, ambientColor = Color.Black, spotColor = NeonMagenta) }
                    .clip(tileShape)
                    // Nexus tiles: wine glass at rest, solid hot-pink "JOIN TO BETA" fill when selected.
                    .let { if (frosted) it.frostedGlass(tileShape, edge = false) else it.background(Color(0xF0240818)) }
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                NeonMagenta.copy(alpha = 0.95f * selectFraction),
                                Color(0xFFFF4FB0).copy(alpha = 0.90f * selectFraction)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = if (frosted) {
                            // Light-catching glass edge (bright top-left, dim bottom-right).
                            Brush.linearGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.50f + 0.30f * selectFraction),
                                    Color.White.copy(alpha = 0.08f + 0.30f * selectFraction)
                                )
                            )
                        } else Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.10f + 0.55f * selectFraction),
                                NeonMagenta.copy(alpha = 0.35f + 0.45f * (1f - selectFraction))
                            )
                        ),
                        shape = tileShape
                    )
                    .drawBehind {
                        // White leading bar on the selected tile (from the Nexus CTA button).
                        if (selectFraction > 0.01f) {
                            drawRect(
                                color = Color.White.copy(alpha = selectFraction),
                                topLeft = Offset(0f, size.height * 0.22f),
                                size = Size(3.dp.toPx(), size.height * 0.56f * selectFraction)
                            )
                        }
                    }
                    .clickable(
                        indication = ripple(bounded = true),
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {
                            if (isShurikenAdd) shurikenSpinTarget += 180f
                            if (!selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(dest.route)
                        }
                    )
                    .testTag(dest.testTag)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp)
                ) {
                    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
                    when {
                        isShurikenAdd -> {
                            NarutoShurikenIcon(
                                modifier = Modifier.size(22.dp),
                                tint = if (selected) Color.White else NeonMagenta,
                                ringGleam = if (selected) NeonMagenta else Color.White,
                                rotationDegrees = shurikenRotation
                            )
                        }
                        dest.badgeCount > 0 -> {
                            BadgedBox(
                                badge = {
                                    Badge(containerColor = IchigoCrimson, contentColor = Color.White) {
                                        Text("${dest.badgeCount}", fontSize = 9.sp)
                                    }
                                }
                            ) {
                                Icon(imageVector = icon, contentDescription = dest.label, tint = tintColor, modifier = Modifier.size(22.dp))
                            }
                        }
                        else -> {
                            Icon(imageVector = icon, contentDescription = dest.label, tint = tintColor, modifier = Modifier.size(22.dp))
                        }
                    }
                    Text(
                        text = dest.label.uppercase(),
                        fontFamily = com.example.ui.theme.ChakraPetchFontFamily,
                        fontStyle = if (selected) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.Bold,
                        color = tintColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Lightweight static skeleton cards for fast loading.
 */
@Composable
fun MemorySkeletonList(
    count: Int = 3,
    modifier: Modifier = Modifier
) {
    val placeholderColor = MaterialTheme.colorScheme.surfaceVariant

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        repeat(count) { index ->
            GlassSurface(
                shape = nexusCutShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(nexusCutShape(7.dp))
                            .background(placeholderColor)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(placeholderColor)
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(if (index % 2 == 0) 0.72f else 0.56f)
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(placeholderColor)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(placeholderColor)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Smooth-scrolling fix: the full-resolution 1080x2340 wallpaper used to be decoded on the main thread
 * during the first frame (startup hitch) and blurred with a full-screen RenderEffect.
 * Now it is decoded once on a background thread, downsampled, and pre-blurred on the CPU at a tiny
 * size. It is drawn with bilinear upscaling, so the backdrop costs one cheap bitmap draw per frame and
 * survives tab switches and rotation through the cache.
 */
private object WallpaperCache {
    private val cache = HashMap<String, android.graphics.Bitmap>()

    @Synchronized
    fun get(key: String): android.graphics.Bitmap? = cache[key]

    @Synchronized
    fun put(key: String, bitmap: android.graphics.Bitmap) {
        if (cache.size > 3) cache.clear()
        cache[key] = bitmap
    }
}

@Composable
private fun rememberPreparedWallpaper(resId: Int, blurDp: Float): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val screenWidthPx = context.resources.displayMetrics.widthPixels
    // Bucket the blur so dragging the slider doesn't re-decode on every tiny change.
    val blurBucket = (blurDp * 2f).toInt().coerceAtLeast(0)
    val key = "$resId:$blurBucket:$screenWidthPx"
    val state = androidx.compose.runtime.produceState(
        initialValue = WallpaperCache.get(key)?.asImageBitmap(),
        key1 = key
    ) {
        if (value != null) return@produceState
        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { prepareWallpaper(context, resId, blurBucket / 2f * density, screenWidthPx) }.getOrNull()
        }
        if (bmp != null) {
            WallpaperCache.put(key, bmp)
            value = bmp.asImageBitmap()
        }
    }
    return state.value
}

private fun prepareWallpaper(
    context: android.content.Context,
    resId: Int,
    blurRadiusPx: Float,
    screenWidthPx: Int
): android.graphics.Bitmap? {
    val res = context.resources
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeResource(res, resId, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= (screenWidthPx * 0.66f)) sample *= 2
    val opts = android.graphics.BitmapFactory.Options().apply {
        inSampleSize = sample
        inScaled = false
        inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
    }
    val decoded = android.graphics.BitmapFactory.decodeResource(res, resId, opts) ?: return null
    if (blurRadiusPx < 1f) return decoded

    // Scale the blur radius into decoded-image pixels, shrink so that ~3px of box blur at the small
    // size matches the requested radius, then upscale back with bilinear filtering when drawing.
    val radiusInImage = blurRadiusPx * decoded.width / screenWidthPx.coerceAtLeast(1)
    val factor = (radiusInImage / 3f).coerceIn(1f, 24f)
    val smallW = (decoded.width / factor).toInt().coerceAtLeast(8)
    val smallH = (decoded.height / factor).toInt().coerceAtLeast(8)
    val small = android.graphics.Bitmap.createScaledBitmap(decoded, smallW, smallH, true)
    if (small !== decoded) decoded.recycle()
    return boxBlur(small, radius = 2, passes = 3)
}

private fun boxBlur(src: android.graphics.Bitmap, radius: Int, passes: Int): android.graphics.Bitmap {
    val w = src.width
    val h = src.height
    val a = IntArray(w * h)
    src.getPixels(a, 0, w, 0, 0, w, h)
    val b = IntArray(w * h)
    repeat(passes) {
        blurLine(a, b, w, h, radius, horizontal = true)
        blurLine(b, a, w, h, radius, horizontal = false)
    }
    val out = src.copy(android.graphics.Bitmap.Config.ARGB_8888, true) ?: return src
    out.setPixels(a, 0, w, 0, 0, w, h)
    if (out !== src) src.recycle()
    return out
}

private fun blurLine(input: IntArray, output: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
    val lines = if (horizontal) h else w
    val len = if (horizontal) w else h
    val div = (2 * r + 1)
    for (line in 0 until lines) {
        var sa = 0; var sr = 0; var sg = 0; var sb = 0
        fun idx(i: Int): Int {
            val c = i.coerceIn(0, len - 1)
            return if (horizontal) line * w + c else c * w + line
        }
        for (i in -r..r) {
            val p = input[idx(i)]
            sa += p ushr 24; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF
        }
        for (i in 0 until len) {
            output[idx(i)] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
            val pOut = input[idx(i - r)]
            val pIn = input[idx(i + r + 1)]
            sa += (pIn ushr 24) - (pOut ushr 24)
            sr += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
            sg += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
            sb += (pIn and 0xFF) - (pOut and 0xFF)
        }
    }
}


/**
 * CapCut-style airy sky wallpaper: soft blue gradient from the top fading to near-white, with
 * gentle white cloud glows. Default wallpaper of the app.
 */
@Composable
fun CapCutSkyWallpaper(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFFB9DCFF),
                    0.30f to CapCutSkyWashTop,
                    0.62f to CapCutSkyWashMid,
                    1f to Color(0xFFF7FAFF)
                )
            )
            .drawBehind {
                fun cloud(cx: Float, cy: Float, r: Float, a: Float) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color.White.copy(alpha = a), Color.White.copy(alpha = 0f)),
                            center = Offset(cx, cy),
                            radius = r
                        ),
                        radius = r,
                        center = Offset(cx, cy)
                    )
                }
                val w = size.width
                val h = size.height
                cloud(w * 0.18f, h * 0.10f, w * 0.55f, 0.55f)
                cloud(w * 0.86f, h * 0.20f, w * 0.48f, 0.45f)
                cloud(w * 0.50f, h * 0.46f, w * 0.70f, 0.35f)
                cloud(w * 0.10f, h * 0.78f, w * 0.60f, 0.40f)
            }
    )
}
