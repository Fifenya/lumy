package com.lumy.brain

import com.lumy.data.ExtraSettings
import com.lumy.nn.InferenceEngine
import com.lumy.nn.LumyMicro
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Контейнер .lumy — «Название_ПараметрыПараметров.lumy», например Lumy_1.5M.lumy.
 *
 *   "LUMY" | версия (1 байт) | [заголовок JSON][веса][словарь][память] | HMAC-SHA256 (32 байта)
 *
 * Каждый блок: int длина + байты. Подпись считается по всему, что перед ней,
 * и проверяется ДО чтения содержимого: изменённый или чужой файл не откроется.
 *
 * Честно про защиту: ключ подписи зашит в приложение. От случайной порчи,
 * подмены и чужих файлов это защищает; от человека, который разберёт APK, — нет.
 * Это подпись, а не шифрование: содержимое файла не засекречено.
 * Ключи API проектов в файл не попадают.
 */
object LumyFile {

    const val EXT = "lumy"
    private val MAGIC = byteArrayOf(0x4C, 0x55, 0x4D, 0x59) // "LUMY"
    private const val VERSION = 1
    private const val SIG_LEN = 32

    private fun secret(): ByteArray = ("Lumy" + "-sign@" + "v1" + "·7f3a9c" + 0x2A).toByteArray(Charsets.UTF_8)

    private fun newMac(): Mac = Mac.getInstance("HmacSHA256").also { it.init(SecretKeySpec(secret(), "HmacSHA256")) }

    fun sanitize(name: String): String =
        name.replace(Regex("[^\\p{L}\\p{N}_-]"), "").take(32).ifBlank { "Lumy" }

    fun paramsLabel(n: Int): String = when {
        n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000f).replace(".0M", "M")
        n >= 1_000 -> "${n / 1_000}k"
        else -> "$n"
    }

    /** [Название]_[количество параметров].lumy */
    fun fileName(name: String, params: Int): String = "${sanitize(name)}_${paramsLabel(params)}.$EXT"

    private class MacOut(val out: OutputStream, val mac: Mac) : OutputStream() {
        override fun write(b: Int) { out.write(b); mac.update(b.toByte()) }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); mac.update(b, off, len) }
        override fun flush() = out.flush()
    }

    /** Пишет загруженную модель + память. Вернёт имя файла по формату. */
    fun write(out: OutputStream, name: String, cacheDir: File): String {
        val (model, tk) = InferenceEngine.parts() ?: error("модель не загружена")
        val tmp = File(cacheDir, "lumy_export.bin")
        model.saveTo(tmp)
        val weights = tmp.readBytes()
        tmp.delete()

        val params = model.paramCount()
        val vocab = tk.chars.drop(3).joinToString("").toByteArray(Charsets.UTF_8)
        val memory = MemoryStore.exportJson().toByteArray(Charsets.UTF_8)
        val header = JSONObject()
            .put("name", sanitize(name)).put("params", params).put("vocab", tk.vocabSize)
            .put("steps", model.trainedSteps).put("created", System.currentTimeMillis())
            .toString().toByteArray(Charsets.UTF_8)

        val mac = newMac()
        val buffered = BufferedOutputStream(out)
        val dos = DataOutputStream(MacOut(buffered, mac))
        dos.write(MAGIC)
        dos.writeByte(VERSION)
        for (b in listOf(header, weights, vocab, memory)) {
            dos.writeInt(b.size)
            dos.write(b)
        }
        dos.flush()
        buffered.write(mac.doFinal())
        buffered.flush()
        return fileName(name, params)
    }

    /**
     * Проверяет подпись и разбирает файл: веса и словарь пишет в [binOut]/[vocabOut],
     * память заменяет. Возвращает строку для показа пользователю.
     */
    fun read(bytes: ByteArray, binOut: File, vocabOut: File): String {
        require(bytes.size > MAGIC.size + 1 + SIG_LEN) { "файл слишком короткий" }
        require(bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) { "это не файл .lumy" }

        val mac = newMac()
        mac.update(bytes, 0, bytes.size - SIG_LEN)
        val sig = bytes.copyOfRange(bytes.size - SIG_LEN, bytes.size)
        require(MessageDigest.isEqual(mac.doFinal(), sig)) { "подпись не совпала: файл изменён или создан не Lumy" }

        val ins = DataInputStream(ByteArrayInputStream(bytes, 0, bytes.size - SIG_LEN))
        ins.skipBytes(MAGIC.size)
        require(ins.readUnsignedByte() <= VERSION) { "файл от более новой версии Lumy" }
        fun blob(): ByteArray {
            val n = ins.readInt()
            require(n in 0..bytes.size) { "битый блок" }
            return ByteArray(n).also { ins.readFully(it) }
        }
        val header = JSONObject(String(blob(), Charsets.UTF_8))
        val weights = blob()
        val vocab = blob()
        val memory = blob()

        binOut.parentFile?.mkdirs()
        val tmp = File(binOut.parentFile, binOut.name + ".import")
        tmp.writeBytes(weights)
        val probe = try {
            LumyMicro.loadFrom(tmp)
        } catch (e: Throwable) {
            tmp.delete()
            throw IllegalStateException("веса повреждены: ${e.message}")
        }
        val params = probe.paramCount()
        require(params == header.optInt("params", params)) { "число параметров не совпало с заголовком" }

        vocabOut.writeText(String(vocab, Charsets.UTF_8))
        if (binOut.exists()) binOut.delete()
        check(tmp.renameTo(binOut)) { "не удалось записать модель" }
        MemoryStore.importJson(String(memory, Charsets.UTF_8))

        val name = sanitize(header.optString("name", "Lumy"))
        ExtraSettings.update { it.copy(modelName = name) }
        return fileName(name, params)
    }
}
