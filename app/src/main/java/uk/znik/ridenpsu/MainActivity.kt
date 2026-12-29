package uk.znik.ridenpsu

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import uk.znik.ridenpsu.ui.DevicesScreen
import uk.znik.ridenpsu.ui.PsuScreen
import uk.znik.ridenpsu.ui.RidenTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RidenTheme {
                var open by rememberSaveable { mutableStateOf<String?>(null) }
                val name = open
                if (name == null) {
                    DevicesScreen(onOpen = { open = it })
                } else {
                    BackHandler { open = null }
                    PsuScreen(name, onClose = { open = null })
                }
            }
        }
    }
}
