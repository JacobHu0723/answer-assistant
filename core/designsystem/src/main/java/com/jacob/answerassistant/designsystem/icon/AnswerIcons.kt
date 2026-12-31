package com.jacob.answerassistant.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Line icons transcribed verbatim from the confirmed prototype's inline SVG symbols
 * (`design/ui-prototype.html`, `<symbol id="i-*">`). Every icon is a 24x24 stroked glyph with
 * round caps and joins, so they stay visually identical to the web prototype instead of using
 * Material's filled icon set.
 */
object AnswerIcons {
    val Feedback: ImageVector = strokeIcon(
        "Feedback",
        "M7 4h10a4 4 0 0 1 4 4v6a4 4 0 0 1-4 4h-6l-5 3v-3.2A4 4 0 0 1 3 14V8a4 4 0 0 1 4-4Z",
        "M8 9h8M8 13h5",
    )

    /** Rounded camera body and a clear lens at the same stroke weight as Scan and Image. */
    val Camera: ImageVector = strokeIcon(
        "Camera",
        "M6.5 6.5 8.2 4h7.6l1.7 2.5H19a3 3 0 0 1 3 3V17a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3V9.5a3 3 0 0 1 3-3Z",
        "M8 13a4 4 0 1 0 8 0a4 4 0 1 0-8 0",
    )

    /** Scan frame with a centre line (`#i-scan`). */
    val Scan: ImageVector = strokeIcon(
        "Scan",
        "M4 8V6a2 2 0 0 1 2-2h2",
        "M16 4h2a2 2 0 0 1 2 2v2",
        "M20 16v2a2 2 0 0 1-2 2h-2",
        "M8 20H6a2 2 0 0 1-2-2v-2",
        "M4 12h16",
    )

    /**
     * Outline twin of [ScanFilled]: the same closed frame and centre bar at a 1.9 stroke, so the
     * inactive tab glyph lines up with the solid one instead of switching to the corner-bracket
     * frame the rest of the app uses.
     */
    val ScanFrame: ImageVector = strokeIcon(
        "ScanFrame",
        "M7 3h10a4 4 0 0 1 4 4v10a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V7a4 4 0 0 1 4-4Z",
        "M4 12h16",
    )

    /** Viewfinder with a centre shutter dot (`#i-capture`). */
    val Capture: ImageVector = strokeIcon(
        "Capture",
        "M4 8.5V6a2 2 0 0 1 2-2h2.5",
        "M15.5 4H18a2 2 0 0 1 2 2v2.5",
        "M20 15.5V18a2 2 0 0 1-2 2h-2.5",
        "M8.5 20H6a2 2 0 0 1-2-2v-2.5",
        "M8.6 12a3.4 3.4 0 1 0 6.8 0a3.4 3.4 0 1 0-6.8 0",
    )

    /** Door with an outbound arrow (`#i-exit`). */
    val Exit: ImageVector = strokeIcon(
        "Exit",
        "M14 4h4a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-4",
        "M10 8l-4 4 4 4",
        "M6 12h10",
    )

    /** Ring clock at 3 o'clock: the inactive tab glyph that pairs with [ClockFilled]. */
    val Clock: ImageVector = strokeIcon(
        "Clock",
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0",
        "M12 7.5V12h3.6",
    )

    /** Solid scan frame with a centre bar, for the filled tab bar (`i-scan-fill`). */
    val ScanFilled: ImageVector = filledIcon(
        "ScanFilled",
        // Thick rounded ring: outer and inner rounded rect, even-odd leaves the frame only.
        "M7 3h10a4 4 0 0 1 4 4v10a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4V7a4 4 0 0 1 4-4Z" +
            "M9 7h6a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2Z",
        // Centre bar crossing the ring's opening.
        "M4 11h16v2H4Z",
    )

    /** Solid clock face with the hands punched out (`i-clock-fill`), showing 3 o'clock. */
    val ClockFilled: ImageVector = filledIcon(
        "ClockFilled",
        // Even-odd subtracts the hand shape from the disc. Long minute hand points up, short
        // hour hand points at 3, so the glyph reads as 3 o'clock.
        "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18Z" +
            "M10.9 8a1.1 1.1 0 0 1 2.2 0V10.9H15.4a1.1 1.1 0 0 1 0 2.2H10.9Z",
    )

    /** Solid gear with a punched centre (`i-gear-fill`). */
    val GearFilled: ImageVector = filledIcon(
        "GearFilled",
        // The hole must live in the same path as the outline for even-odd to cut it out.
        GEAR_OUTLINE + "M8.8 12a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0-6.4 0",
    )

    /**
     * Lighter scan mark for the brand chip: the same silhouette as [ScanFilled] with a thinner
     * frame and bar, so the 24dp logo does not read as heavily as the tab bar glyph.
     */
    val ScanMark: ImageVector = filledIcon(
        "ScanMark",
        "M8.5 4h7a4.5 4.5 0 0 1 4.5 4.5v7a4.5 4.5 0 0 1-4.5 4.5h-7A4.5 4.5 0 0 1 4 15.5v-7A4.5 4.5 0 0 1 8.5 4Z" +
            "M9 6.6h6a2.4 2.4 0 0 1 2.4 2.4v6a2.4 2.4 0 0 1-2.4 2.4H9a2.4 2.4 0 0 1-2.4-2.4V9A2.4 2.4 0 0 1 9 6.6Z",
        "M4 11.1h16v1.8H4Z",
    )

    val Gear: ImageVector = strokeIcon(
        "Gear",
        "M8.8 12a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0-6.4 0",
        GEAR_OUTLINE,
    )

    val Search: ImageVector = strokeIcon(
        "Search",
        "M4 11a7 7 0 1 0 14 0a7 7 0 1 0-14 0",
        "m16.5 16.5 4 4",
    )

    val ChevronRight: ImageVector = strokeIcon("ChevronRight", "m9 5 7 7-7 7", strokeWidth = 2f)

    val ChevronLeft: ImageVector = strokeIcon("ChevronLeft", "m15 5-7 7 7 7", strokeWidth = 2f)

    val ChevronDown: ImageVector = strokeIcon("ChevronDown", "m5 9 7 7 7-7", strokeWidth = 2f)

    val Image: ImageVector = strokeIcon(
        "Image",
        "M3.5 7.5a3 3 0 0 1 3-3h11a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3h-11a3 3 0 0 1-3-3Z",
        "M7.4 10a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0-3.2 0",
        "m4.5 17 5-4.5 4 3.5 3-2.5 3 3",
    )

    val Copy: ImageVector = strokeIcon(
        "Copy",
        "M9 11.5A2.5 2.5 0 0 1 11.5 9h6A2.5 2.5 0 0 1 20 11.5v6A2.5 2.5 0 0 1 17.5 20h-6A2.5 2.5 0 0 1 9 17.5Z",
        "M15 9V6.5A2.5 2.5 0 0 0 12.5 4h-7A2.5 2.5 0 0 0 3 6.5v7A2.5 2.5 0 0 0 5.5 16H9",
    )

    val Close: ImageVector = strokeIcon("Close", "M6 6l12 12M18 6 6 18", strokeWidth = 2f)

    val Send: ImageVector = strokeIcon(
        "Send",
        "M21 3 10.5 13.5M21 3l-6.8 18-3.7-7.5L3 9.8 21 3Z",
    )

    val Stop: ImageVector = strokeIcon(
        "Stop",
        "M9 6.5h6A2.5 2.5 0 0 1 17.5 9v6a2.5 2.5 0 0 1-2.5 2.5H9A2.5 2.5 0 0 1 6.5 15V9A2.5 2.5 0 0 1 9 6.5Z",
        strokeWidth = 2f,
    )

    val Refresh: ImageVector = strokeIcon(
        "Refresh",
        "M20 12a8 8 0 1 1-2.3-5.6",
        "M20 4v5h-5",
    )

    val Trash: ImageVector = strokeIcon(
        "Trash",
        "M4 7h16M9 7V5h6v2M6 7l1 13h10l1-13M10 11v5M14 11v5",
    )

    val Lock: ImageVector = strokeIcon(
        "Lock",
        "M5 13a3 3 0 0 1 3-3h8a3 3 0 0 1 3 3v4a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3Z",
        "M8 10V7a4 4 0 0 1 8 0v3",
    )

    val Bell: ImageVector = strokeIcon(
        "Bell",
        "M6 9a6 6 0 1 1 12 0c0 5 2 6 2 6H4s2-1 2-6",
        "M10 20h4",
    )

    val Battery: ImageVector = strokeIcon(
        "Battery",
        "M5.5 8h11A2.5 2.5 0 0 1 19 10.5v3A2.5 2.5 0 0 1 16.5 16h-11A2.5 2.5 0 0 1 3 13.5v-3A2.5 2.5 0 0 1 5.5 8Z",
        "M21 11v2",
        "M6 11v2M9 11v2",
    )

    val Spark: ImageVector = strokeIcon(
        "Spark",
        "m12 3 1.8 4.7L18.5 9.5l-4.7 1.8L12 16l-1.8-4.7L5.5 9.5l4.7-1.8L12 3Z",
        "M18.5 15.5l.8 2.2 2.2.8-2.2.8-.8 2.2-.8-2.2-2.2-.8 2.2-.8.8-2.2Z",
    )

    val Check: ImageVector = strokeIcon("Check", "m5 12.5 4.5 4.5L19 7.5", strokeWidth = 2.2f)

    val Warn: ImageVector = strokeIcon(
        "Warn",
        "M12 4 3.5 20h17L12 4Z",
        "M12 10v4M12 17.2v.2",
        strokeWidth = 2f,
    )

    val Download: ImageVector = strokeIcon(
        "Download",
        "M12 4v11M7.5 10.5 12 15l4.5-4.5M5 20h14",
    )

    val Info: ImageVector = strokeIcon(
        "Info",
        "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0",
        "M12 11v5M12 8v.2",
    )

    val Key: ImageVector = strokeIcon(
        "Key",
        "M4 14a4 4 0 1 0 8 0a4 4 0 1 0-8 0",
        "m11 11 8-8 2 2-2 2 2 2-2.5 2.5-2-2L14 12",
    )

    val Moon: ImageVector = strokeIcon(
        "Moon",
        "M20 14.5A8.5 8.5 0 1 1 9.5 4a7 7 0 0 0 10.5 10.5Z",
    )

    val Sun: ImageVector = strokeIcon(
        "Sun",
        "M8 12a4 4 0 1 0 8 0a4 4 0 1 0-8 0",
        "M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5 5l1.5 1.5M17.5 17.5 19 19M19 5l-1.5 1.5M6.5 17.5 5 19",
    )
}

/** Shared outer contour of the gear, used by both the stroked and the filled glyph. */
private const val GEAR_OUTLINE =
    "M19 12a7 7 0 0 0-.1-1.2l2-1.6-2-3.4-2.4 1a7 7 0 0 0-2-1.2L14.2 3h-4.4" +
        "l-.3 2.6a7 7 0 0 0-2 1.2l-2.4-1-2 3.4 2 1.6a7 7 0 0 0 0 2.4l-2 1.6 2 3.4" +
        " 2.4-1a7 7 0 0 0 2 1.2l.3 2.6h4.4l.3-2.6a7 7 0 0 0 2-1.2l2.4 1 2-3.4" +
        "-2-1.6c.1-.4.1-.8.1-1.2Z"

private fun strokeIcon(
    name: String,
    vararg paths: String,
    strokeWidth: Float = 1.9f,
): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    paths.forEach { path ->
        builder.addPath(
            pathData = PathParser().parsePathString(path).toNodes(),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

private const val TAB_GLYPH_SCALE = 1.22f

/**
 * Solid glyph for the tab bar: each path is filled, and even-odd turns an inner subpath into a
 * cut-out (the clock face's dial, the gear's axle) instead of drawing it on top.
 */
private fun filledIcon(
    name: String,
    vararg paths: String,
    scale: Float = TAB_GLYPH_SCALE,
): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    // The glyphs keep a 3-unit optical margin on the 24-unit grid. Scaling them up about the
    // centre lets a 24dp box show ~22dp of ink, close to the reference image's icon-to-bar
    // ratio, instead of the 16.5dp the unscaled glyphs showed.
    builder.addGroup(
        name = "tabGlyphScale",
        scaleX = scale,
        scaleY = scale,
        pivotX = 12f,
        pivotY = 12f,
    )
    paths.forEach { path ->
        builder.addPath(
            pathData = PathParser().parsePathString(path).toNodes(),
            pathFillType = PathFillType.EvenOdd,
            fill = SolidColor(Color.Black),
        )
    }
    return builder.build()
}
