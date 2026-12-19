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
import android.widget.CheckBox
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var termsPanel: View
    private lateinit var statusPanel: View
    private lateinit var agreeCheck: CheckBox
    private lateinit var agreeButton: Button
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private lateinit var continueSetup: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        termsPanel = findViewById(R.id.terms_panel)
        statusPanel = findViewById(R.id.status_panel)
        agreeCheck = findViewById(R.id.agree_check)
        agreeButton = findViewById(R.id.agree_button)
        status = findViewById(R.id.status)
        detail = findViewById(R.id.detail)
        continueSetup = findViewById(R.id.continue_setup)

        agreeCheck.setOnCheckedChangeListener { _, checked ->
            agreeButton.isEnabled = checked
        }
        agreeButton.setOnClickListener { acceptTermsAndContinue() }
        continueSetup.setOnClickListener { requestRequiredPermissions() }

        if (hasAcceptedTerms()) {
            showStatusAndStart(requestIfNeeded = true)
        } else {
            termsPanel.visibility = View.VISIBLE
            statusPanel.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasAcceptedTerms()) {
            showStatusAndStart(requestIfNeeded = false)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN) {
            if (resultCode == RESULT_OK) {
                startBlocker()
            }
            refreshStatus()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFY) {
            requestVpnAndStart()
        }
    }

    private fun acceptTermsAndContinue() {
        if (!agreeCheck.isChecked) return
        getSharedPreferences(PREFS, MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TERMS, true)
            .apply()
        showStatusAndStart(requestIfNeeded = true)
    }

    private fun showStatusAndStart(requestIfNeeded: Boolean) {
        termsPanel.visibility = View.GONE
        statusPanel.visibility = View.VISIBLE
        refreshStatus()
        if (VpnService.prepare(this) == null) {
            startBlocker()
        } else if (requestIfNeeded) {
            requestRequiredPermissions()
        }
    }

    private fun requestRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
        } else {
            requestVpnAndStart()
        }
    }

    private fun requestVpnAndStart() {
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            refreshStatus()
            startActivityForResult(prepare, REQ_VPN)
        } else {
            startBlocker()
            refreshStatus()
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

    private fun refreshStatus() {
        val prepared = VpnService.prepare(this) == null
        if (prepared) {
            status.setText(R.string.status_active)
            status.setTextColor(getColor(R.color.accent))
            detail.setText(R.string.detail_active)
            continueSetup.visibility = View.GONE
        } else {
            status.setText(R.string.status_waiting)
            status.setTextColor(getColor(R.color.warn))
            detail.setText(R.string.detail_waiting)
            continueSetup.visibility = View.VISIBLE
        }
    }

    private fun hasAcceptedTerms(): Boolean {
        return getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_TERMS, false)
    }

    companion object {
        private const val PREFS = "setup"
        private const val KEY_TERMS = "terms_accepted"
        private const val REQ_VPN = 1001
        private const val REQ_NOTIFY = 1002
    }
}
