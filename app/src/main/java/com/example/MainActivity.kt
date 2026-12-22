package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.iqoo.banglaime.ui.SetupActivity

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, SetupActivity::class.java))
        finish()
    }
}
