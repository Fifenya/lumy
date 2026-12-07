package com.lumy.nn

import java.io.File

/**
 * Char-level токенизатор.
 * Каждый символ корпуса получает свой id.
 * Плюс три служебных токена:
 *   0 — BOS (begin of sequence)
 *   1 — EOS (end of sequence)
 *   2 — UNK (неизвестный символ)
 */
class Tokenizer private constructor(
    val chars: List<Char>,
    private val charToId: Map<Char, Int>,
    private val idToChar: Map<Int, Char>,
    val bosId: Int = 0,
    val eosId: Int = 1,
    val unkId: Int = 2
) {
    val vocabSize: Int get() = chars.size

    /** Кодирует с BOS/EOS обёрткой — то, что скормим модели. */
    fun encode(text: String): IntArray {
        val ids = ArrayList<Int>(text.length + 2)
        ids.add(bosId)
        for (c in text) ids.add(charToId[c] ?: unkId)
        ids.add(eosId)
        return ids.toIntArray()
    }

    /** Без BOS/EOS — пригодится для непрерывного контекста. */
    fun encodeRaw(text: String): IntArray {
        val ids = ArrayList<Int>(text.length)
        for (c in text) ids.add(charToId[c] ?: unkId)
        return ids.toIntArray()
    }

    /** Обратно в текст. Спецтокены молча пропускаются. */
    fun decode(ids: IntArray): String {
        val sb = StringBuilder(ids.size)
        for (id in ids) {
            if (id == bosId || id == eosId) continue
            idToChar[id]?.let { sb.append(it) }
        }
        return sb.toString()
    }

    /** Сохраняет словарь в файл (порядок символов, без BOS/EOS/UNK — они всегда первые). */
    fun saveTo(file: File) {
        file.writeText(chars.drop(3).joinToString(""))
    }

    companion object {
        private const val BOS_CHAR = '\u0001'
        private const val EOS_CHAR = '\u0002'
        private const val UNK_CHAR = '\u0003'

        fun build(text: String): Tokenizer {
            val distinct = text.toSet()
                .filter { it != BOS_CHAR && it != EOS_CHAR && it != UNK_CHAR }
                .sorted()

            val chars = ArrayList<Char>(distinct.size + 3)
            chars.add(BOS_CHAR)
            chars.add(EOS_CHAR)
            chars.add(UNK_CHAR)
            chars.addAll(distinct)
            return fromList(chars)
        }

        fun loadFrom(file: File): Tokenizer {
            val body = file.readText().filter { it != BOS_CHAR && it != EOS_CHAR && it != UNK_CHAR }
            val chars = ArrayList<Char>(body.length + 3)
            chars.add(BOS_CHAR)
            chars.add(EOS_CHAR)
            chars.add(UNK_CHAR)
            for (c in body) if (c !in chars) chars.add(c)
            return fromList(chars)
        }

        private fun fromList(chars: List<Char>): Tokenizer {
            val c2i = HashMap<Char, Int>(chars.size)
            val i2c = HashMap<Int, Char>(chars.size)
            chars.forEachIndexed { idx, c ->
                c2i[c] = idx
                i2c[idx] = c
            }
            return Tokenizer(chars, c2i, i2c, bosId = 0, eosId = 1, unkId = 2)
        }
    }
}