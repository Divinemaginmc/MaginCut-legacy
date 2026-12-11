package com.absolute.magincut.export

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.absolute.magincut.data.ClipEntity
import com.absolute.magincut.data.OverlayLayerEntity
import com.absolute.magincut.data.ProjectEntity
import com.absolute.magincut.timeline.AspectRatioPreset
import com.absolute.magincut.timeline.FilterPreset
import com.absolute.magincut.timeline.TransitionPreset
import com.absolute.magincut.timeline.effectiveDurationUs
import com.absolute.magincut.timeline.totalTimelineDurationUs
import kotlin.math.roundToInt

/**
 * Builds a unified Media3 [Composition] from a [ProjectEntity], its [ClipEntity] sequence,
 * and optional [OverlayLayerEntity] list.
 * Used for both real-time preview in CompositionPlayer and MP4 rendering in Transformer.
 */
@UnstableApi
object ProjectCompositionFactory {

    fun build(
        project: ProjectEntity,
        clips: List<ClipEntity>,
        overlays: List<OverlayLayerEntity> = emptyList(),
        includeBurnedOverlays: Boolean = false,
        targetShortEdge: Int = project.exportHeight.coerceIn(480, 1080)
    ): Composition {
        require(clips.isNotEmpty()) { "Add at least one clip to preview or export." }

        val aspect = AspectRatioPreset.fromId(project.aspectRatio)
        val layoutMode = if (project.canvasMode == "FILL") {
            Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
        } else {
            Presentation.LAYOUT_SCALE_TO_FIT
        }
        val targetDims = aspect.targetSize(targetShortEdge)
        val fps = project.exportFps.coerceIn(24, 60)
        var anyClipHasAudio = false

        val editedClips = clips.map { clip ->
            val audioProcessors = mutableListOf<AudioProcessor>()
            val videoEffects = mutableListOf<Effect>()

            val isImage = clip.mediaType == "IMAGE"
            val clipMuted = project.muteVideoAudio || clip.muted || isImage
            val safeSpeed = clip.speed.coerceIn(0.25f, 4.0f)

            if (!clipMuted) {
                anyClipHasAudio = true
                if (clip.volume != 1.0f) {
                    audioProcessors += GainFadeAudioProcessor(clip.volume)
                }
            }

            // Geometric transform: rotation, flip H/V, zoom
            val sx = (if (clip.flipHorizontal) -1f else 1f) * clip.zoomScale.coerceIn(1.0f, 2.5f)
            val sy = (if (clip.flipVertical) -1f else 1f) * clip.zoomScale.coerceIn(1.0f, 2.5f)
            val rot = clip.rotationDegrees % 360f
            if (sx != 1f || sy != 1f || rot != 0f) {
                videoEffects += ScaleAndRotateTransformation.Builder()
                    .setScale(sx, sy)
                    .setRotationDegrees(rot)
                    .build()
            }

            // Color filter + manual adjustments
            val filter = FilterPreset.fromId(clip.filterPreset)
            if (filter.grayscale) {
                videoEffects += RgbFilter.createGrayscaleFilter()
            }
            val warmth = clip.warmth.coerceIn(-0.5f, 0.5f)
            val redScale = (filter.red * (1f + warmth * 0.35f)).coerceIn(0.4f, 1.8f)
            val greenScale = filter.green.coerceIn(0.4f, 1.8f)
            val blueScale = (filter.blue * (1f - warmth * 0.35f)).coerceIn(0.4f, 1.8f)
            if (redScale != 1f || greenScale != 1f || blueScale != 1f) {
                videoEffects += RgbAdjustment.Builder()
                    .setRedScale(redScale)
                    .setGreenScale(greenScale)
                    .setBlueScale(blueScale)
                    .build()
            }

            val totalContrast = (filter.contrast + clip.contrast).coerceIn(-0.8f, 0.8f)
            if (totalContrast != 0f) {
                videoEffects += Contrast(totalContrast)
            }
            val totalBrightness = (filter.brightness + clip.brightness).coerceIn(-0.6f, 0.6f)
            if (totalBrightness != 0f) {
                videoEffects += Brightness(totalBrightness)
            }
            val totalSat = ((filter.saturationDelta + clip.saturation) * 100f).coerceIn(-100f, 100f)
            if (!filter.grayscale && totalSat != 0f) {
                videoEffects += HslAdjustment.Builder()
                    .adjustSaturation(totalSat)
                    .build()
            }

            // Transition-in effect
            val transition = TransitionPreset.fromId(clip.transitionIn)
            if (transition != TransitionPreset.NONE) {
                val clipDur = clip.effectiveDurationUs()
                val transDur = clip.transitionDurationUs.coerceIn(150_000L, (clipDur / 2).coerceAtLeast(150_000L))
                when (transition) {
                    TransitionPreset.ZOOM_IN -> videoEffects += TransitionZoomMatrix(transDur)
                    TransitionPreset.CROSSFADE,
                    TransitionPreset.DIP_BLACK,
                    TransitionPreset.FLASH_WHITE -> videoEffects += TransitionRgbMatrix(transition, transDur)
                    TransitionPreset.NONE -> Unit
                }
            }

            // Per-clip Presentation normalizes all clips in multi-clip timelines to uniform dimensions
            if (targetDims != null) {
                videoEffects += Presentation.createForWidthAndHeight(targetDims.first, targetDims.second, layoutMode)
            } else {
                videoEffects += Presentation.createForHeight(targetShortEdge)
            }

            if (isImage) {
                val durMs = (clip.effectiveDurationUs() / 1000L).coerceAtLeast(250L)
                val item = MediaItem.Builder()
                    .setUri(Uri.parse(clip.uri))
                    .setImageDurationMs(durMs)
                    .build()
                EditedMediaItem.Builder(item)
                    .setFrameRate(fps)
                    .setRemoveAudio(true)
                    .setEffects(Effects(emptyList(), videoEffects))
                    .build()
            } else {
                if (safeSpeed != 1.0f) {
                    val speedProvider = object : SpeedProvider {
                        override fun getSpeed(timeUs: Long): Float = safeSpeed
                        override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
                    }
                    val speedPair = Effects.createExperimentalSpeedChangingEffect(speedProvider)
                    if (!clipMuted) audioProcessors += speedPair.first
                    videoEffects += speedPair.second
                }
                val startMs = (clip.inUs / 1000L).coerceAtLeast(0L)
                val endMs = (clip.outUs / 1000L).coerceAtLeast(startMs + 50L)
                val item = MediaItem.Builder()
                    .setUri(Uri.parse(clip.uri))
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(startMs)
                            .setEndPositionMs(endMs)
                            .build()
                    )
                    .build()
                val builder = EditedMediaItem.Builder(item)
                    .setRemoveAudio(clipMuted)
                    .setEffects(Effects(audioProcessors, videoEffects))
                if (clip.sourceDurationUs > 0L) {
                    builder.setDurationUs(clip.sourceDurationUs)
                }
                builder.build()
            }
        }

        val sequences = mutableListOf<EditedMediaItemSequence>()
        sequences += EditedMediaItemSequence.Builder(editedClips).build()

        val totalProjectUs = totalTimelineDurationUs(clips)
        val hasBgAudio = !project.bgAudioUri.isNullOrBlank() && project.bgAudioDurationUs > 0L && project.bgAudioVolume > 0f
        if (hasBgAudio) {
            val bgUri = Uri.parse(project.bgAudioUri)
            val audioDurUs = project.bgAudioDurationUs
            val audioItemBuilder = MediaItem.Builder().setUri(bgUri)
            if (!project.bgAudioLoop && audioDurUs > totalProjectUs) {
                audioItemBuilder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(0L)
                        .setEndPositionMs((totalProjectUs / 1000L).coerceAtLeast(100L))
                        .build()
                )
            }
            val effectiveBgDur = if (project.bgAudioLoop) totalProjectUs else minOf(audioDurUs, totalProjectUs)
            val bgProcessor = GainFadeAudioProcessor(
                gain = project.bgAudioVolume.coerceIn(0f, 2f),
                totalDurationUs = effectiveBgDur,
                fadeInUs = if (project.bgAudioFadeIn) 900_000L else 0L,
                fadeOutUs = if (project.bgAudioFadeOut) 1_100_000L else 0L
            )
            val editedBg = EditedMediaItem.Builder(audioItemBuilder.build())
                .setRemoveVideo(true)
                .setDurationUs(audioDurUs)
                .setEffects(Effects(listOf(bgProcessor), emptyList()))
                .build()
            sequences += EditedMediaItemSequence.Builder(listOf(editedBg))
                .setIsLooping(project.bgAudioLoop)
                .build()
        }

        val globalEffects = mutableListOf<Effect>()
        if (includeBurnedOverlays && overlays.isNotEmpty()) {
            val overlayWidth = targetDims?.first ?: ((targetShortEdge * 9f / 16f).roundToInt().coerceAtLeast(480))
            val textureOverlays: List<TextureOverlay> = overlays.map { layer ->
                AnimatedLayerBitmapOverlay(layer, overlayWidth)
            }
            globalEffects += OverlayEffect(textureOverlays)
        }

        val builder = Composition.Builder(sequences)
            .experimentalSetForceAudioTrack(anyClipHasAudio || hasBgAudio)
        if (globalEffects.isNotEmpty()) {
            builder.setEffects(Effects(emptyList(), globalEffects))
        }
        return builder.build()
    }
}
