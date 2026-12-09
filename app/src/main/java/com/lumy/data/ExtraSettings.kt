package com.lumy.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Настройки v0.3: обучение в диалоге, память, агент, API-сервер, внешний вид.
 * Хранятся отдельно от Settings, чтобы не ломать старые ключи.
 */
data class ExtraState(
    val modelName: String = "Lumy",

    // обучение в диалоге
    // ВАЖНО: по умолчанию false. Онлайн-обучение на собственных ответах модели
    // ведёт к model collapse: модель закрепляет свою же глупость. Основное
    // обучение диалогу идёт через "Научить" и batch SFT по dialogs_sft/.
    val learnOnline: Boolean = false,
    val learnSteps: Int = 2,
    val learnLr: Float = 5e-5f,
    val teachSteps: Int = 12,
    val recallThreshold: Float = 0.6f,

    // память
    val hotLimit: Int = 150,

    // агент
    val agentEnabled: Boolean = true,

    // API-сервер
    val serverPort: Int = 8080,
    val serverLan: Boolean = false,
    val serverAutostart: Boolean = false,
    /** Публичный адрес (trycloudflare / tailscale) — подставляется в приглашения. */
    val publicUrl: String = "",

    // оформление (0 = брать цвет из темы)
    val accentStart: Long = 0L,
    val accentEnd: Long = 0L,
    val fontScale: Float = 1f,
    val bubbleRadius: Int = 18
)

object ExtraSettings {
    private const val PREF = "lumy_extra"
    private lateinit var sp: SharedPreferences

    private val _state = MutableStateFlow(ExtraState())
    val state: StateFlow<ExtraState> = _state.asStateFlow()

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val d = ExtraState()
        _state.value = ExtraState(
            modelName = sp.getString("name", d.modelName) ?: d.modelName,
            learnOnline = sp.getBoolean("learnOnline", d.learnOnline),
            learnSteps = sp.getInt("learnSteps", d.learnSteps),
            learnLr = sp.getFloat("learnLr", d.learnLr),
            teachSteps = sp.getInt("teachSteps", d.teachSteps),
            recallThreshold = sp.getFloat("recall", d.recallThreshold),
            hotLimit = sp.getInt("hotLimit", d.hotLimit),
            agentEnabled = sp.getBoolean("agent", d.agentEnabled),
            serverPort = sp.getInt("port", d.serverPort),
            serverLan = sp.getBoolean("lan", d.serverLan),
            serverAutostart = sp.getBoolean("autostart", d.serverAutostart),
            publicUrl = sp.getString("publicUrl", "") ?: "",
            accentStart = sp.getLong("accA", 0L),
            accentEnd = sp.getLong("accB", 0L),
            fontScale = sp.getFloat("font", d.fontScale),
            bubbleRadius = sp.getInt("radius", d.bubbleRadius)
        )
    }

    fun update(block: (ExtraState) -> ExtraState) {
        _state.value = block(_state.value)
        val s = _state.value
        sp.edit()
            .putString("name", s.modelName)
            .putBoolean("learnOnline", s.learnOnline)
            .putInt("learnSteps", s.learnSteps)
            .putFloat("learnLr", s.learnLr)
            .putInt("teachSteps", s.teachSteps)
            .putFloat("recall", s.recallThreshold)
            .putInt("hotLimit", s.hotLimit)
            .putBoolean("agent", s.agentEnabled)
            .putInt("port", s.serverPort)
            .putBoolean("lan", s.serverLan)
            .putBoolean("autostart", s.serverAutostart)
            .putString("publicUrl", s.publicUrl)
            .putLong("accA", s.accentStart)
            .putLong("accB", s.accentEnd)
            .putFloat("font", s.fontScale)
            .putInt("radius", s.bubbleRadius)
            .apply()
    }
}