import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.nazrul.fxjournal.di.initWebKoin
import com.nazrul.fxjournal.ui.App

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    initWebKoin()
    ComposeViewport(content = { App() })
}
