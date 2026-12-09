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
import com.lumy.nn.MathOps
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
import kotlin.math.min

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
    val mode: String = "pretrain"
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
            message = "готовим ($mode)…",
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
                val ts = Settings.state.value.train
                val loc = Checkpoints.locate(applicationContext, Checkpoints.TYPE_LLM)
                val seqLen = ts.seqLen
                val maxSeq = maxOf(ts.seqLen, 128)
                val rng = Random(42L)

                // ─── Общие переменные (заполняются в одной из веток) ───
                val tokenizer: Tokenizer
                val model: LumyMicro
                val resumed: Boolean
                val resumeReason: String
                val resumeStep: Long
                val resumeBest: Float
                val resumeBestVal: Float
                val trainBatchProvider: () -> TrainBatch
                val valLossProvider: () -> Float
                var trainCharsCount = 0
                var valCharsCount = 0
                var trainItemsLabel = ""
                var valItemsLabel = ""

                if (mode == "sft") {
                    // ═══════════════════════════════════════════════════
                    // SFT: учимся диалогу на парах Пользователь:/Lumy:
                    // ═══════════════════════════════════════════════════
                    require(!baseCkptPath.isNullOrBlank()) {
                        "SFT требует путь к базовой модели (EXTRA_CKPT)"
                    }
                    val baseFile = File(baseCkptPath)
                    require(baseFile.exists()) { "базовая модель не найдена: $baseCkptPath" }
                    val baseVocabFile = File(baseFile.parentFile, baseFile.nameWithoutExtension + ".vocab")
                    require(baseVocabFile.exists()) { "рядом с базовой моделью нет .vocab: ${baseVocabFile.name}" }

                    // Токенизатор берём из БАЗЫ — гарантия совпадения vocab
                    tokenizer = withContext(Dispatchers.IO) { Tokenizer.loadFrom(baseVocabFile) }

                    // Пары из dialogs_sft/
                    val sftText = withContext(Dispatchers.IO) { Corpus.loadSft(applicationContext) }
                    require(sftText.isNotBlank()) {
                        "dialogs_sft/ пуст — нечего обучать. Положи .txt с парами Пользователь:/Lumy:"
                    }
                    val allPairs = parseSftPairs(sftText)
                    require(allPairs.isNotEmpty()) {
                        "не удалось распарсить ни одной пары Пользователь:/Lumy: в dialogs_sft/"
                    }

                    val (trainPairs, valPairs) = splitPairs(allPairs, ts.valSplitPercent, rng)
                    trainItemsLabel = "SFT train pairs=${trainPairs.size}"
                    valItemsLabel = "val pairs=${valPairs.size}"

                    // Пробуем продолжить прежний SFT-чекпойнт, если он есть и совместим
                    val sftCkpt = File(loc.dir, "lumy_sft.bin")
                    val sftResume: LumyMicro? = withContext(Dispatchers.IO) {
                        if (sftCkpt.exists()) {
                            runCatching {
                                val m = LumyMicro.loadFrom(sftCkpt)
                                if (m.vocabSize == tokenizer.vocabSize &&
                                    m.dModel == ts.dModel &&
                                    m.nHeads == ts.nHeads &&
                                    m.nLayers == ts.nLayers &&
                                    m.maxSeq == maxSeq
                                ) m else null
                            }.getOrNull()
                        } else null
                    }

                    if (sftResume != null) {
                        model = sftResume
                        resumed = true
                        resumeReason = "продолжаем SFT"
                        resumeStep = sftResume.trainedSteps
                        resumeBest = sftResume.trainedBestLoss
                        resumeBestVal = sftResume.trainedBestValLoss
                    } else {
                        model = withContext(Dispatchers.IO) { LumyMicro.loadFrom(baseFile) }
                        resumed = false
                        resumeReason = "SFT от базы ${baseFile.name}"
                        resumeStep = 0L
                        resumeBest = Float.MAX_VALUE
                        resumeBestVal = Float.MAX_VALUE
                    }

                    trainCharsCount = trainPairs.sumOf { it.first.length + it.second.length }
                    valCharsCount = valPairs.sumOf { it.first.length + it.second.length }

                    trainBatchProvider = {
                        var attempts = 0
                        var ex: SftExample? = null
                        while (ex == null && attempts < 8) {
                            val (q, a) = trainPairs[rng.nextInt(trainPairs.size)]
                            ex = buildSftExample(tokenizer, q, a, maxSeq)
                            attempts++
                        }
                        val chosen = ex
                            ?: throw IllegalStateException(
                                "не удалось построить SFT-пример: все пары длиннее maxSeq=$maxSeq?"
                            )
                        TrainBatch(chosen.inputs, chosen.targets, chosen.mask)
                    }

                    valLossProvider = {
                        if (valPairs.isEmpty()) Float.NaN
                        else {
                            var sum = 0f
                            var n = 0
                            for ((q, a) in valPairs) {
                                val ex = buildSftExample(tokenizer, q, a, maxSeq) ?: continue
                                val logits = model.forward(ex.inputs)
                                sum += MathOps.crossEntropyMasked(
                                    logits, ex.targets, ex.mask, ex.inputs.size, model.vocabSize
                                )
                                n++
                            }
                            if (n > 0) sum / n else Float.NaN
                        }
                    }

                    Log.i(TAG, "SFT: train=${trainPairs.size} val=${valPairs.size} vocab=${tokenizer.vocabSize}")
                } else {
                    // ═══════════════════════════════════════════════════
                    // PRETRAIN: как раньше, окно из корпуса
                    // ═══════════════════════════════════════════════════
                    val corpusData = withContext(Dispatchers.IO) {
                        val fullText = Corpus.load(applicationContext)
                        require(fullText.isNotEmpty()) { "корпус пуст" }
                        val tk = Tokenizer.build(fullText)
                        val (trainText, valText) = Corpus.split(fullText, ts.valSplitPercent)
                        val trainTokens = tk.encodeRaw(trainText)
                        val valTokens = if (valText.isNotEmpty()) tk.encodeRaw(valText) else IntArray(0)
                        val info = Corpus.info(applicationContext)
                        PretrainData(tk, trainTokens, valTokens, info, trainText.length, valText.length)
                    }

                    tokenizer = corpusData.tokenizer
                    trainCharsCount = corpusData.trainChars
                    valCharsCount = corpusData.valChars
                    trainItemsLabel = "train tokens=${corpusData.trainTokens.size}"
                    valItemsLabel = "val tokens=${corpusData.valTokens.size}"

                    val ckptFile = File(loc.dir, "lumy_base.bin")
                    val loaded = withContext(Dispatchers.IO) {
                        if (ckptFile.exists()) runCatching { LumyMicro.loadFrom(ckptFile) }.getOrNull() else null
                    }

                    if (loaded != null) {
                        val vocabMatches = loaded.vocabSize == tokenizer.vocabSize
                        val archMatches = loaded.dModel == ts.dModel &&
                                loaded.nHeads == ts.nHeads &&
                                loaded.nLayers == ts.nLayers &&
                                loaded.maxSeq == maxSeq
                        if (vocabMatches && archMatches) {
                            model = loaded
                            resumed = true
                            resumeReason = "совместим с lumy_base.bin"
                            resumeStep = loaded.trainedSteps
                            resumeBest = loaded.trainedBestLoss
                            resumeBestVal = loaded.trainedBestValLoss
                        } else {
                            model = newLumyMicro(tokenizer.vocabSize, ts, maxSeq)
                            resumed = false
                            resumeReason = "несовместима архитектура или vocab"
                            resumeStep = 0L
                            resumeBest = Float.MAX_VALUE
                            resumeBestVal = Float.MAX_VALUE
                        }
                    } else {
                        model = newLumyMicro(tokenizer.vocabSize, ts, maxSeq)
                        resumed = false
                        resumeReason = "нет чекпойнта"
                        resumeStep = 0L
                        resumeBest = Float.MAX_VALUE
                        resumeBestVal = Float.MAX_VALUE
                    }

                    val trainTokens = corpusData.trainTokens
                    val valTokens = corpusData.valTokens
                    val window = seqLen
                    val maxStart = trainTokens.size - window - 1
                    require(maxStart >= 1) {
                        "корпус слишком короткий: tokens=${trainTokens.size}, нужно ≥ ${window + 2}"
                    }

                    trainBatchProvider = {
                        val start = rng.nextInt(maxStart)
                        val inputs = trainTokens.copyOfRange(start, start + window)
                        val targets = trainTokens.copyOfRange(start + 1, start + window + 1)
                        TrainBatch(inputs, targets, null)
                    }

                    valLossProvider = {
                        if (valTokens.isEmpty()) Float.NaN
                        else model.evalLoss(valTokens, seqLen, maxWindows = 8, rng = rng)
                    }

                    Log.i(TAG, "pretrain: train=${trainTokens.size} val=${valTokens.size} vocab=${tokenizer.vocabSize}")
                }

                // ═══════════════════════════════════════════════════
                // ФАЙЛЫ
                // ═══════════════════════════════════════════════════
                val ckptFile = File(loc.dir, if (mode == "sft") "lumy_sft.bin" else "lumy_base.bin")
                val bestFile = File(ckptFile.parentFile, ckptFile.nameWithoutExtension + ".best.bin")
                val logFile = Checkpoints.logFileFor(ckptFile)
                logger = TrainingLogger(logFile).also { it.open() }

                val info = withContext(Dispatchers.IO) { Corpus.info(applicationContext) }

                logger.header(
                    modelLine = "Model: ${ckptFile.name} (Mode: $mode)",
                    trainLine = "Params: ${model.paramCount()} · vocab: ${tokenizer.vocabSize} · " +
                            "dModel: ${ts.dModel} · heads: ${ts.nHeads} · layers: ${ts.nLayers} · seq: $seqLen",
                    corpusLine = if (mode == "sft")
                        "SFT: $trainItemsLabel, $valItemsLabel (split ${"%.0f".format(ts.valSplitPercent * 100)}%)"
                    else
                        "Corpus: ${info.chars} chars from ${info.totalFiles} files ($trainItemsLabel, $valItemsLabel)",
                    saveDir = loc.dir.absolutePath
                )
                if (resumed) {
                    logger.event("RESUMED step=$resumeStep best=${"%.4f".format(resumeBest)} bestVal=${"%.4f".format(resumeBestVal)}")
                } else {
                    logger.event("FRESH START ($resumeReason)")
                }

                // Для SFT lr меньше — не убить базовые знания
                val effectiveLr = if (mode == "sft") 5e-5f else ts.learningRate
                logger.event("schedule=${ts.lrSchedule} lr=$effectiveLr warmup=${ts.warmupSteps} " +
                        "decay=${ts.lrDecaySteps} minFactor=${ts.lrMinFactor}")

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
                    trainChars = trainCharsCount,
                    valChars = valCharsCount,
                    resumedFromCheckpoint = resumed,
                    resumeReason = resumeReason
                )

                // ═══════════════════════════════════════════════════
                // ЦИКЛ (общий для обоих режимов)
                // ═══════════════════════════════════════════════════
                val t0 = System.currentTimeMillis()
                var step = resumeStep
                var best = resumeBest
                var bestVal = resumeBestVal
                var lossEma = 0f
                val saveEvery = ts.saveEvery.toLong().coerceAtLeast(1L)
                var lastTimerSaveMs = System.currentTimeMillis()
                val timerSaveIntervalMs = 30_000L
                var lastLogStep = step
                val logEvery = 10L
                var lastValStep = resumeStep
                var earlyStopCounter = 0

                while (isActive) {
                    val currentLr = LrScheduler.lrAt(
                        step = step,
                        baseLr = effectiveLr,
                        warmupSteps = ts.warmupSteps,
                        decaySteps = ts.lrDecaySteps,
                        minFactor = ts.lrMinFactor,
                        schedule = ts.lrSchedule
                    )
                    optimizer.setLearningRate(currentLr)

                    // ── Шаг обучения ──
                    val batch = trainBatchProvider()
                    model.zeroGrad()
                    val loss = if (batch.mask != null) {
                        model.computeLossAndGradMasked(batch.inputs, batch.targets, batch.mask)
                    } else {
                        model.computeLossAndGrad(batch.inputs, batch.targets)
                    }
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

                    if (step - lastLogStep >= logEvery) {
                        lastLogStep = step
                        logger.step(step, loss, gNorm, rate, currentLr)
                    }

                    // ── Валидация ──
                    if (step - lastValStep >= ts.valCheckEvery) {
                        lastValStep = step
                        _state.value = _state.value.copy(
                            phase = TrainingPhase.VALIDATING,
                            message = "валидация…"
                        )
                        val vLoss = withContext(Dispatchers.Default) { valLossProvider() }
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

                    // ── Автосейвы ──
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

    // ─── SFT-утилиты ────────────────────────────────────────────────

    /** Один построенный пример: inputs/targets + маска (1 на токенах ответа Lumy). */
    private data class SftExample(
        val inputs: IntArray,
        val targets: IntArray,
        val mask: FloatArray
    )

    /** Данные для pretrain-ветки. */
    private data class PretrainData(
        val tokenizer: Tokenizer,
        val trainTokens: IntArray,
        val valTokens: IntArray,
        val info: Corpus.Info,
        val trainChars: Int,
        val valChars: Int
    )

    /** Один батч для шага обучения. mask == null → pretrain (не маскируем). */
    private data class TrainBatch(
        val inputs: IntArray,
        val targets: IntArray,
        val mask: FloatArray?
    )

    private fun newLumyMicro(vocabSize: Int, ts: com.lumy.data.TrainSettings, maxSeq: Int): LumyMicro =
        LumyMicro(
            vocabSize = vocabSize,
            dModel = ts.dModel,
            nHeads = ts.nHeads,
            nLayers = ts.nLayers,
            dFF = ts.dModel * 4,
            maxSeq = maxSeq
        )

    /** Пары "Пользователь: …\nLumy: …" из свободного текста dialogs_sft/. */
    private fun parseSftPairs(text: String): List<Pair<String, String>> {
        val re = Regex(
            "(?:^|\\n)Пользователь:\\s*(.+?)\\nLumy:\\s*(.+?)(?=\\n(?:Пользователь:|\\z))",
            RegexOption.DOT_MATCHES_ALL
        )
        return re.findAll(text).map { m ->
            m.groupValues[1].trim() to m.groupValues[2].trim()
        }.filter { it.first.isNotBlank() && it.second.isNotBlank() }.toList()
    }

    /** Случайно делит пары на train/val. */
    private fun splitPairs(
        pairs: List<Pair<String, String>>,
        valFraction: Float,
        rng: Random
    ): Pair<List<Pair<String, String>>, List<Pair<String, String>>> {
        if (pairs.size < 10 || valFraction <= 0f) return pairs to emptyList()
        val indices = (0 until pairs.size).toMutableList()
        for (i in indices.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val tmp = indices[i]
            indices[i] = indices[j]
            indices[j] = tmp
        }
        val shuffled = indices.map { pairs[it] }
        val valCount = (shuffled.size * valFraction).toInt().coerceAtLeast(1)
        val train = shuffled.subList(0, shuffled.size - valCount)
        val valid = shuffled.subList(shuffled.size - valCount, shuffled.size)
        return train to valid
    }

    /**
     * Строит один SFT-пример:
     *   full  = [BOS] + encode("Пользователь: q\nLumy: ") + encode(a) + [EOS]
     *   mask  = 0 на токенах промпта, 1 на токенах ответа + EOS
     * Если ответ не влезает в maxSeq — обрезает слева (потеряется старый контекст).
     * Возвращает null, если в окне не осталось ни одного токена ответа.
     */
    private fun buildSftExample(
        tokenizer: Tokenizer,
        q: String,
        a: String,
        maxSeq: Int
    ): SftExample? {
        val promptStr = "Пользователь: $q\nLumy: "
        val promptIds = tokenizer.encodeRaw(promptStr)
        val answerIds = tokenizer.encodeRaw(a)

        val full = IntArray(1 + promptIds.size + answerIds.size + 1)
        full[0] = tokenizer.bosId
        System.arraycopy(promptIds, 0, full, 1, promptIds.size)
        System.arraycopy(answerIds, 0, full, 1 + promptIds.size, answerIds.size)
        full[full.size - 1] = tokenizer.eosId

        // targets[j] = full[j+1]. answerStartTarget = индекс первого target, попадающего в ответ.
        val answerStartTarget = promptIds.size
        val totalTargets = full.size - 1
        val window = min(totalTargets, maxSeq)
        if (window <= 0) return null
        val start = totalTargets - window

        val inputs = IntArray(window) { full[start + it] }
        val targets = IntArray(window) { full[start + it + 1] }
        val mask = FloatArray(window) { j -> if (start + j >= answerStartTarget) 1f else 0f }

        var anyAnswer = false
        for (v in mask) if (v > 0f) { anyAnswer = true; break }
        if (!anyAnswer) return null
        return SftExample(inputs, targets, mask)
    }

    // ─── Ниже — без изменений ───────────────────────────────────────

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