package com.lumy.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.lumy.MainActivity
import com.lumy.R
import com.lumy.data.Checkpoints
import com.lumy.data.Corpus
import com.lumy.data.Settings
import com.lumy.nn.Adam
import com.lumy.nn.LrScheduler
import com.lumy.nn.LumyMicro
import com.lumy.nn.Tokenizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Random

enum class TrainingPhase { IDLE, LOADING, TRAINING, VALIDATING, EARLY_STOP, ERROR }

data class TrainingState(
    val running: Boolean = false,
    val unkillable: Boolean = false,
    val phase: TrainingPhase = TrainingPhase.IDLE,
    val message: String = "",
    val trace: String = "",
    val epoch: Int = 0,
    val step: Long = 0L,
    val loss: Float = 0f,
    val valLoss: Float = Float.NaN,
    val bestLoss: Float = Float.MAX_VALUE,
    val bestValLoss: Float = Float.MAX_VALUE,
    val gradNorm: Float = 0f,
    val elapsedMs: Long = 0L,
    val rate: Float = 0f,
    val currentLr: Float = 0f,
    val paramCount: Int = 0,
    val vocabSize: Int = 0,
    val seqLen: Int = 0,
    val checkpointPath: String = "",
    val bestCheckpointPath: String = "",
    val logPath: String = "",
    val lastSavedStep: Long = -1L,
    val lastValStep: Long = -1L,
    val saveDir: String = "",
    val usingFallback: Boolean = false,
    val saveError: String = "",
    val corpusFiles: Int = 0,
    val corpusChars: Int = 0,
    val corpusExternalFiles: Int = 0,
    val trainChars: Int = 0,
    val valChars: Int = 0,
    val resumedFromCheckpoint: Boolean = false,
    val resumeReason: String = "",
    val earlyStopCounter: Int = 0,
    val mode: String = "pretrain" // ДОБАВЛЕНО: pretrain или sft
)

class TrainingService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var scope: CoroutineScope? = null
    private var job: Job? = null

    @Volatile private var saveRequested = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTraining(intent)
            ACTION_STOP -> stopTrainingAndSelf()
            ACTION_SAVE_NOW -> { saveRequested = true }
            ACTION_SET_UNKILLABLE -> {
                val enabled = intent.getBooleanExtra(EXTRA_UNKILLABLE, false)
                _state.value = _state.value.copy(unkillable = enabled)
                applyWakeLockPolicy()
            }
        }
        return START_STICKY
    }

    private fun startTraining(intent: Intent?) {
        if (job?.isActive == true) return
        
        val mode = intent?.getStringExtra(EXTRA_MODE) ?: "pretrain"
        val baseCkptPath = intent?.getStringExtra(EXTRA_CKPT)
        
        startForeground(NOTIF_ID, buildNotification(_state.value))
        applyWakeLockPolicy()

        _state.value = _state.value.copy(
            running = true,
            phase = TrainingPhase.LOADING,
            message = "готовим корпус ($mode)…",
            trace = "",
            saveError = "",
            earlyStopCounter = 0,
            mode = mode
        )

        val s = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope = s
        job = s.launch {
            var logger: TrainingLogger? = null
            try {
                // ─── 1. Корпус + split ─────────────────────────
                val ts = Settings.state.value.train
                
                val corpusData = withContext(Dispatchers.IO) {
                    // Для SFT токенизатор берем из БАЗОВОГО корпуса, чтобы Vocab совпал
                    val tokenizerBaseText = if (mode == "sft") Corpus.load(applicationContext) else ""
                    val tk = if (mode == "sft") {
                        Tokenizer.build(tokenizerBaseText)
                    } else {
                        Tokenizer.build(Corpus.load(applicationContext))
                    }
                
                    // Текст для обучения берем в зависимости от режима
                    val fullText = if (mode == "sft") {
                        Corpus.loadSft(applicationContext)
                    } else {
                        Corpus.load(applicationContext)
                    }
                    
                    require(fullText.isNotEmpty()) { "корпус пуст" }
                
                    val (trainText, valText) = Corpus.split(fullText, ts.valSplitPercent)
                
                    val trainTokens = tk.encodeRaw(trainText)
                    val valTokens = if (valText.isNotEmpty()) tk.encodeRaw(valText) else IntArray(0)
                
                    val info = Corpus.info(applicationContext)
                    CorpusData(tk, trainTokens, valTokens, info, trainText.length, valText.length)
                }

                val tokenizer = corpusData.tokenizer
                val trainTokens = corpusData.trainTokens
                val valTokens = corpusData.valTokens
                val info = corpusData.info

                Log.i(TAG, "mode=$mode corpus: train=${trainTokens.size} val=${valTokens.size} vocab=${tokenizer.vocabSize}")

                // ─── 2. Модель ────────────────────────────────
                val seqLen = ts.seqLen
                val maxSeq = maxOf(ts.seqLen, 128)

                val loc = Checkpoints.locate(applicationContext, Checkpoints.TYPE_LLM)
                
                // Имя файла зависит от режима
                val fileName = if (mode == "sft") "lumy_sft.bin" else "lumy_base.bin"
                val ckptFile = File(loc.dir, fileName)
                
                // Для SFT не перезаписываем базовый best, создаем свой
                val bestFile = File(ckptFile.parentFile, ckptFile.nameWithoutExtension + ".best.bin")
                val logFile = Checkpoints.logFileFor(ckptFile)

                logger = TrainingLogger(logFile).also { it.open() }

                // ─── 3. Resume или с нуля ────────────────────
                val loaded = withContext(Dispatchers.IO) {
                    if (mode == "sft" && baseCkptPath != null) {
                        // В SFT грузим веса из базы
                        val baseFile = File(baseCkptPath)
                        if (baseFile.exists()) runCatching { LumyMicro.loadFrom(baseFile) }.getOrNull() else null
                    } else if (mode == "pretrain" && ckptFile.exists()) {
                        // В pretrain грузим свой последний чекпойнт
                        runCatching { LumyMicro.loadFrom(ckptFile) }.getOrNull()
                    } else null
                }

                val model: LumyMicro
                val resumed: Boolean
                val resumeReason: String
                val resumeStep: Long
                val resumeBest: Float
                val resumeBestVal: Float

                if (loaded == null) {
                    model = LumyMicro(
                        vocabSize = tokenizer.vocabSize,
                        dModel = ts.dModel,
                        nHeads = ts.nHeads,
                        nLayers = ts.nLayers,
                        dFF = ts.dModel * 4,
                        maxSeq = maxSeq
                    )
                    resumed = false
                    resumeReason = if (mode == "sft") "нет базовой модели" else "нет чекпойнта"
                    resumeStep = 0L
                    resumeBest = Float.MAX_VALUE
                    resumeBestVal = Float.MAX_VALUE
                } else {
                    val vocabMatches = loaded.vocabSize == tokenizer.vocabSize
                    val archMatches = loaded.dModel == ts.dModel &&
                            loaded.nHeads == ts.nHeads &&
                            loaded.nLayers == ts.nLayers &&
                            loaded.maxSeq == maxSeq
                    if (vocabMatches && archMatches) {
                        model = loaded
                        if (mode == "sft") {
                            // SFT всегда начинается с шага 0, даже если база была обучена
                            resumed = false
                            resumeReason = "SFT от базы"
                            resumeStep = 0L
                            resumeBest = Float.MAX_VALUE
                            resumeBestVal = Float.MAX_VALUE
                        } else {
                            resumed = true
                            resumeReason = "совместим"
                            resumeStep = loaded.trainedSteps
                            resumeBest = loaded.trainedBestLoss
                            resumeBestVal = loaded.trainedBestValLoss
                        }
                    } else {
                        model = LumyMicro(
                            vocabSize = tokenizer.vocabSize,
                            dModel = ts.dModel,
                            nHeads = ts.nHeads,
                            nLayers = ts.nLayers,
                            dFF = ts.dModel * 4,
                            maxSeq = maxSeq
                        )
                        resumed = false
                        resumeReason = "несовместима архитектура или vocab"
                        resumeStep = 0L
                        resumeBest = Float.MAX_VALUE
                        resumeBestVal = Float.MAX_VALUE
                    }
                }

                logger.header(
                    modelLine = "Model: ${ckptFile.name} (Mode: $mode)",
                    trainLine = "Params: ${model.paramCount()} · vocab: ${tokenizer.vocabSize} · " +
                            "dModel: ${ts.dModel} · heads: ${ts.nHeads} · layers: ${ts.nLayers} · seq: $seqLen",
                    corpusLine = "Corpus: ${info.chars} chars from ${info.totalFiles} files " +
                            "(train: ${trainTokens.size}, val: ${valTokens.size}, split: ${"%.0f".format(ts.valSplitPercent * 100)}%)",
                    saveDir = loc.dir.absolutePath
                )
                
                if (resumed) {
                    logger.event("RESUMED at step=$resumeStep best=${"%.4f".format(resumeBest)} bestVal=${"%.4f".format(resumeBestVal)}")
                } else {
                    logger.event("FRESH START ($resumeReason)")
                }
                
                // Для SFT используем маленький lr, чтобы не убить веса
                val effectiveLr = if (mode == "sft") 5e-5f else ts.learningRate
                
                logger.event("schedule=${ts.lrSchedule} lr=$effectiveLr warmup=${ts.warmupSteps} " +
                        "decay=${ts.lrDecaySteps} minFactor=${ts.lrMinFactor}")
                logger.event("val: check=${ts.valCheckEvery} patience=${ts.earlyStopPatience} split=${ts.valSplitPercent}")

                val optimizer = Adam(model.params, lr = effectiveLr, weightDecay = ts.weightDecay)

                LiveModel.model = model
                LiveModel.tokenizer = tokenizer
                LiveModel.ckptFile = ckptFile
                LiveModel.bestFile = bestFile
                LiveModel.currentStep = resumeStep
                LiveModel.logger = logger
                LiveModel.bestLoss = resumeBest
                LiveModel.bestValLoss = resumeBestVal
                LiveModel.earlyStopCounter = 0

                _state.value = _state.value.copy(
                    phase = TrainingPhase.TRAINING,
                    message = if (resumed) "продолжаем с шага $resumeStep" else "новое обучение ($mode)",
                    paramCount = model.paramCount(),
                    vocabSize = tokenizer.vocabSize,
                    seqLen = seqLen,
                    step = resumeStep,
                    epoch = (resumeStep / 100).toInt(),
                    loss = 0f,
                    valLoss = Float.NaN,
                    bestLoss = resumeBest,
                    bestValLoss = resumeBestVal,
                    currentLr = effectiveLr,
                    checkpointPath = ckptFile.absolutePath,
                    bestCheckpointPath = if (bestFile.exists()) bestFile.absolutePath else "",
                    logPath = logFile.absolutePath,
                    saveDir = loc.dir.absolutePath,
                    usingFallback = loc.usingFallback,
                    corpusFiles = info.totalFiles,
                    corpusChars = info.chars,
                    corpusExternalFiles = info.externalFileCount,
                    trainChars = corpusData.trainChars,
                    valChars = corpusData.valChars,
                    resumedFromCheckpoint = resumed,
                    resumeReason = resumeReason
                )

                // ─── 4. Цикл обучения ────────────────────────
                val t0 = System.currentTimeMillis()
                var step = resumeStep
                var best = resumeBest
                var bestVal = resumeBestVal
                var lossEma = 0f
                val window = seqLen
                val maxStart = trainTokens.size - window - 1
                if (maxStart < 1) {
                    throw IllegalStateException(
                        "корпус слишком короткий: tokens=${trainTokens.size}, нужно ≥ ${window + 2}"
                    )
                }

                val saveEvery = ts.saveEvery.toLong().coerceAtLeast(1L)
                var lastTimerSaveMs = System.currentTimeMillis()
                val timerSaveIntervalMs = 30_000L
                var lastLogStep = step
                val logEvery = 10L
                var lastValStep = resumeStep
                var earlyStopCounter = 0
                val rng = Random(42L)

                Log.i(TAG, "start: train=${trainTokens.size} val=${valTokens.size} window=$window resume=$resumeStep")

                while (isActive) {
                    // ── LR из scheduler ─────────────────────
                    val currentLr = LrScheduler.lrAt(
                        step = step,
                        baseLr = effectiveLr, // Используем effectiveLr
                        warmupSteps = ts.warmupSteps,
                        decaySteps = ts.lrDecaySteps,
                        minFactor = ts.lrMinFactor,
                        schedule = ts.lrSchedule
                    )
                    optimizer.setLearningRate(currentLr)

                    // ── Шаг обучения ────────────────────────
                    val start = rng.nextInt(maxStart)
                    val inputs = trainTokens.copyOfRange(start, start + window)
                    val targets = trainTokens.copyOfRange(start + 1, start + window + 1)

                    model.zeroGrad()
                    val loss = model.computeLossAndGrad(inputs, targets)
                    val gNorm = optimizer.step(model.grads, maxGradNorm = ts.gradClip)

                    step += 1
                    LiveModel.currentStep = step
                    lossEma = if (step == resumeStep + 1L) loss else 0.95f * lossEma + 0.05f * loss
                    if (loss < best) {
                        best = loss
                        LiveModel.bestLoss = best
                    }

                    val elapsed = System.currentTimeMillis() - t0
                    val rate = if (elapsed > 0) (step - resumeStep) * 1000f / elapsed else 0f

                    _state.value = _state.value.copy(
                        running = true,
                        phase = TrainingPhase.TRAINING,
                        step = step,
                        epoch = (step / 100).toInt(),
                        loss = loss,
                        bestLoss = best,
                        gradNorm = gNorm,
                        elapsedMs = elapsed,
                        rate = rate,
                        currentLr = currentLr
                    )

                    // ── Лог ─────────────────────────────────
                    if (step - lastLogStep >= logEvery) {
                        lastLogStep = step
                        logger.step(step, loss, gNorm, rate, currentLr)
                    }

                    // ── Валидация ───────────────────────────
                    if (valTokens.isNotEmpty() && step - lastValStep >= ts.valCheckEvery) {
                        lastValStep = step
                        _state.value = _state.value.copy(
                            phase = TrainingPhase.VALIDATING,
                            message = "валидация…"
                        )
                        val vLoss = withContext(Dispatchers.Default) {
                            model.evalLoss(valTokens, seqLen, maxWindows = 8, rng = rng)
                        }
                        logger.event("VAL step=$step val_loss=${"%.4f".format(vLoss)}")

                        _state.value = _state.value.copy(
                            phase = TrainingPhase.TRAINING,
                            message = "",
                            valLoss = vLoss,
                            lastValStep = step
                        )

                        if (!vLoss.isNaN() && vLoss < bestVal) {
                            bestVal = vLoss
                            model.trainedBestValLoss = bestVal
                            LiveModel.bestValLoss = bestVal
                            earlyStopCounter = 0
                            LiveModel.earlyStopCounter = 0

                            if (ts.saveBestCheckpoint) {
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        model.trainedSteps = step
                                        model.trainedBestLoss = best
                                        model.saveTo(bestFile)
                                        tokenizer.saveTo(File(bestFile.parentFile, bestFile.nameWithoutExtension + ".vocab"))
                                    }.onFailure { Log.e(TAG, "best save failed", it) }
                                }
                                _state.value = _state.value.copy(bestCheckpointPath = bestFile.absolutePath)
                                logger.event("BEST saved at step=$step val=${"%.4f".format(vLoss)}")
                            }
                            _state.value = _state.value.copy(bestValLoss = bestVal)
                        } else {
                            earlyStopCounter++
                            LiveModel.earlyStopCounter = earlyStopCounter
                            _state.value = _state.value.copy(earlyStopCounter = earlyStopCounter)
                            logger.event("no improve val=$earlyStopCounter/${ts.earlyStopPatience}")

                            if (ts.earlyStopPatience > 0 && earlyStopCounter >= ts.earlyStopPatience) {
                                logger.event("EARLY STOP triggered at step=$step")
                                _state.value = _state.value.copy(
                                    phase = TrainingPhase.EARLY_STOP,
                                    message = "early stop: val_loss не улучшается $earlyStopCounter проверок"
                                )
                                model.trainedSteps = step
                                model.trainedBestLoss = best
                                model.trainedBestValLoss = bestVal
                                withContext(Dispatchers.IO) {
                                    runCatching { saveCheckpoint(model, tokenizer, ckptFile) }
                                }
                                logger.footer(step, best)
                                break
                            }
                        }
                    }

                    // ── Автосейв ────────────────────────────
                    if (step % saveEvery == 0L) {
                        model.trainedSteps = step
                        model.trainedBestLoss = best
                        model.trainedBestValLoss = bestVal
                        saveAndReport(model, tokenizer, ckptFile, step)
                        logger.event("autosave (stepEvery) at $step")
                    }

                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastTimerSaveMs >= timerSaveIntervalMs) {
                        lastTimerSaveMs = nowMs
                        model.trainedSteps = step
                        model.trainedBestLoss = best
                        model.trainedBestValLoss = bestVal
                        saveAndReport(model, tokenizer, ckptFile, step)
                    }

                    if (saveRequested) {
                        saveRequested = false
                        model.trainedSteps = step
                        model.trainedBestLoss = best
                        model.trainedBestValLoss = bestVal
                        saveAndReport(model, tokenizer, ckptFile, step)
                        logger.event("autosave (manual) at $step")
                    }

                    if (step % 5L == 0L) updateNotification(_state.value)
                    if (step % 20L == 0L) delay(1)
                }

                model.trainedSteps = step
                model.trainedBestLoss = best
                model.trainedBestValLoss = bestVal
                saveAndReportNonCancellable(model, tokenizer, ckptFile, step)
                logger.footer(step, best)

            } catch (ce: CancellationException) {
                Log.i(TAG, "cancelled")
                val m = LiveModel.model
                val tk = LiveModel.tokenizer
                val f = LiveModel.ckptFile
                val st = LiveModel.currentStep
                val best = LiveModel.bestLoss
                val bestVal = LiveModel.bestValLoss
                if (m != null && tk != null && f != null) {
                    runCatching {
                        runBlocking {
                            withTimeoutOrNull(5000) {
                                withContext(NonCancellable + Dispatchers.IO) {
                                    m.trainedSteps = st
                                    m.trainedBestLoss = best
                                    m.trainedBestValLoss = bestVal
                                    saveCheckpoint(m, tk, f)
                                }
                            }
                        }
                    }.onSuccess {
                        _state.value = _state.value.copy(lastSavedStep = st)
                        logger?.footer(st, best)
                    }.onFailure {
                        _state.value = _state.value.copy(saveError = "cancel-save: ${it.message}")
                    }
                }
            } catch (t: Throwable) {
                val fullTrace = t.stackTraceToString()
                Log.e(TAG, "crash", t)
                logger?.event("CRASH: ${t.javaClass.simpleName}: ${t.message}")
                logger?.footer(LiveModel.currentStep, LiveModel.bestLoss)
                _state.value = _state.value.copy(
                    running = false,
                    phase = TrainingPhase.ERROR,
                    message = "${t.javaClass.simpleName}: ${t.message ?: ""}",
                    trace = fullTrace.take(1500)
                )
                updateNotification(_state.value)
            } finally {
                runCatching { logger?.close() }
            }
        }
    }

    private fun estimateParamCount(vocabSize: Int, ts: com.lumy.data.TrainSettings): Int {
        val d = ts.dModel
        val emb = vocabSize * d
        val pos = 128 * d
        val perBlock = (4 * d * d + 4 * d) + (2 * d * 4 * d + 5 * d) + 4 * d
        val head = d * vocabSize
        val ln = 2 * d
        return emb + pos + perBlock * ts.nLayers + head + ln
    }

    private suspend fun saveAndReport(
        model: LumyMicro,
        tokenizer: Tokenizer,
        file: File,
        step: Long
    ) {
        val res = withContext(NonCancellable + Dispatchers.IO) {
            runCatching { saveCheckpoint(model, tokenizer, file) }
        }
        res.onSuccess {
            _state.value = _state.value.copy(
                checkpointPath = file.absolutePath,
                lastSavedStep = step,
                saveError = ""
            )
        }.onFailure {
            _state.value = _state.value.copy(saveError = it.message ?: it.javaClass.simpleName)
            Log.e(TAG, "save failed", it)
        }
    }

    private suspend fun saveAndReportNonCancellable(
        model: LumyMicro,
        tokenizer: Tokenizer,
        file: File,
        step: Long
    ) {
        val res = withContext(NonCancellable + Dispatchers.IO) {
            runCatching { saveCheckpoint(model, tokenizer, file) }
        }
        res.onSuccess {
            _state.value = _state.value.copy(lastSavedStep = step, saveError = "")
        }.onFailure {
            _state.value = _state.value.copy(saveError = it.message ?: it.javaClass.simpleName)
        }
    }

    private fun saveCheckpoint(model: LumyMicro, tokenizer: Tokenizer, file: File) {
        if (!file.parentFile.exists()) file.parentFile?.mkdirs()
        if (!file.parentFile.canWrite()) {
            throw IllegalStateException("нет доступа на запись: ${file.parentFile}")
        }
        model.saveTo(file)
        val vocabFile = File(file.parentFile, file.nameWithoutExtension + ".vocab")
        tokenizer.saveTo(vocabFile)
        Log.i(TAG, "saved ${file.absolutePath} (${file.length()} b)")
    }

    private fun stopTrainingAndSelf() {
        job?.cancel()

        val m = LiveModel.model
        val tk = LiveModel.tokenizer
        val f = LiveModel.ckptFile
        val st = LiveModel.currentStep
        val best = LiveModel.bestLoss
        val bestVal = LiveModel.bestValLoss
        if (m != null && tk != null && f != null) {
            runCatching {
                runBlocking {
                    withTimeoutOrNull(3000) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            m.trainedSteps = st
                            m.trainedBestLoss = best
                            m.trainedBestValLoss = bestVal
                            saveCheckpoint(m, tk, f)
                        }
                    }
                }
            }.onSuccess {
                _state.value = _state.value.copy(lastSavedStep = st, saveError = "")
                runCatching {
                    LiveModel.logger?.footer(st, best)
                    LiveModel.logger?.close()
                }
            }.onFailure {
                _state.value = _state.value.copy(saveError = it.message ?: it.javaClass.simpleName)
            }
        } else {
            runCatching {
                LiveModel.logger?.footer(st, best)
                LiveModel.logger?.close()
            }
        }

        job = null
        scope?.cancel(); scope = null
        LiveModel.clear()
        _state.value = _state.value.copy(running = false, phase = TrainingPhase.IDLE)
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        job?.cancel()
        val m = LiveModel.model
        val tk = LiveModel.tokenizer
        val f = LiveModel.ckptFile
        val st = LiveModel.currentStep
        val best = LiveModel.bestLoss
        val bestVal = LiveModel.bestValLoss
        if (m != null && tk != null && f != null) {
            runCatching {
                runBlocking {
                    withTimeoutOrNull(3000) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            m.trainedSteps = st
                            m.trainedBestLoss = best
                            m.trainedBestValLoss = bestVal
                            saveCheckpoint(m, tk, f)
                        }
                    }
                }
            }.onSuccess {
                _state.value = _state.value.copy(lastSavedStep = st)
                runCatching {
                    LiveModel.logger?.footer(st, best)
                    LiveModel.logger?.close()
                }
            }
        }
        scope?.cancel()
        LiveModel.clear()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun applyWakeLockPolicy() {
        val s = _state.value
        if (s.running && s.unkillable) acquireWakeLock() else releaseWakeLock()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Lumy::TrainingWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Lumy Training",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Прогресс обучения Lumy Micro"
                        setShowBadge(false)
                    }
                )
            }
        }
    }

    private fun buildNotification(state: TrainingState): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, TrainingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val text = when (state.phase) {
            TrainingPhase.LOADING -> state.message.ifEmpty { "загрузка…" }
            TrainingPhase.VALIDATING -> "валидация на шаге ${state.step}"
            TrainingPhase.TRAINING -> {
                val valPart = if (!state.valLoss.isNaN()) " · val ${"%.4f".format(state.valLoss)}" else ""
                "step ${state.step} · loss ${"%.4f".format(state.loss)}$valPart"
            }
            TrainingPhase.EARLY_STOP -> "early stop на шаге ${state.step}"
            TrainingPhase.ERROR -> "ошибка: ${state.message}"
            TrainingPhase.IDLE -> "готов к запуску"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(if (state.resumedFromCheckpoint) "Lumy продолжает" else "Lumy обучается (${state.mode})")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_lumy_logo)
            .setOngoing(state.running)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Стоп", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun updateNotification(state: TrainingState) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID, buildNotification(state))
    }

    private data class CorpusData(
        val tokenizer: Tokenizer,
        val trainTokens: IntArray,
        val valTokens: IntArray,
        val info: Corpus.Info,
        val trainChars: Int,
        val valChars: Int
    )

    private object LiveModel {
        @Volatile var model: LumyMicro? = null
        @Volatile var tokenizer: Tokenizer? = null
        @Volatile var ckptFile: File? = null
        @Volatile var bestFile: File? = null
        @Volatile var currentStep: Long = 0L
        @Volatile var bestLoss: Float = Float.MAX_VALUE
        @Volatile var bestValLoss: Float = Float.MAX_VALUE
        @Volatile var logger: TrainingLogger? = null
        @Volatile var earlyStopCounter: Int = 0

        fun clear() {
            model = null; tokenizer = null; ckptFile = null; bestFile = null
            currentStep = 0L; bestLoss = Float.MAX_VALUE; bestValLoss = Float.MAX_VALUE
            logger = null; earlyStopCounter = 0
        }
    }

    companion object {
        const val ACTION_START = "com.lumy.action.START"
        const val ACTION_STOP = "com.lumy.action.STOP"
        const val ACTION_SAVE_NOW = "com.lumy.action.SAVE_NOW"
        const val ACTION_SET_UNKILLABLE = "com.lumy.action.SET_UNKILLABLE"
        
        const val EXTRA_UNKILLABLE = "unkillable"
        const val EXTRA_MODE = "mode"
        const val EXTRA_CKPT = "ckpt"

        private const val TAG = "LumyTrain"
        private const val CHANNEL_ID = "lumy_training"
        private const val NOTIF_ID = 42

        private val _state = MutableStateFlow(TrainingState())
        val state: StateFlow<TrainingState> = _state.asStateFlow()

        fun start(context: Context, mode: String = "pretrain", ckptPath: String? = null) {
            val i = Intent(context, TrainingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_MODE, mode)
                .putExtra(EXTRA_CKPT, ckptPath)
                
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
            else context.startService(i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, TrainingService::class.java).setAction(ACTION_STOP))
        }

        fun saveNow(context: Context) {
            context.startService(Intent(context, TrainingService::class.java).setAction(ACTION_SAVE_NOW))
        }

        fun setUnkillable(context: Context, enabled: Boolean) {
            context.startService(
                Intent(context, TrainingService::class.java)
                    .setAction(ACTION_SET_UNKILLABLE)
                    .putExtra(EXTRA_UNKILLABLE, enabled)
            )
        }
    }
}