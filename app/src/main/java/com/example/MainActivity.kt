package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import com.example.navigation.PulDaftarApp
import com.example.ui.MainViewModel

class MainActivity : FragmentActivity() {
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
