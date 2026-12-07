package com.lumy.service

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class DeviceSnapshot(
    /** CPU самого процесса Lumy. 100% = одно ядро занято полностью (как в top). */
    val cpuPercent: Float = 0f,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val ramProcMb: Long = 0L,
    val batteryLevel: Int = -1,
    val batteryTempC: Float = 0f,
    val charging: Boolean = false,
    val cores: Int = Runtime.getRuntime().availableProcessors(),
    val threads: Int = 0
)

/**
 * Монитор ресурсов.
 *  - CPU — из /proc/self/stat (utime + stime), только наш процесс.
 *  - RAM — системная из ActivityManager + приватная из Debug.
 *  - Батарея — sticky-бродкаст ACTION_BATTERY_CHANGED.
 */
object DeviceMonitor {

    private val _state = MutableStateFlow(DeviceSnapshot())
    val state: StateFlow<DeviceSnapshot> = _state.asStateFlow()

    @Volatile private var started = false
    private var receiver: BroadcastReceiver? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private const val CLK_TCK = 100L // Linux USER_HZ, на Android = 100
    private const val PAGES_TO_KB = 4L // страница 4 КБ

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext

        // ─── Батарея ───────────────────────────────────────
        receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                val intent = i ?: return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL
                val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
                _state.value = _state.value.copy(
                    batteryLevel = pct,
                    batteryTempC = tempTenths / 10f,
                    charging = charging
                )
            }
        }
        try {
            app.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
        }

        // ─── CPU/RAM ───────────────────────────────────────
        scope.launch {
            var prevCpuTicks = readProcCpuTicks()
            var prevWallMs = System.currentTimeMillis()

            while (true) {
                delay(2000)

                val nowTicks = readProcCpuTicks()
                val nowWallMs = System.currentTimeMillis()
                val dTicks = nowTicks - prevCpuTicks
                val dWallMs = nowWallMs - prevWallMs

                // CPU% относительно одного ядра: ticks / (wall * CLK_TCK) * 100
                val cpu = if (dWallMs > 0 && dTicks >= 0) {
                    (dTicks.toFloat() * 100_000f / (dWallMs * CLK_TCK)).coerceIn(0f, 100f * Runtime.getRuntime().availableProcessors())
                } else 0f

                prevCpuTicks = nowTicks
                prevWallMs = nowWallMs

                val (sysUsed, sysTotal) = readSysRam(app)
                val procMb = readProcRamMb()
                val threads = readProcThreads()

                _state.value = _state.value.copy(
                    cpuPercent = cpu,
                    ramUsedMb = sysUsed,
                    ramTotalMb = sysTotal,
                    ramProcMb = procMb,
                    threads = threads
                )
            }
        }
    }

    /** utime + stime нашего процесса (в тиках). */
    private fun readProcCpuTicks(): Long {
        return try {
            val line = File("/proc/self/stat").readText()
            // Формат: pid (comm) state ppid ... — comm может содержать пробелы и скобки,
            // поэтому берём всё после последней ')'.
            val close = line.lastIndexOf(')')
            if (close < 0) return 0L
            val tail = line.substring(close + 2).trim().split(Regex("\\s+"))
            // После comm state — это [0]=state. utime = [11], stime = [12].
            val utime = tail.getOrNull(11)?.toLongOrNull() ?: 0L
            val stime = tail.getOrNull(12)?.toLongOrNull() ?: 0L
            utime + stime
        } catch (_: Exception) {
            0L
        }
    }

    /** RSS нашего процесса в MB из /proc/self/statm. */
    private fun readProcRamMb(): Long {
        return try {
            val parts = File("/proc/self/statm").readText().trim().split(Regex("\\s+"))
            val rssPages = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            // страницы → KB → MB
            (rssPages * PAGES_TO_KB) / 1024L
        } catch (_: Exception) {
            0L
        }
    }

    private fun readProcThreads(): Int {
        return try {
            File("/proc/self/status").useLines { lines ->
                val line = lines.firstOrNull { it.startsWith("Threads:") } ?: return 0
                line.substringAfter("Threads:").trim().toIntOrNull() ?: 0
            }
        } catch (_: Exception) {
            0
        }
    }

    private fun readSysRam(context: Context): Pair<Long, Long> {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val totalMb = mi.totalMem / (1024L * 1024L)
            val usedMb = totalMb - mi.availMem / (1024L * 1024L)
            usedMb to totalMb
        } catch (_: Exception) {
            0L to 0L
        }
    }
}