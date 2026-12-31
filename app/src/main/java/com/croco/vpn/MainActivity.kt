package com.croco.vpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.croco.vpn.ui.CrocoApp
import com.croco.vpn.ui.CrocoColors
import com.croco.vpn.ui.CrocoTheme
import com.croco.vpn.ui.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CrocoTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = CrocoColors.Background) {
                    val vm: MainViewModel = viewModel()
                    CrocoApp(vm)
                }
            }
        }
    }
}
