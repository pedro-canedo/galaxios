package com.watchbridge.ui.theme

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The line symbols of Elo, drawn on a 24-unit grid; Icon tints them. */
object EloIcons {
    val Back: ImageVector by lazy { line("Back", "M15 5l-7 7 7 7") }
    val Battery: ImageVector by lazy { line("Battery", "M2 6h18v12H2ZM23 10v4M5 9h10v6H5Z") }
    val Bell: ImageVector by lazy { line("Bell", "M3 17q3-3 3-9a6 6 0 0 1 12 0q0 6 3 9ZM10 21h4") }
    val Camera: ImageVector by lazy { line("Camera", "M3 7h4l2-3h6l2 3h6v13H2V7ZM16 13a4 4 0 1 1-8 0 4 4 0 1 1 8 0") }
    val Chart: ImageVector by lazy { line("Chart", "M4 20v-7M10 20V7M16 20V3M22 20v-9") }
    val Check: ImageVector by lazy { line("Check", "M4 12l5 5L20 6") }
    val Chevron: ImageVector by lazy { line("Chevron", "M9 5l7 7-7 7") }
    val Grid: ImageVector by lazy { line("Grid", "M3 3h7v7H3ZM14 3h7v7h-7ZM3 14h7v7H3ZM14 14h7v7h-7Z") }
    val Heart: ImageVector by lazy { line("Heart", "M12 21 3 12C-3 4 8 0 12 7 16 0 27 4 21 12Z") }
    val Home: ImageVector by lazy { line("Home", "M3 11l9-8 9 8v10h-6v-7H9v7H3Z") }
    val Link: ImageVector by lazy { line("Link", "M10 13a5 5 0 0 0 7 .1l3-3a5 5 0 0 0-7-7l-2 2M14 11a5 5 0 0 0-7-.1l-3 3a5 5 0 0 0 7 7l2-2") }
    val Mic: ImageVector by lazy { line("Mic", "M9 6a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0ZM5 11a7 7 0 0 0 14 0M12 18v4") }
    val Minus: ImageVector by lazy { line("Minus", "M5 12h14") }
    val Moon: ImageVector by lazy { line("Moon", "M19 17A10 10 0 0 1 7 4a9 9 0 1 0 12 13Z") }
    val Music: ImageVector by lazy { line("Music", "M9 17V6l11-3v12M9 17a3.5 3 0 1 1-7 0 3.5 3 0 1 1 7 0M20 15a3.5 3 0 1 1-7 0 3.5 3 0 1 1 7 0") }
    val Next: ImageVector by lazy { line("Next", "M5 5v14l11-7ZM19 5v14") }
    val Pause: ImageVector by lazy { line("Pause", "M8 5v14M16 5v14") }
    val Phone: ImageVector by lazy { line("Phone", "M5 3h4l2 5-3 2q2 4 6 6l2-3 5 2v4q0 3-5 2Q5 18 3 7q-1-4 2-4Z") }
    val Pin: ImageVector by lazy { line("Pin", "M12 22Q4 13 4 9a8 8 0 1 1 16 0q0 4-8 13ZM15 9a3 3 0 1 1-6 0 3 3 0 1 1 6 0") }
    val Play: ImageVector by lazy { line("Play", "M7 4v16l13-8Z") }
    val Plus: ImageVector by lazy { line("Plus", "M5 12h14M12 5v14") }
    val Previous: ImageVector by lazy { line("Previous", "M19 5v14L8 12ZM5 5v14") }
    val Pulse: ImageVector by lazy { line("Pulse", "M1 13h5l3-9 5 16 3-7h6") }
    val Refresh: ImageVector by lazy { line("Refresh", "M21 10A9 9 0 1 0 20 17M21 4v6h-6") }
    val Run: ImageVector by lazy { line("Run", "M15 4a1.5 1.5 0 1 1 3 0 1.5 1.5 0 1 1-3 0M5 10l4-4 5 2-4 6 5 2-1 6M14 8l3 4h4M9 14l-3 5H2") }
    val Share: ImageVector by lazy { line("Share", "M12 15V2m-5 5 5-5 5 5M5 10H3v11h18V10h-2") }
    val Star: ImageVector by lazy { line("Star", "M12 2l3 7 7 1-5 5 1 7-6-4-6 4 1-7-5-5 7-1Z") }
    val Sun: ImageVector by lazy { line("Sun", "M17 12a5 5 0 1 1-10 0 5 5 0 1 1 10 0M12 1v2M12 21v2M1 12h2M21 12h2M4 4l2 2M18 18l2 2M4 20l2-2M18 6l2-2") }
    val Time: ImageVector by lazy { line("Time", "M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 6v6l4 2") }
    val User: ImageVector by lazy { line("User", "M16 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21a8 7 0 1 1 16 0Z") }
    val Volume: ImageVector by lazy { line("Volume", "M3 9h4l5-5v16l-5-5H3ZM16 8q4 4 0 8M19 5q7 7 0 14") }
    val Warn: ImageVector by lazy { line("Warn", "M12 3 1 21h22ZM12 10v4m0 3v.2") }
    val Watch: ImageVector by lazy { line("Watch", "M5 9q0-4 4-4h6q4 0 4 4v6q0 4-4 4H9q-4 0-4-4ZM8 5l1-4h6l1 4M8 19l1 4h6l1-4M12 9v3l2 1") }
    val Close: ImageVector by lazy { line("Close", "M5 5l14 14M19 5 5 19") }

    val Smartphone: ImageVector by lazy { line("Smartphone", "M8 2h8q2 0 2 2v16q0 2-2 2H8q-2 0-2-2V4q0-2 2-2ZM11 18.5h2") }

    // The measurements, one symbol each
    val Drop: ImageVector by lazy { line("Drop", "M12 2Q5 10 5 15a7 7 0 0 0 14 0Q19 10 12 2Z") }
    val Thermometer: ImageVector by lazy { line("Thermometer", "M10 4a2 2 0 0 1 4 0v10.3a4 4 0 1 1-4 0ZM12 10v7") }
    val Wave: ImageVector by lazy { line("Wave", "M2 12c2-5 3-5 5 0s3 5 5 0 3-5 5 0 3 5 5 0") }
    val Body: ImageVector by lazy { line("Body", "M14 4a2 2 0 1 1-4 0 2 2 0 1 1 4 0M4 9h16M12 9v6M8 22l4-7 4 7") }
    val Ecg: ImageVector by lazy { line("Ecg", "M12 21 3 12C-3 4 8 0 12 7 16 0 27 4 21 12ZM4.5 12H9l1.5-3 2 6 1.5-3h5") }
    val Wind: ImageVector by lazy { line("Wind", "M3 8h10a3 3 0 1 0-3-3M3 12h15a3 3 0 1 1-3 3M3 16h7") }
    val Gauge: ImageVector by lazy { line("Gauge", "M3 18a9 9 0 1 1 18 0M12 18l4-6M6 18h.01M18 18h.01") }

    private fun line(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            PathParser().parsePathString(path).toNodes(),
            stroke = SolidColor(Color.White), strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        ).build()
}
