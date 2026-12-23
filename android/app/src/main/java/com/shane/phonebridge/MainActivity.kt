package com.shane.phonebridge

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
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
            if (!hasRequiredPermissions()) {
                requestPermissions()
                return@setOnClickListener
            }
            if (!isNotificationServiceEnabled()) {
                Toast.makeText(this, "Grant notification access first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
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
            val allGranted = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            if (allGranted) {
                Toast.makeText(this, "Permissions granted — tap Start Bridge", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Some permissions denied — use App Settings button", Toast.LENGTH_LONG).show()
            }
            updateStatus(findViewById(R.id.statusText))
        }
    }

    private fun updateStatus(tv: TextView) {
        val sb = StringBuilder()
        sb.append("Phone Bridge v0.1.0\n\n")
        sb.append("Notification access: ${if (isNotificationServiceEnabled()) "✅" else "❌"}\n")
        sb.append("SMS permission: ${if (hasSmsPermission()) "✅" else "❌"}\n")
        sb.append("Phone state: ${if (hasPhoneStatePermission()) "✅" else "❌"}\n")
        sb.append("Bridge running: ${if (BridgeService.isRunning) "✅" else "❌"}\n")
        sb.append("\nHTTP: http://${BridgeService.getLocalIp()}:8745")
        tv.text = sb.toString()
    }

    private fun hasRequiredPermissions(): Boolean {
        return hasSmsPermission() && hasPhoneStatePermission()
    }

    private fun hasSmsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasPhoneStatePermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermissions() {
        val perms = mutableListOf<String>()
        if (!hasSmsPermission()) {
            perms.add(Manifest.permission.SEND_SMS)
            perms.add(Manifest.permission.RECEIVE_SMS)
            perms.add(Manifest.permission.READ_SMS)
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
