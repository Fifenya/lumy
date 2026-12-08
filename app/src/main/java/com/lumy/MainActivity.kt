package com.lumy

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lumy.data.Permissions
import com.lumy.data.Settings
import com.lumy.service.TrainingService
import com.lumy.brain.Brain
import com.lumy.data.ExtraSettings
import com.lumy.server.ApiService
import com.lumy.ui.AppRoot
import com.lumy.ui.InviteInbox
import com.lumy.ui.LumyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Обработка автоматического запуска из Termux/SSH
        handleTrainingIntent(intent)
        handleInvite(intent)

        // автозапуск API-сервера (из переднего плана это разрешено)
        if (ExtraSettings.state.value.serverAutostart) runCatching { ApiService.start(this) }

        setContent {
            val settings by Settings.state.collectAsState()
            LumyTheme(mode = settings.ui.theme) {
                val lifecycleOwner = LocalLifecycleOwner.current
                var hasAccess by remember {
                    mutableStateOf(Permissions.hasFileAccess(this))
                }

                LaunchedEffect(Unit) {
                    if (!hasAccess && !BuildConfig.EDITION_CHAT_ONLY) {
                        Permissions.openAllFilesSettings(this@MainActivity)
                    }
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            hasAccess = Permissions.hasFileAccess(this@MainActivity)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                AppRoot(
                    hasFileAccess = hasAccess,
                    chatOnlyEdition = BuildConfig.EDITION_CHAT_ONLY,
                    onRequestAccess = {
                        Permissions.openAllFilesSettings(this@MainActivity)
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // после выдачи доступа к файлам — перенести старые папки в «Lumy models/Models» и «Corpus»
        Thread { runCatching { com.lumy.data.Checkpoints.migrateLegacy(this) } }.start()
    }

    override fun onStop() {
        super.onStop()
        Brain.flush() // сохранить всё, чему Lumy научилась в диалоге
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleInvite(intent)
        handleTrainingIntent(intent)
    }

    /** Ссылка lumy://join?… от друга: откроем окно подключения на вкладке «Помощь». */
    private fun handleInvite(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "lumy") InviteInbox.link.value = uri.toString()
    }

    private fun handleTrainingIntent(intent: Intent?) {
        if (intent?.action == "com.lumy.app.START_TRAINING") {
            val mode = intent.getStringExtra("MODE") ?: "pretrain"
            val ckpt = intent.getStringExtra("CHECKPOINT")
            
            // Запускаем сервис напрямую, минуя UI
            TrainingService.start(this, mode = mode, ckptPath = ckpt)
            
            // Очищаем action, чтобы при повороте экрана не запустилось заново
            intent.action = null
        }
    }
}