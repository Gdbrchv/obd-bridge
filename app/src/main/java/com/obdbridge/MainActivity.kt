package com.obdbridge

import android.app.Activity
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

/**
 * Shown when the app is opened, and launched automatically when the adapter is plugged in
 * (see the USB_DEVICE_ATTACHED intent-filter). Either way it just starts the bridge service
 * for the attached device, then shows a one-line status.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this).apply {
            text = "OBD Bridge\n\n" +
                "Forwards the USB adapter to 127.0.0.1:2000 for the car-check app.\n\n" +
                "Leave this running while you scan. You can close the screen; the bridge " +
                "keeps running in the background (see the notification)."
            gravity = Gravity.CENTER
            textSize = 16f
            setPadding(48, 96, 48, 48)
        }
        setContentView(text)
        startBridge(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startBridge(intent)
    }

    private fun startBridge(intent: Intent?) {
        val service = Intent(this, BridgeService::class.java)
        @Suppress("DEPRECATION")
        val device: UsbDevice? = intent?.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        if (device != null) {
            service.putExtra(UsbManager.EXTRA_DEVICE, device)
        }
        startForegroundService(service)
    }
}
