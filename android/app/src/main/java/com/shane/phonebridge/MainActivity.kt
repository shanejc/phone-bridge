package com.shane.phonebridge

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private val PERMISSIONS_REQUEST_CODE = 100

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val statusText = findViewById<TextView>(R.id.statusText)
        val startBtn = findViewById<Button>(R.id.startBtn)
        val notifPermBtn = findViewById<Button>(R.id.notifPermBtn)
        val appSettingsBtn = findViewById<Button>(R.id.appSettingsBtn)

        updateStatus(statusText)

        notifPermBtn.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        appSettingsBtn.setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }

        startBtn.setOnClickListener {
            // Only notification access is truly required
            if (!isNotificationServiceEnabled()) {
                Toast.makeText(this, "Grant notification access first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            // Request optional permissions but don't block
            requestOptionalPermissions()
            startBridgeService()
            updateStatus(statusText)
            Toast.makeText(this, "Bridge started", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatus(findViewById(R.id.statusText))
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSIONS_REQUEST_CODE) {
            updateStatus(findViewById(R.id.statusText))
        }
    }

    private fun updateStatus(tv: TextView) {
        val sb = StringBuilder()
        sb.append("Phone Bridge v0.1.0\n\n")
        sb.append("Notification access: ${if (isNotificationServiceEnabled()) "✅" else "❌"}\n")
        sb.append("SMS direct: ${if (hasSmsPermission()) "✅" else "intent fallback"}\n")
        sb.append("Location: ${if (hasLocationPermission()) "✅" else "❌"}\n")
        sb.append("Phone state: ${if (hasPhoneStatePermission()) "✅" else "❌"}\n")
        sb.append("Bridge running: ${if (BridgeService.isRunning) "✅" else "❌"}\n")
        sb.append("\nHTTP: http://${BridgeService.getLocalIp()}:8745")
        tv.text = sb.toString()
    }

    private fun hasSmsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasPhoneStatePermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestOptionalPermissions() {
        val perms = mutableListOf<String>()
        if (!hasSmsPermission()) {
            perms.add(Manifest.permission.SEND_SMS)
            perms.add(Manifest.permission.RECEIVE_SMS)
            perms.add(Manifest.permission.READ_SMS)
        }
        if (!hasLocationPermission()) {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (!hasPhoneStatePermission()) {
            perms.add(Manifest.permission.READ_PHONE_STATE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (perms.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, perms.toTypedArray(), PERMISSIONS_REQUEST_CODE)
        }
    }

    private fun isNotificationServiceEnabled(): Boolean {
        val cn = ComponentName(this, NotificationService::class.java)
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(cn.flattenToString())
    }

    private fun startBridgeService() {
        val intent = Intent(this, BridgeService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }
}
