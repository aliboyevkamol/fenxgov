package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.navigation.PulDaftarApp
import com.example.ui.MainViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PulDaftarApplication).container
        val vm = ViewModelProvider(
            this,
            MainViewModel.Factory(container.repository, container.sessionPreferences)
        )[MainViewModel::class.java]
        setContent {
            PulDaftarApp(vm)
        }
    }
}
