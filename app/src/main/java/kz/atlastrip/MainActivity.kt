package kz.atlastrip

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import kz.atlastrip.ui.*

class MainActivity : ComponentActivity() {
    private val model: TravelViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AtlasTheme { AtlasApp(model) } }
    }
}
