package com.obdbridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.IBinder
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * Opens the USB serial adapter and forwards raw bytes both ways between it and a TCP server
 * on 127.0.0.1:2000. The car-check app (in Termux, same phone) connects to that port and
 * speaks SLCAN; this service never looks at the bytes, it only shuttles them.
 *
 * Runs as a foreground service so Android keeps it alive while the screen is off.
 */
class BridgeService : Service() {

    private val port = AtomicReference<UsbSerialPort?>()
    private val client = AtomicReference<Socket?>()

    @Volatile private var server: ServerSocket? = null
    @Volatile private var running = false
    private val threads = Executors.newCachedThreadPool()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotice("Starting\u2026")
        if (!running) {
            running = true
            @Suppress("DEPRECATION")
            val device: UsbDevice? = intent?.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            threads.execute { run(device) }
        }
        return START_STICKY
    }

    private fun run(wanted: UsbDevice?) {
        try {
            openUsb(wanted)
            serve()
        } catch (e: Exception) {
            update("Problem: ${e.message}")
        }
    }

    private fun openUsb(wanted: UsbDevice?) {
        val manager = getSystemService(USB_SERVICE) as UsbManager
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(manager)
        val driver = drivers.firstOrNull { wanted != null && it.device.deviceId == wanted.deviceId }
            ?: drivers.firstOrNull()
            ?: throw IllegalStateException("no USB serial adapter found \u2014 is it plugged in?")
        if (!manager.hasPermission(driver.device)) {
            throw IllegalStateException(
                "no USB permission \u2014 unplug and replug, and tick \"use by default for this USB device\""
            )
        }
        val connection = manager.openDevice(driver.device)
            ?: throw IllegalStateException("could not open the USB device")
        val usbPort = driver.ports[0]
        usbPort.open(connection)
        // The adapter is USB CDC; the line rate is nominal (SLCAN sets the CAN bitrate itself).
        usbPort.setParameters(1_000_000, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
        port.set(usbPort)

        // USB -> the connected TCP client.
        val pump = SerialInputOutputManager(usbPort, object : SerialInputOutputManager.Listener {
            override fun onNewData(data: ByteArray) {
                val sock = client.get() ?: return
                try {
                    sock.getOutputStream().apply { write(data); flush() }
                } catch (_: Exception) {
                    sock.closeQuietly()
                }
            }

            override fun onRunError(e: Exception) = update("USB read stopped: ${e.message}")
        })
        threads.execute(pump)
        update("Adapter open. Waiting for the car-check app on port 2000\u2026")
    }

    private fun serve() {
        val srv = ServerSocket(PORT, 1, InetAddress.getByName("127.0.0.1"))
        server = srv
        while (running) {
            val sock = srv.accept()
            client.getAndSet(sock)?.closeQuietly()
            update("Car-check app connected.")
            try {
                val buffer = ByteArray(4096)
                val input = sock.getInputStream()
                while (running) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    port.get()?.write(buffer.copyOf(n), WRITE_TIMEOUT_MS)
                }
            } catch (_: Exception) {
                // client went away or the adapter errored; fall through and wait again
            } finally {
                sock.closeQuietly()
                update("App disconnected. Adapter still open, waiting\u2026")
            }
        }
    }

    private fun Socket.closeQuietly() = try {
        close()
    } catch (_: Exception) {
    }

    private fun startForegroundNotice(text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFY_ID, notification(text), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFY_ID, notification(text))
        }
    }

    private fun notification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "OBD Bridge", NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("OBD Bridge")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()
    }

    private fun update(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFY_ID, notification(text))
    }

    override fun onDestroy() {
        running = false
        try {
            server?.close()
        } catch (_: Exception) {
        }
        client.get()?.closeQuietly()
        try {
            port.get()?.close()
        } catch (_: Exception) {
        }
        threads.shutdownNow()
        super.onDestroy()
    }

    private companion object {
        const val PORT = 2000
        const val WRITE_TIMEOUT_MS = 1000
        const val NOTIFY_ID = 1
        const val CHANNEL = "bridge"
    }
}
