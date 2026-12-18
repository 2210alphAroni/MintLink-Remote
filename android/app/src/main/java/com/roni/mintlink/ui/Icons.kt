package com.roni.mintlink.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Original line icons drawn for MintLink. No emoji, no stock "AI" symbols.
 * All icons use a 24x24 viewport and a 1.8 stroke so they read as one set.
 */
object MintIcons {

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private fun ImageVector.Builder.line(pathData: String) {
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            pathFillType = PathFillType.NonZero,
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }

    private fun ImageVector.Builder.filled(pathData: String) {
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            pathFillType = PathFillType.NonZero,
            fill = SolidColor(Color.Black),
        )
    }

    val Phone: ImageVector by lazy {
        icon("phone") {
            line("M8 3h8a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 16 21H8a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 8 3Z")
            line("M10.5 18h3")
        }
    }

    val Laptop: ImageVector by lazy {
        icon("laptop") {
            line("M5 5h14a1 1 0 0 1 1 1v9H4V6a1 1 0 0 1 1-1Z")
            line("M2.5 19h19l-1.6-3H4.1L2.5 19Z")
        }
    }

    val Wifi: ImageVector by lazy {
        icon("wifi") {
            line("M3 9.5C8 5 16 5 21 9.5")
            line("M5.8 13c3.6-3.2 8.8-3.2 12.4 0")
            line("M8.6 16.3c2-1.7 4.8-1.7 6.8 0")
            filled("M12 18.2a1.4 1.4 0 1 0 0 2.8 1.4 1.4 0 0 0 0-2.8Z")
        }
    }

    val Keyboard: ImageVector by lazy {
        icon("keyboard") {
            line("M3 6.5h18a1.5 1.5 0 0 1 1.5 1.5v8A1.5 1.5 0 0 1 21 17.5H3A1.5 1.5 0 0 1 1.5 16V8A1.5 1.5 0 0 1 3 6.5Z")
            filled("M5.2 9.6h1.6v1.6H5.2zM9.2 9.6h1.6v1.6H9.2zM13.2 9.6h1.6v1.6h-1.6zM17.2 9.6h1.6v1.6h-1.6zM7 13.8h10v1.7H7z")
        }
    }

    val Mic: ImageVector by lazy {
        icon("mic") {
            line("M12 3a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3Z")
            line("M5.5 11a6.5 6.5 0 0 0 13 0")
            line("M12 17.5V21")
            line("M8.5 21h7")
        }
    }

    val Folder: ImageVector by lazy {
        icon("folder") {
            line("M3 6.5A1.5 1.5 0 0 1 4.5 5h4l2 2.5h9A1.5 1.5 0 0 1 21 9v8.5a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 17.5v-11Z")
        }
    }

    val Terminal: ImageVector by lazy {
        icon("terminal") {
            line("M4 4.5h16a1.5 1.5 0 0 1 1.5 1.5v12A1.5 1.5 0 0 1 20 19.5H4A1.5 1.5 0 0 1 2.5 18V6A1.5 1.5 0 0 1 4 4.5Z")
            line("M6.5 9l3.5 3-3.5 3")
            line("M12.5 15.5h5")
        }
    }

    val Globe: ImageVector by lazy {
        icon("globe") {
            line("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z")
            line("M3 12h18")
            line("M12 3c2.7 2.6 4 5.7 4 9s-1.3 6.4-4 9c-2.7-2.6-4-5.7-4-9s1.3-6.4 4-9Z")
        }
    }

    val Clipboard: ImageVector by lazy {
        icon("clipboard") {
            line("M8 4.5H6.5A1.5 1.5 0 0 0 5 6v13.5A1.5 1.5 0 0 0 6.5 21h11A1.5 1.5 0 0 0 19 19.5V6a1.5 1.5 0 0 0-1.5-1.5H16")
            line("M9 2.8h6A1.2 1.2 0 0 1 16.2 4v1.5a1.2 1.2 0 0 1-1.2 1.2H9A1.2 1.2 0 0 1 7.8 5.5V4A1.2 1.2 0 0 1 9 2.8Z")
            line("M8.5 12h7M8.5 15.5h5")
        }
    }

    val Actions: ImageVector by lazy {
        icon("actions") {
            line("M4 5h16M4 12h16M4 19h16")
            filled("M8 3.6a1.4 1.4 0 1 0 0 2.8 1.4 1.4 0 0 0 0-2.8ZM16 10.6a1.4 1.4 0 1 0 0 2.8 1.4 1.4 0 0 0 0-2.8ZM10 17.6a1.4 1.4 0 1 0 0 2.8 1.4 1.4 0 0 0 0-2.8Z")
        }
    }

    val Settings: ImageVector by lazy {
        icon("settings") {
            line("M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6Z")
            line(
                "M12 2.8l1.1 2.7 2.8-1 1 2.8 2.9.6-.6 2.9 2.2 1.9-2.2 1.9.6 2.9-2.9.6-1 2.8-2.8-1L12 21.2l-1.1-2.7-2.8 1-1-2.8-2.9-.6.6-2.9L2.6 12l2.2-1.9-.6-2.9 2.9-.6 1-2.8 2.8 1L12 2.8Z",
            )
        }
    }

    val Guide: ImageVector by lazy {
        icon("guide") {
            line("M5 3.5h13.5A1.5 1.5 0 0 1 20 5v15.5H6.5A1.5 1.5 0 0 1 5 19V3.5Z")
            line("M5 17.5A1.5 1.5 0 0 1 6.5 16H20")
            line("M9 8h7M9 11.5h5")
        }
    }

    val Mouse: ImageVector by lazy {
        icon("mouse") {
            line("M12 3a6 6 0 0 1 6 6v6a6 6 0 0 1-12 0V9a6 6 0 0 1 6-6Z")
            line("M12 6.5V10")
        }
    }

    val Cursor: ImageVector by lazy {
        icon("cursor") {
            line("M6 3.5 19 12l-6.2 1.4L15.5 20l-3 1.4-2.6-6.6L6 18.5v-15Z")
        }
    }

    val Search: ImageVector by lazy {
        icon("search") {
            line("M11 4.5a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13Z")
            line("M16 16l5 5")
        }
    }

    val Check: ImageVector by lazy {
        icon("check") { line("M4.5 12.5 9.5 17.5 19.5 6.5") }
    }

    val Close: ImageVector by lazy {
        icon("close") { line("M6 6l12 12M18 6L6 18") }
    }

    val Camera: ImageVector by lazy {
        icon("camera") {
            line("M4 7.5h3l2-2.5h6l2 2.5h3A1.5 1.5 0 0 1 21.5 9v9A1.5 1.5 0 0 1 20 19.5H4A1.5 1.5 0 0 1 2.5 18V9A1.5 1.5 0 0 1 4 7.5Z")
            line("M12 16a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7Z")
        }
    }

    val Volume: ImageVector by lazy {
        icon("volume") {
            line("M4 9.5v5h3.5L12 19V5L7.5 9.5H4Z")
            line("M15.5 9.5a4 4 0 0 1 0 5")
            line("M18 7a7.5 7.5 0 0 1 0 10")
        }
    }

    val Brightness: ImageVector by lazy {
        icon("brightness") {
            line("M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8Z")
            line("M12 2.5v2.5M12 19v2.5M2.5 12H5M19 12h2.5M5 5l1.8 1.8M17.2 17.2 19 19M19 5l-1.8 1.8M6.8 17.2 5 19")
        }
    }

    val Play: ImageVector by lazy {
        icon("play") { line("M8 5.5v13l11-6.5-11-6.5Z") }
    }

    val Next: ImageVector by lazy {
        icon("next") {
            line("M6 6v12l8-6-8-6Z")
            line("M17 6v12")
        }
    }

    val Previous: ImageVector by lazy {
        icon("previous") {
            line("M18 6v12l-8-6 8-6Z")
            line("M7 6v12")
        }
    }

    val Lock: ImageVector by lazy {
        icon("lock") {
            line("M6 11h12a1.5 1.5 0 0 1 1.5 1.5V19A1.5 1.5 0 0 1 18 20.5H6A1.5 1.5 0 0 1 4.5 19v-6.5A1.5 1.5 0 0 1 6 11Z")
            line("M8.5 11V8a3.5 3.5 0 0 1 7 0v3")
            filled("M12 14.2a1.3 1.3 0 1 0 0 2.6 1.3 1.3 0 0 0 0-2.6Z")
        }
    }

    val Power: ImageVector by lazy {
        icon("power") {
            line("M12 3v8")
            line("M6.3 6.5a8 8 0 1 0 11.4 0")
        }
    }

    val Moon: ImageVector by lazy {
        icon("moon") {
            line("M20 14.5A8.5 8.5 0 1 1 9.5 4a7 7 0 0 0 10.5 10.5Z")
        }
    }

    val Restart: ImageVector by lazy {
        icon("restart") {
            line("M20 12a8 8 0 1 1-2.3-5.6")
            line("M20.5 3.5v4h-4")
        }
    }

    val Upload: ImageVector by lazy {
        icon("upload") {
            line("M12 16V4.5M7 9l5-4.5L17 9")
            line("M4 17v2.5A1.5 1.5 0 0 0 5.5 21h13A1.5 1.5 0 0 0 20 19.5V17")
        }
    }

    val Download: ImageVector by lazy {
        icon("download") {
            line("M12 4v11.5M7 11l5 4.5 5-4.5")
            line("M4 17v2.5A1.5 1.5 0 0 0 5.5 21h13A1.5 1.5 0 0 0 20 19.5V17")
        }
    }

    val Shield: ImageVector by lazy {
        icon("shield") {
            line("M12 3l7 2.5v5.5c0 4.8-3 8.2-7 10-4-1.8-7-5.2-7-10V5.5L12 3Z")
            line("M9 12l2.2 2.2L15.5 10")
        }
    }

    val Leaf: ImageVector by lazy {
        icon("leaf") {
            line("M5 19C5 10 11 4.5 20 4c.5 9-4.5 15-13.5 15")
            line("M5 19c2-6 6-10 11-12.5")
        }
    }

    val Disconnect: ImageVector by lazy {
        icon("disconnect") {
            line("M9 15 4.5 10.5a3.5 3.5 0 0 1 5-5L12 8")
            line("M15 9l4.5 4.5a3.5 3.5 0 0 1-5 5L12 16")
            line("M4 20l3-3M20 4l-3 3")
        }
    }
}
