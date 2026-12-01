package com.jacob.answerassistant.render

/** Hard cap for a renderer-reported content height, guarding the detail layout. */
internal const val MAX_CONTENT_HEIGHT_PX = 30_000

/** Clamps a renderer-reported content height to a sane, non-negative range. */
internal fun clampContentHeight(px: Int): Int = px.coerceIn(0, MAX_CONTENT_HEIGHT_PX)
