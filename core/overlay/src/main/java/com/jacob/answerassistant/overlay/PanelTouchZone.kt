package com.jacob.answerassistant.overlay

internal enum class PanelTouchZone { HEADER, BODY, INPUT }

/**
 * Which part of the panel a touch at [y] belongs to. Height and zones are content pixels, the
 * same coordinate space as the panel's touch stream.
 *
 * [inputTopPx] is the composer's measured top edge and [errorActionsTopPx] the top of the error
 * action row (retry / switch model), both reported by the composition. A value outside the panel
 * is treated as unmeasured: the composer then falls back to the fixed [inputZonePx] band, which is
 * taller than the composer, so an unmeasured first frame still routes a bottom-edge touch to the
 * input row.
 *
 * The error action row reports [PanelTouchZone.HEADER]: its buttons must work without the panel
 * taking window focus (Spec §2), and HEADER means "release focus, take none".
 */
internal fun panelTouchZone(
    y: Float,
    heightPx: Int,
    headerPx: Int,
    inputZonePx: Int,
    inputTopPx: Float = 0f,
    errorActionsTopPx: Float = 0f,
): PanelTouchZone {
    val measuredInputTop = inputTopPx.takeIf { it > headerPx && it < heightPx }
    val inputTop = measuredInputTop ?: (heightPx - inputZonePx).toFloat()
    val errorTop = errorActionsTopPx
        .takeIf { measuredInputTop != null && it > headerPx && it < inputTop }
    return when {
        y >= inputTop -> PanelTouchZone.INPUT
        errorTop != null && y >= errorTop -> PanelTouchZone.HEADER
        y <= headerPx -> PanelTouchZone.HEADER
        else -> PanelTouchZone.BODY
    }
}
