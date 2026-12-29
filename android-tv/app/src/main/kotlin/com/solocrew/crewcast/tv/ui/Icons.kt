package com.solocrew.crewcast.tv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object Icons {
    val Computer = outline("M5.6 4.5h12.8a1.6 1.6 0 0 1 1.6 1.6v7.8a1.6 1.6 0 0 1-1.6 1.6H5.6A1.6 1.6 0 0 1 4 13.9V6.1a1.6 1.6 0 0 1 1.6-1.6z", "M2 19h20")
    val Plus = outline("M12 5v14", "M5 12h14")
    val Folder = outline("M3 7a2 2 0 0 1 2-2h4l2 2.5h8a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val Network = outline("M2 8.8a15 15 0 0 1 20 0", "M5 12.7a10.5 10.5 0 0 1 14 0", "M8.5 16.3a5.5 5.5 0 0 1 7 0", "M12 20h.01")
    val Check = outline("M20 6 9 17l-5-5")
    val Backspace = outline("M8.5 5H20a1.5 1.5 0 0 1 1.5 1.5v11A1.5 1.5 0 0 1 20 19H8.5L2.5 12z", "M12 9.5l5 5", "M17 9.5l-5 5")
    val Audio = outline("M4 9.5v5h3.5L12 18.5v-13L7.5 9.5z", "M15.5 9a4.2 4.2 0 0 1 0 6", "M18 6.5a8 8 0 0 1 0 11")
    val Subtitles = outline("M3 6h18v12H3z", "M7 14h5", "M15 14h2")
    val Back10 = outline("M4.5 9A8.5 8.5 0 1 1 3.5 13", "M4 4v5h5")
    val Forward10 = outline("M19.5 9A8.5 8.5 0 1 0 20.5 13", "M20 4v5h-5")
    val Play = solid("M7 4.5v15l12.5-7.5z")
    val Pause = solid("M6.5 5h4v14h-4z", "M13.5 5h4v14h-4z")

    private fun builder() = ImageVector.Builder(
        defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    )

    private fun outline(vararg paths: String): ImageVector = builder().apply {
        for (path in paths) {
            addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    private fun solid(vararg paths: String): ImageVector = builder().apply {
        for (path in paths) addPath(pathData = addPathNodes(path), fill = SolidColor(Color.White))
    }.build()
}
