package app.biocodex.android

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.biocodex.android.ui.BioCodexApp
import app.biocodex.android.ui.BioCodexViewModel

/**
 * MainActivity extends FragmentActivity to support Class 3 Strong BiometricPrompt
 * while enforcing FLAG_SECURE screenshot/Recents hygiene and auto-lock lifecycle callbacks.
 */
class MainActivity : FragmentActivity() {

    private val viewModel: BioCodexViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Default to FLAG_SECURE immediately on launch before any PHI renders
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        setContent {
            val meta = viewModel.vaultMeta.collectAsStateWithLifecycle().value
            LaunchedEffect(meta?.flagSecureEnabled) {
                if (meta?.flagSecureEnabled == false) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            BioCodexApp(viewModel = viewModel)
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
    }
}
