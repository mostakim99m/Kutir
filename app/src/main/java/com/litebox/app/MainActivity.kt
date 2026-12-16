package com.litebox.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.litebox.app.data.AppStore
import com.litebox.app.ui.HomeScreen
import com.litebox.app.ui.LiteBoxTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = AppStore.get(this)
        setContent {
            LiteBoxTheme {
                HomeScreen(store)
            }
        }
    }
}
