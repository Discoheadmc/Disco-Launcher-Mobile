package com.discocock.launcher

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.discocock.launcher.ui.DiscoLauncherApp
import com.discocock.launcher.ui.theme.DiscoTheme
import com.discocock.launcher.ui.theme.accentColorOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Landscape-first shell (sidebar + top bar), like the desktop-class launchers.
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        enableEdgeToEdge()
        val container = (application as DiscoApplication).container

        // Diagnostic entry point:
        //   adb shell am start -n com.discocock.launcher/.MainActivity --es probe inproc
        //   adb shell am start -n com.discocock.launcher/.MainActivity --es probe exec
        // "inproc" boots the bundled JRE with `java -version` in-process via JLI,
        // "exec" runs the same as a child process. See EngineLauncher.probe*.
        val probeMode = intent?.getStringExtra(EXTRA_PROBE)
        if (probeMode != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching {
                    container.engineAssets.prepare(17)
                    when (probeMode) {
                        "exec" -> container.engine.probeExec { android.util.Log.i("DiscoJVM", it) }
                        "bare" -> container.engine.probeBare()
                        "barelog" -> container.engine.probeBareLog()
                        else -> if (probeMode.startsWith("p")) {
                            val level = probeMode.drop(1).take(1).toIntOrNull() ?: 5
                            val javaVersion = if (probeMode.endsWith("21")) 21 else 17
                            container.engineAssets.prepare(javaVersion)
                            android.util.Log.i("DiscoProbe", "mode=$probeMode level=$level java=$javaVersion")
                            container.engine.probeStep(level, javaVersion)
                        } else {
                            container.engine.probe(17)
                        }
                    }
                }.onFailure {
                    android.util.Log.e("DiscoEngine", "probe failed", it)
                }
            }
        }

        setContent {
            val accent by container.settings.accentColor.collectAsState(initial = "indigo")
            DiscoTheme(accentColor = accentColorOf(accent)) {
                DiscoLauncherApp()
            }
        }
    }

    companion object {
        const val EXTRA_PROBE = "probe"
    }
}
