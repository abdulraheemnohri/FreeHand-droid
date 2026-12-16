package com.nexora.freehand

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.nexora.freehand.ui.FreeHandDroidApp
import com.nexora.freehand.ui.theme.FreeHandDroidTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FreeHandDroidTheme {
                FreeHandDroidApp()
            }
        }
    }
}
