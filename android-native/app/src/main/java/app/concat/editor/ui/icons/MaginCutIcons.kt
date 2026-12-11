// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer Abdullah

package app.concat.editor.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Hand-drawn phone-first glyphs for MaginCut's home and create flow. */
object MaginCutIcons {
    private fun outline(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { data ->
                addPath(
                    pathData = addPathNodes(data),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Cut by lazy {
        outline(
            "magincut-clapper",
            "M4 8h16v12H4z",
            "M4 8l3-4h16l-3 4",
            "M7 12v4 M11 12v4 M15 12v4",
        )
    }

    val Captions by lazy {
        outline(
            "magincut-captions",
            "M4 5h16v12H9l-5 3z",
            "M8 10h8 M8 13h5",
        )
    }

    val Templates by lazy {
        outline(
            "magincut-templates",
            "M4 4h7v7H4z",
            "M13 4h7v7h-7z",
            "M4 13h7v7H4z",
            "M13 13h7v7h-7z",
        )
    }

    val Sparkle by lazy {
        outline(
            "magincut-sparkle",
            "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8L12 3z",
            "M19 15v5 M16.5 17.5h5",
        )
    }
}
