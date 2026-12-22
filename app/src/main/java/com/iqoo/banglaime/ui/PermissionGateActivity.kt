package com.iqoo.banglaime.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class PermissionGateActivity : ComponentActivity() {

    private val requestMicPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        deliverResultAndFinish(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val alreadyGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        if (alreadyGranted) {
            deliverResultAndFinish(true)
        } else {
            requestMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun deliverResultAndFinish(granted: Boolean) {
        val resultIntent = Intent(ACTION_MIC_PERMISSION_RESULT).apply {
            setPackage(packageName)
            putExtra(EXTRA_GRANTED, granted)
        }
        sendBroadcast(resultIntent)
        finish()
    }

    companion object {
        const val ACTION_MIC_PERMISSION_RESULT = "com.iqoo.banglaime.ACTION_MIC_PERMISSION_RESULT"
        const val EXTRA_GRANTED = "extra_granted"
    }
}
