package com.jacob.answerassistant.overlay

internal enum class PanelTouchZone { HEADER, BODY, INPUT }

/**
 * Which part of the panel a touch at [y] belongs to. Height and zones are content pixels, the
 * same coordinate space as the panel's touch stream.
 */
internal fun panelTouchZone(
    y: Float,
    heightPx: Int,
    headerPx: Int,
    inputZonePx: Int,
): PanelTouchZone = when {
    y >= heightPx - inputZonePx -> PanelTouchZone.INPUT
    y <= headerPx -> PanelTouchZone.HEADER
    else -> PanelTouchZone.BODY
}
