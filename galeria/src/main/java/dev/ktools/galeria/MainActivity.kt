package dev.ktools.galeria

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.ktools.core.KtoolsTema

class MainActivity : ComponentActivity() {
    private val vm: GaleriaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { KtoolsTema { App(vm) } }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.bloquear()
    }
}
