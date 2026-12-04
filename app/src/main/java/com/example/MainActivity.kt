package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.WilcomStudioScreen
import com.example.ui.WilcomViewModel
import com.example.ui.theme.WilcomStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var darkTheme by remember { mutableStateOf(true) }
            WilcomStudioTheme(darkTheme = darkTheme) {
                val vm: WilcomViewModel = viewModel()
                WilcomStudioScreen(
                    viewModel = vm,
                    onDarkChromeChanged = { darkTheme = it }
                )
            }
        }
    }
}
