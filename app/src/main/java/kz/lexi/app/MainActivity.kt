package kz.lexi.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import kz.lexi.app.navigation.LexiApp
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @javax.inject.Inject internal lateinit var screens: kz.lexi.app.navigation.ScreenModels

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            kz.lexi.core.designsystem.LexiTheme {
                LexiApp(screens)
            }
        }
    }
}
