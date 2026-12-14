package com.example.data.sync

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.StatFs
import androidx.core.content.ContextCompat
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object NearbyPermissionUtils {

    const val PERMISSION_DENIED_MESSAGE =
        "Activa Bluetooth y WiFi y da el permiso de dispositivos cercanos para enviar el respaldo"

    const val PERMISSION_RATIONALE_MESSAGE =
        "PanelFlow necesita acceso a dispositivos cercanos, Bluetooth y WiFi para encontrar el otro teléfono y transferir tu respaldo o cómic sin internet ni cuenta de Google."

    private const val STORAGE_SAFETY_MARGIN_BYTES = 50L * 1024L * 1024L

    fun requiredPermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> {
        return when {
            sdkInt >= Build.VERSION_CODES.TIRAMISU -> listOf(
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.NEARBY_WIFI_DEVICES
            )
            sdkInt >= Build.VERSION_CODES.S -> listOf(
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
            sdkInt >= Build.VERSION_CODES.Q -> listOf(
                Manifest.permission.ACCESS_FINE_LOCATION
            )
            else -> listOf(
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
    }

    fun hasAllPermissions(context: Context): Boolean {
        return requiredPermissions().all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothEnabled(context: Context): Boolean {
        return runCatching {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            manager?.adapter?.isEnabled ?: true
        }.getOrDefault(true)
    }

    fun isWifiEnabled(context: Context): Boolean {
        return runCatching {
            val manager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            manager?.isWifiEnabled ?: true
        }.getOrDefault(true)
    }

    fun buildAdvertisingDeviceName(): String {
        val model = Build.MODEL?.trim().orEmpty()
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val cleanName = when {
            model.isBlank() -> "Dispositivo Android"
            manufacturer.isNotBlank() && !model.startsWith(manufacturer, ignoreCase = true) ->
                "${manufacturer.replaceFirstChar { it.uppercase() }} $model"
            else -> model
        }
        return "$cleanName · PanelFlow"
    }

    fun availableInternalStorageBytes(context: Context): Long {
        return runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(Long.MAX_VALUE)
    }

    fun hasEnoughStorageSpace(context: Context, requiredFileBytes: Long): Boolean {
        if (requiredFileBytes <= 0L) return true
        val available = availableInternalStorageBytes(context)
        return available >= requiredFileBytes + STORAGE_SAFETY_MARGIN_BYTES
    }

    fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(65_536).use { input ->
            val buf = ByteArray(65_536)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256OfStream(input: InputStream): Pair<String, Long> {
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        val buf = ByteArray(65_536)
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            digest.update(buf, 0, read)
            totalBytes += read
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        return hash to totalBytes
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }
}
