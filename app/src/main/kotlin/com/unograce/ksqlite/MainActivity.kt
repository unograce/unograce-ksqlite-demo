package com.unograce.ksqlite

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.unograce.ksqlite.ui.theme.KsqliteDemoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KsqliteDemoTheme {
                DemoApp(env = AndroidDbEnvironment(applicationContext))
            }
        }
    }
}
