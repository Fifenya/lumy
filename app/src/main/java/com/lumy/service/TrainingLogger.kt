package com.lumy.service

import android.util.Log
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TrainingLogger(private val file: File) {

    private val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val dfFile = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
    private var writer: BufferedWriter? = null

    fun open() {
        if (writer != null) return
        runCatching {
            if (!file.parentFile.exists()) file.parentFile?.mkdirs()
            rotateIfNeeded()
            writer = BufferedWriter(FileWriter(file, true))
        }.onFailure { Log.e(TAG, "logger open failed", it) }
    }

    fun header(modelLine: String, trainLine: String, corpusLine: String, saveDir: String) {
        writeRaw("")
        writeRaw("=== Lumy Training Log ===")
        writeRaw("Started: ${df.format(Date())}")
        writeRaw(modelLine)
        writeRaw(trainLine)
        writeRaw(corpusLine)
        writeRaw("Save dir: $saveDir")
        writeRaw("=========================")
    }

    fun step(step: Long, loss: Float, gradNorm: Float, rate: Float, lr: Float) {
        writeRaw(
            "[${df.format(Date())}] STEP $step LOSS ${"%.4f".format(loss)} " +
                "GRAD ${"%.3f".format(gradNorm)} RATE ${"%.2f".format(rate)} " +
                "LR ${"%.2E".format(lr)}"
        )
    }

    fun event(msg: String) {
        writeRaw("[${df.format(Date())}] EVENT $msg")
    }

    fun footer(step: Long, bestLoss: Float) {
        writeRaw("=== Stopped: ${df.format(Date())} · step $step · best loss ${"%.4f".format(bestLoss)} ===")
        flush()
    }

    fun close() {
        runCatching { writer?.flush(); writer?.close() }
        writer = null
    }

    private fun writeRaw(line: String) {
        val w = writer ?: return
        runCatching {
            w.write(line)
            w.newLine()
            w.flush()
        }.onFailure { Log.e(TAG, "write failed", it) }
    }

    private fun flush() {
        runCatching { writer?.flush() }
    }

    private fun rotateIfNeeded() {
        if (file.exists() && file.length() > 5L * 1024 * 1024) {
            val stamp = dfFile.format(Date(file.lastModified()))
            val rotated = File(file.parentFile, "${file.nameWithoutExtension}.$stamp.log.txt")
            runCatching { file.renameTo(rotated) }
        }
    }

    companion object {
        private const val TAG = "LumyLog"
    }
}