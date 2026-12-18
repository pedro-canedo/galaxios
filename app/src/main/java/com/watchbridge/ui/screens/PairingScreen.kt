package com.watchbridge.ui.screens

import com.watchbridge.words
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.watchbridge.R
import com.watchbridge.ble.BleAdvertiser
import com.watchbridge.ble.ConnectionStateMachine.State
import com.watchbridge.call.WatchCalls
import com.watchbridge.service.WatchBridgeService
import com.watchbridge.ui.components.CapsuleButton
import com.watchbridge.ui.components.Footnote
import com.watchbridge.ui.components.NavigationRow
import com.watchbridge.ui.components.Platter
import com.watchbridge.ui.components.SectionHeader
import com.watchbridge.ui.components.Spinner
import com.watchbridge.ui.components.WatchList
import com.watchbridge.ui.theme.SystemColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

@SuppressLint("MissingPermission")
@Composable
fun PairingScreen(
    onStartAdvertising: () -> Unit,
    onDeviceSelected: (BluetoothDevice) -> Unit,
    onConnected: () -> Unit
) {
    val context = LocalContext.current
    val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    val notStarted = remember { MutableStateFlow(State.IDLE) }
    val state by (WatchBridgeService.stateMachine?.state ?: notStarted).collectAsState()
    val notAdvertising = remember { MutableStateFlow(BleAdvertiser.State.IDLE) }
    val advertiser by (WatchBridgeService.advertiser?.state ?: notAdvertising).collectAsState()
    val paired = adapter?.bondedDevices?.toList().orEmpty()

    // With "Calls on Watch" on, pairing ends with one more step: making the watch the
    // phone's call audio. Often that link comes up with the pairing; this covers when it doesn't.
    var showCallStep by remember { mutableStateOf(false) }

    LaunchedEffect(state) {
        if (state == State.READY) {
            delay(500)
            if (WatchCalls.isEnabled(context)) showCallStep = true else onConnected()
        }
    }

    if (showCallStep) return WatchList(words(R.string.pair_paired), SystemColors.Green) {
        item {
            Platter {
                Text(words(R.string.pair_calls_title), style = MaterialTheme.typography.title3)
                Text(
                    // The phone lists the watch once, under the name it was paired with
                    // ("Galaxios"); that one entry also carries the call audio
                    words(R.string.pair_calls_detail, adapter?.name ?: words(R.string.pair_this_watch)),
                    style = MaterialTheme.typography.caption1, color = MaterialTheme.colors.onSurfaceVariant
                )
            }
        }
        item { CapsuleButton(words(R.string.ui_done), onClick = onConnected) }
    }

    WatchList(words(R.string.pair_title), SystemColors.Blue) {
        when (state) {
            State.ADVERTISING -> {
                item { Spinner(Modifier.padding(vertical = 6.dp)) }
                item {
                    Platter {
                        Text(words(R.string.pair_on_iphone), style = MaterialTheme.typography.title3)
                        Text(
                            words(R.string.pair_steps),
                            style = MaterialTheme.typography.body2, color = MaterialTheme.colors.onSurfaceVariant
                        )
                    }
                }
                item {
                    CapsuleButton(words(R.string.ui_cancel), null) {
                        val machine = WatchBridgeService.stateMachine
                        WatchBridgeService.advertiser?.let { machine?.stopAdvertising(it) }
                    }
                }
            }
            State.CONNECTING, State.CONNECTED -> {
                item { Spinner(Modifier.padding(vertical = 10.dp)) }
                item { Text(words(R.string.pair_connecting), style = MaterialTheme.typography.title3) }
                item { Footnote(words(R.string.pair_tap_pair)) }
            }
            else -> {
                item { CapsuleButton(words(R.string.pair_start), onClick = onStartAdvertising) }
                item {
                    Footnote(
                        when {
                            state == State.BLUETOOTH_OFF -> words(R.string.pair_bt_off)
                            advertiser == BleAdvertiser.State.FAILED ->
                                words(R.string.pair_not_visible)
                            else -> words(R.string.pair_visible_hint)
                        }
                    )
                }
            }
        }
        if (paired.isNotEmpty()) {
            item { SectionHeader(words(R.string.pair_my_devices)) }
            items(paired) { device ->
                NavigationRow(device.name ?: "iPhone", R.drawable.ic_phone, SystemColors.Gray) {
                    onDeviceSelected(adapter.getRemoteDevice(device.address))
                }
            }
        }
    }
}
