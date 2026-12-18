package com.watchbridge.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import com.watchbridge.R
import com.watchbridge.words

/**
 * Elo Health's measurements one swipe from the watch face: a tap opens the one wanted, ready to
 * start, as from Elo's own Health screen.
 */
class MeasureTileService : GlanceTile() {

    override val icons = listOf(R.drawable.ic_m_heart, R.drawable.ic_m_drop, R.drawable.ic_m_ecg, R.drawable.ic_m_body)

    override fun content(device: DeviceParameters, tapped: String): LayoutElement {
        val size = device.screenWidthDp * 0.24f
        fun button(symbol: Int, color: Int, kind: String, label: Int): LayoutElement = column(
            circle(icon(symbol, size * 0.46f, color), size, dark(color), measure(kind), words(label)),
            space(2f), text(words(label), 11f, GRAY)
        )
        return column(
            text(words(R.string.tile_measure), 14f, RED, bold = true), space(4f),
            row(
                button(R.drawable.ic_m_heart, RED, "HEART", R.string.tile_m_heart), space(12f),
                button(R.drawable.ic_m_drop, BLUE, "OXYGEN", R.string.tile_m_oxygen)
            ),
            space(4f),
            row(
                button(R.drawable.ic_m_ecg, RED, "ECG", R.string.tile_m_ecg), space(12f),
                button(R.drawable.ic_m_body, GREEN, "BODY", R.string.tile_m_body)
            )
        )
    }

    private fun measure(kind: String): Clickable = open(
        MeasureLaunchActivity::class.java, "measure_$kind",
        MeasureLaunchActivity.EXTRA_KIND to ActionBuilders.stringExtra(kind)
    )
}
