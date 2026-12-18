package com.watchbridge.tile

import android.app.Activity
import android.os.Bundle
import com.watchbridge.phone.HealthSensors

/**
 * Invisible activity behind the Measure tile's buttons. Elo Health opens only for apps holding
 * its permission, which the system's tile host doesn't: Elo opens it in its place.
 */
class MeasureLaunchActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HealthSensors.open(this, intent.getStringExtra(EXTRA_KIND))
        finish()
    }

    companion object {
        const val EXTRA_KIND = "kind"
    }
}
