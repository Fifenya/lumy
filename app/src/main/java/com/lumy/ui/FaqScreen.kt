package com.lumy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class FaqEntry(
    val id: String,
    val title: String,
    val body: String
)

private val FAQ: List<FaqEntry> = listOf(
    FaqEntry(
        id = "what",
        title = "Что такое Lumy",
        body = """
            Lumy — приложение с двумя нейросетями в одном интерфейсе.

            1. Lumy Micro — небольшая языковая модель (трансформер, ~429 000 параметров), которая живёт и обучается прямо на телефоне. Полностью наша: без интернета, без облака, без внешних серверов.

            2. Lumy Pro — планируемый режим для больших моделей (Qwen 0.5B, TinyLlama 1.1B), которые работают через llama.cpp. Пока не подключён — нужны скомпилированная библиотека и файл весов в формате GGUF.

            Переключение между ними — тапом по переключателю Micro / Pro в верхней панели.
        """.trimIndent()
    ),
    FaqEntry(
        id = "micro",
        title = "Lumy Micro: как она устроена",
        body = """
            Micro — это decoder-only трансформер:
            • dModel = 128 (размер эмбеддинга)
            • 4 головы внимания (multi-head self-attention)
            • 2 блока (слоя)
            • dFF = 512 (скрытый слой в MLP)
            • maxSeq = 128 токенов
            • словарь (vocab) — символьный, порядка 60–90 знаков

            Обучается предсказывать следующий символ по предыдущим. Она не «понимает» смысл текста — она выучивает статистические закономерности символов. Чем дольше учится, тем связнее получаются ответы.

            На чистом Kotlin/JVM без NDK — работает медленно, но честно.
        """.trimIndent()
    ),
    FaqEntry(
        id = "pro",
        title = "Lumy Pro: когда будет",
        body = """
            Pro — большой апгрейд, но требует двух вещей:

            1. Скомпилированную библиотеку llama.cpp под arm64-v8a — её придётся собирать в Termux с NDK (~30 минут в первый раз). Приложение ждёт .so файл, загружаемый через System.loadLibrary("lumy_llama").

            2. Файл весов в формате GGUF — например Qwen2.5-0.5B-Instruct после квантования Q4_K_M, размером ~350 МБ. Готовится в Google Colab через LoRA-дообучение на русских диалогах.

            Пока ничего из этого не собрано. При выборе Pro приложение честно об этом сообщает. Никаких фейковых ответов — только статус.
        """.trimIndent()
    ),
    FaqEntry(
        id = "train",
        title = "Как обучается Micro",
        body = """
            Обучение запускается кнопкой в панели обучения (иконка с ползунками в верхней панели).

            Что происходит:
            • корпус разбивается на символьные токены;
            • случайное окно длиной seqLen берётся из корпуса;
            • модель делает forward, считает loss (кросс-энтропию), делает backward;
            • Adam обновляет веса, градиенты клиппятся по L2-норме;
            • следующий шаг.

            Скорость на Helio G85 — примерно 2–3 шага в секунду. За час ~7000 шагов. Первые осмысленные результаты появляются после 5000–20000 шагов, в зависимости от размера корпуса.

            Loss — мера ошибки. Падает — учится. Начинается с ~ln(vocab) ≈ 4.1, к хорошему состоянию уходит к 1.5–2.0.
        """.trimIndent()
    ),
    FaqEntry(
        id = "foreground",
        title = "Неубиваемое обучение",
        body = """
            Обычная фоновая работа в Android убивается системой через несколько минут. Чтобы обучение не прерывалось, используется Foreground Service + PARTIAL_WAKE_LOCK.

            Что это даёт:
            • Android показывает уведомление «Lumy обучается» с актуальным step и loss;
            • в шторке есть кнопка «Стоп»;
            • процесс защищён от остановки, пока горит уведомление;
            • WakeLock держит CPU активным, даже когда экран погашен.

            Ограничение: WakeLock автоматически отпускается через 6 часов. Это страховка от разряда в ноль.

            Тумблер «Неубиваемое обучение» включает/выключает всю эту цепочку. Без него обучение остановится, как только вы свернёте приложение.
        """.trimIndent()
    ),
    FaqEntry(
        id = "gen",
        title = "Настройки генерации",
        body = """
            Temperature (0.1–2.0) — «креативность». Низкая = предсказуемо и скучно, высокая = разнообразно, но рискованно бессвязно. Комфортный старт — 0.7–0.9.

            Top-K (1–50) — на каждом шаге модель рассматривает только K самых вероятных следующих символов. Меньше — предсказуемее, больше — разнообразнее. Стандарт — 20.

            Max Tokens (16–256) — максимальная длина ответа в токенах (символах). Чем больше, тем дольше генерация.

            Repetition Penalty (1.0–2.0) — штраф за повторы символов, встречавшихся в последних 24 токенах. 1.0 = без штрафа, 1.1–1.2 — заметно борется с «заиканием».
        """.trimIndent()
    ),
    FaqEntry(
        id = "trainopts",
        title = "Настройки обучения",
        body = """
            Learning Rate (1e-5 … 1e-3) — шаг обучения. Малый = медленно и точно, большой = быстро, но может расходиться. Разумный диапазон 1e-4 … 5e-4.

            Weight Decay (0 … 0.1) — регуляризация. Мешает весам расти слишком сильно. 0.01 — хорошая база.

            Grad Clip (0.1 … 5) — максимум L2-нормы градиентов. Защищает от «взрыва» при плохом окне. 1.0 — стандарт.

            Seq Len (32 … 128) — длина обучающего окна. Больше = больше контекста за шаг, но каждый шаг дороже.

            Save Every (50 … 2000) — через сколько шагов сохранять чекпойнт. Также работает автосейв каждые 30 секунд.

            D_Model / N_Heads / N_Layers — архитектура Micro. Изменения применятся при следующем запуске обучения. N_Heads должен делить D_Model нацело.
        """.trimIndent()
    ),
    FaqEntry(
        id = "corpus",
        title = "Корпус: что и куда класть",
        body = """
            Корпус — текст, на котором учится модель. Чем больше и разнообразнее, тем лучше.

            Два источника:
            1. Встроенный (assets/corpus/*.txt) — сказки, пословицы. Всегда на месте.
            2. Внешний — папка «Lumy models/Corpus/» рядом с моделями. Складывай туда любые .txt в UTF-8.

            Что подходит:
            • статьи Википедии (экспорт через «Скачать как PDF/TXT» или скрипт)
            • книги, повести, рассказы (только public domain!)
            • переписка, дневники, свои тексты
            • техническая документация, кулинарные рецепты, что угодно на русском

            Что НЕ подходит:
            • тексты с защищённым авторским правом
            • слишком короткие файлы (меньше 100 символов)
            • файлы с эмодзи (модель будет учиться генерировать мусор)

            Формат: чистый текст, UTF-8, любые .txt. Размер каждого файла до ~5 МБ.
        """.trimIndent()
    ),
    FaqEntry(
        id = "checkpoints",
        title = "Чекпойнты и логи",
        body = """
            Чекпойнт — состояние модели, сохранённое на диск. Состоит из трёх файлов в папке «Lumy models/LLM/»:

            • lumy0.1_429k.bin — веса модели (~1.6 МБ)
            • lumy0.1_429k.vocab — словарь символов (~70 байт)
            • lumy0.1_429k.log.txt — текстовый лог обучения

            Имя кодирует версию и число параметров: lumy{версия}_{параметры}.bin

            Когда сохраняется:
            • каждый saveEvery шагов (по настройке)
            • каждые 30 секунд по таймеру
            • по кнопке «Сохранить»
            • при остановке обучения
            • при ошибке или закрытии приложения

            Лог содержит: header с конфигом, строки STEP/LOSS/GRAD/RATE каждые 10 шагов, события автосейва, footer с итогом. Файл ротируется при достижении 5 МБ.
        """.trimIndent()
    ),
    FaqEntry(
        id = "perm",
        title = "Разрешения",
        body = """
            При первом запуске Lumy просит разрешение на доступ ко всем файлам (MANAGE_EXTERNAL_STORAGE). Это нужно, чтобы писать чекпойнты в /storage/emulated/0/Projects/Lumy models/ — общую папку, доступную файловым менеджерам и Termux.

            Если разрешение не выдано, приложение не падает. Оно сохраняет всё в служебную папку Android/data/com.lumy/files/Lumy models/. Эта папка работает без разрешений, но её не видно из обычного файлового менеджера — только через кабель или ADB.

            Как выдать вручную:
            Настройки → Приложения → Lumy → Разрешения → Файлы и медиа → Разрешить управление всеми файлами.

            На HyperOS (POCO, Xiaomi) путь может немного отличаться: Настройки → Приложения → Lumy → Доступ к файлам → Разрешить доступ ко всем файлам.

            Пока разрешение не выдано, в чате висит оранжевая плашка — тап по ней открывает нужный экран.
        """.trimIndent()
    ),
    FaqEntry(
        id = "troubles",
        title = "Возможные проблемы",
        body = """
            «Micro не загружена». Значит нет чекпойнта или рядом с .bin нет .vocab. Запусти обучение заново — теперь vocab сохраняется автоматически.

            «Corpus слишком короткий». Корпус меньше, чем seqLen + 2 токенов. Либо уменьши seqLen в настройках, либо добавь тексты в папку Corpus.

            Ошибка сохранения (save error). Скорее всего нет доступа к /Projects/. Дай разрешение на файлы или открой плашку в чате.

            Loss не падает. Либо обучение идёт, но медленно — подожди 2000–5000 шагов. Либо learning rate слишком большой — уменьши в 2 раза.

            Ответ получается мусорный. Это нормально до 5000+ шагов. Обучись подольше или увеличь корпус.

            Обучение останавливается при сворачивании. Включи тумблер «Неубиваемое обучение» и разреши уведомления (Android 13+).

            Телефон греется. Это ожидаемо при загрузке всех ядер. WakeLock греет сильнее — если не нужно, выключай тумблер.
        """.trimIndent()
    )
)

@Composable
fun FaqScreen(onClose: () -> Unit) {
    var expanded by remember { mutableStateOf(setOf<String>()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LumyColors.Bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LumyColors.AccentGradient),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LumyIcons.Book,
                    contentDescription = null,
                    tint = LumyColors.Bg,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Справка",
                    color = LumyColors.Text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "как всё работает · FAQ",
                    color = LumyColors.Dim,
                    fontSize = 11.sp
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LumyColors.Panel)
                    .border(1.dp, LumyColors.Line, RoundedCornerShape(10.dp))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LumyIcons.Close,
                    contentDescription = "Close",
                    tint = LumyColors.Text,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        FAQ.forEachIndexed { idx, entry ->
            FaqItem(
                entry = entry,
                expanded = entry.id in expanded,
                onToggle = {
                    expanded = if (entry.id in expanded) expanded - entry.id
                    else expanded + entry.id
                }
            )
            if (idx < FAQ.size - 1) Spacer(Modifier.height(6.dp))
        }

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun FaqItem(
    entry: FaqEntry,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(LumyColors.Panel)
            .border(1.dp, LumyColors.Line, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggle() }
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                entry.title,
                color = LumyColors.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            AnimatedChevron(expanded = expanded)
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(LumyColors.Line)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = entry.body,
                    color = LumyColors.Dim,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontFamily = FontFamily.Default
                )
            }
        }
    }
}