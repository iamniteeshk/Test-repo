package app.luckykerala.block

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private lateinit var enable: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        detail = findViewById(R.id.detail)
        enable = findViewById(R.id.enable)
        enable.setOnClickListener { requestVpnAndStart() }
        requestNotificationPermission()
        requestVpnAndStart()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
        if (VpnService.prepare(this) == null) {
            startBlocker()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) {
                startBlocker()
            }
            refreshUi()
        }
    }

    private fun requestVpnAndStart() {
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            refreshUi()
            startActivityForResult(prepare, REQ_VPN)
        } else {
            startBlocker()
            refreshUi()
        }
    }

    private fun startBlocker() {
        val service = Intent(this, BlockVpnService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(service)
        } else {
            startService(service)
        }
    }

    private fun refreshUi() {
        val prepared = VpnService.prepare(this) == null
        if (prepared) {
            status.setText(R.string.status_active)
            status.setTextColor(getColor(R.color.accent))
            detail.setText(R.string.detail_active)
            enable.visibility = View.GONE
        } else {
            status.setText(R.string.status_waiting)
            status.setTextColor(getColor(R.color.warn))
            detail.setText(R.string.detail_waiting)
            enable.visibility = View.VISIBLE
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
        }
    }

    companion object {
        private const val REQ_VPN = 1001
        private const val REQ_NOTIFY = 1002
    }
}
