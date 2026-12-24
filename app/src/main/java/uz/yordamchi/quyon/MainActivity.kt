package uz.yordamchi.quyon

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import uz.yordamchi.quyon.ui.HomeScreen
import uz.yordamchi.quyon.ui.QuyonTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            QuyonTheme {
                HomeScreen()
            }
        }
    }
}
