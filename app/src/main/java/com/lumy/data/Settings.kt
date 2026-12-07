package com.lumy.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LrSchedule { Linear, Cosine, Constant }

/** Пресет архитектуры для LumyMicro. См. ModelPresets. */
typealias TrainPreset = ModelPreset

/** Какая модель активна в чате. */
enum class ActiveModel { Micro, Pro }

/** Тема оформления. */
enum class ThemeMode { Dark, Light, System, Ocean, Sunset, Forest }

data class GenSettings(
    val temperature: Float = 0.8f,
    val topK: Int = 20,
    val maxTokens: Int = 128,
    val repetitionPenalty: Float = 1.1f,
    val stopOnUserMarker: Boolean = true
)

data class TrainSettings(
    val learningRate: Float = 2e-4f,
    val weightDecay: Float = 0.01f,
    val gradClip: Float = 1.0f,
    val seqLen: Int = 96,
    val saveEvery: Int = 500,
    val dModel: Int = 192,
    val nHeads: Int = 6,
    val nLayers: Int = 3,

    val preset: ModelPreset = ModelPreset.Micro,
    val warmupSteps: Int = 500,
    val lrSchedule: LrSchedule = LrSchedule.Cosine,
    val lrMinFactor: Float = 0.1f,
    val lrDecaySteps: Int = 20_000,
    val valSplitPercent: Float = 0.05f,
    val valCheckEvery: Int = 500,
    val earlyStopPatience: Int = 5,
    val saveBestCheckpoint: Boolean = true,
    val unkillableTraining: Boolean = false
)

data class ProSettings(
    /** Путь к .gguf файлу. Пустая строка — не выбран. */
    val modelPath: String = "",
    /** Количество слоёв на GPU. 0 = только CPU. */
    val gpuLayers: Int = 0,
    /** Количество потоков. 0 = auto. */
    val threads: Int = 0,
    /** Размер контекста в токенах. */
    val contextSize: Int = 2048,
    /** Размер батча. */
    val batchSize: Int = 512
) {
    val isConfigured: Boolean get() = modelPath.isNotBlank()
}

data class ParserSettings(
    val autoMode: Boolean = true,
    val totalArticles: Int = 50,
    val minChars: Int = 3000,
    val maxArticlesPerTopic: Int = 500,
    val maxSubcategoryDepth: Int = 2,
    val requestDelayMs: Int = 300
)

data class UiSettings(
    val theme: ThemeMode = ThemeMode.Dark,
    /** Показывать ли графики на панели обучения. */
    val showCharts: Boolean = true,
    /** Показывать ли технические системные сообщения в чате. */
    val showSystemMessages: Boolean = true
)

data class SettingsState(
    val gen: GenSettings = GenSettings(),
    val train: TrainSettings = TrainSettings(),
    val pro: ProSettings = ProSettings(),
    val parser: ParserSettings = ParserSettings(),
    val ui: UiSettings = UiSettings(),
    val activeModel: ActiveModel = ActiveModel.Micro
)

object Settings {

    private const val PREF = "lumy_settings"
    private lateinit var sp: SharedPreferences

    private val _state = MutableStateFlow(SettingsState())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        _state.value = read()
    }

    fun updateGen(block: (GenSettings) -> GenSettings) {
        _state.value = _state.value.copy(gen = block(_state.value.gen))
        persist()
    }

    fun updateTrain(block: (TrainSettings) -> TrainSettings) {
        _state.value = _state.value.copy(train = block(_state.value.train))
        persist()
    }

    fun updatePro(block: (ProSettings) -> ProSettings) {
        _state.value = _state.value.copy(pro = block(_state.value.pro))
        persist()
    }

    fun updateParser(block: (ParserSettings) -> ParserSettings) {
        _state.value = _state.value.copy(parser = block(_state.value.parser))
        persist()
    }

    fun updateUi(block: (UiSettings) -> UiSettings) {
        _state.value = _state.value.copy(ui = block(_state.value.ui))
        persist()
    }

    fun setActiveModel(model: ActiveModel) {
        _state.value = _state.value.copy(activeModel = model)
        persist()
    }

    /** Применить готовый пресет архитектуры. */
    fun applyPreset(preset: ModelPreset) {
        if (preset == ModelPreset.Custom) {
            updateTrain { it.copy(preset = ModelPreset.Custom) }
            return
        }
        val current = _state.value.train
        val merged = current.copy(
            preset = preset,
            dModel = preset.dModel,
            nHeads = preset.nHeads,
            nLayers = preset.nLayers,
            seqLen = preset.seqLen,
            learningRate = preset.learningRate,
            saveEvery = preset.saveEvery
        )
        _state.value = _state.value.copy(train = merged)
        persist()
    }

    fun reset() {
        sp.edit().clear().apply()
        _state.value = SettingsState()
    }

    private fun read(): SettingsState {
        val gen = GenSettings(
            temperature = sp.getFloat("gen.temperature", 0.8f),
            topK = sp.getInt("gen.topK", 20),
            maxTokens = sp.getInt("gen.maxTokens", 128),
            repetitionPenalty = sp.getFloat("gen.repPenalty", 1.1f),
            stopOnUserMarker = sp.getBoolean("gen.stopOnUserMarker", true)
        )
        val train = TrainSettings(
            learningRate = sp.getFloat("train.lr", 2e-4f),
            weightDecay = sp.getFloat("train.wd", 0.01f),
            gradClip = sp.getFloat("train.gradClip", 1.0f),
            seqLen = sp.getInt("train.seqLen", 96),
            saveEvery = sp.getInt("train.saveEvery", 500),
            dModel = sp.getInt("train.dModel", 192),
            nHeads = sp.getInt("train.nHeads", 6),
            nLayers = sp.getInt("train.nLayers", 3),
            preset = when (sp.getString("train.preset", "micro")) {
                "nano" -> ModelPreset.Nano
                "micro" -> ModelPreset.Micro
                "small" -> ModelPreset.Small
                "medium" -> ModelPreset.Medium
                "large" -> ModelPreset.Large
                else -> ModelPreset.Custom
            },
            warmupSteps = sp.getInt("train.warmup", 500),
            lrSchedule = when (sp.getString("train.lrSchedule", "cosine")) {
                "linear" -> LrSchedule.Linear
                "constant" -> LrSchedule.Constant
                else -> LrSchedule.Cosine
            },
            lrMinFactor = sp.getFloat("train.lrMinFactor", 0.1f),
            lrDecaySteps = sp.getInt("train.lrDecaySteps", 20_000),
            valSplitPercent = sp.getFloat("train.valSplit", 0.05f),
            valCheckEvery = sp.getInt("train.valCheckEvery", 500),
            earlyStopPatience = sp.getInt("train.earlyStop", 5),
            saveBestCheckpoint = sp.getBoolean("train.saveBest", true),
            unkillableTraining = sp.getBoolean("train.unkillable", false)
        )
        val pro = ProSettings(
            modelPath = sp.getString("pro.modelPath", "") ?: "",
            gpuLayers = sp.getInt("pro.gpuLayers", 0),
            threads = sp.getInt("pro.threads", 0),
            contextSize = sp.getInt("pro.contextSize", 2048),
            batchSize = sp.getInt("pro.batchSize", 512)
        )
        val parser = ParserSettings(
            autoMode = sp.getBoolean("parser.autoMode", true),
            totalArticles = sp.getInt("parser.total", 50),
            minChars = sp.getInt("parser.minChars", 3000),
            maxArticlesPerTopic = sp.getInt("parser.maxPerTopic", 500),
            maxSubcategoryDepth = sp.getInt("parser.subDepth", 2),
            requestDelayMs = sp.getInt("parser.delay", 300)
        )
        val ui = UiSettings(
            theme = when (sp.getString("ui.theme", "dark")) {
                "light" -> ThemeMode.Light
                "system" -> ThemeMode.System
                "ocean" -> ThemeMode.Ocean
                "sunset" -> ThemeMode.Sunset
                "forest" -> ThemeMode.Forest
                else -> ThemeMode.Dark
            },
            showCharts = sp.getBoolean("ui.showCharts", true),
            showSystemMessages = sp.getBoolean("ui.showSystemMessages", true)
        )
        val activeModel = when (sp.getString("activeModel", "micro")) {
            "pro" -> ActiveModel.Pro
            else -> ActiveModel.Micro
        }
        return SettingsState(gen, train, pro, parser, ui, activeModel)
    }

    private fun persist() {
        val s = _state.value
        sp.edit()
            .putFloat("gen.temperature", s.gen.temperature)
            .putInt("gen.topK", s.gen.topK)
            .putInt("gen.maxTokens", s.gen.maxTokens)
            .putFloat("gen.repPenalty", s.gen.repetitionPenalty)
            .putBoolean("gen.stopOnUserMarker", s.gen.stopOnUserMarker)

            .putFloat("train.lr", s.train.learningRate)
            .putFloat("train.wd", s.train.weightDecay)
            .putFloat("train.gradClip", s.train.gradClip)
            .putInt("train.seqLen", s.train.seqLen)
            .putInt("train.saveEvery", s.train.saveEvery)
            .putInt("train.dModel", s.train.dModel)
            .putInt("train.nHeads", s.train.nHeads)
            .putInt("train.nLayers", s.train.nLayers)
            .putString("train.preset", s.train.preset.name.lowercase())
            .putInt("train.warmup", s.train.warmupSteps)
            .putString("train.lrSchedule", s.train.lrSchedule.name.lowercase())
            .putFloat("train.lrMinFactor", s.train.lrMinFactor)
            .putInt("train.lrDecaySteps", s.train.lrDecaySteps)
            .putFloat("train.valSplit", s.train.valSplitPercent)
            .putInt("train.valCheckEvery", s.train.valCheckEvery)
            .putInt("train.earlyStop", s.train.earlyStopPatience)
            .putBoolean("train.saveBest", s.train.saveBestCheckpoint)
            .putBoolean("train.unkillable", s.train.unkillableTraining)

            .putString("pro.modelPath", s.pro.modelPath)
            .putInt("pro.gpuLayers", s.pro.gpuLayers)
            .putInt("pro.threads", s.pro.threads)
            .putInt("pro.contextSize", s.pro.contextSize)
            .putInt("pro.batchSize", s.pro.batchSize)

            .putBoolean("parser.autoMode", s.parser.autoMode)
            .putInt("parser.total", s.parser.totalArticles)
            .putInt("parser.minChars", s.parser.minChars)
            .putInt("parser.maxPerTopic", s.parser.maxArticlesPerTopic)
            .putInt("parser.subDepth", s.parser.maxSubcategoryDepth)
            .putInt("parser.delay", s.parser.requestDelayMs)

            .putString("ui.theme", s.ui.theme.name.lowercase())
            .putBoolean("ui.showCharts", s.ui.showCharts)
            .putBoolean("ui.showSystemMessages", s.ui.showSystemMessages)

            .putString("activeModel", s.activeModel.name.lowercase())
            .apply()
    }
}