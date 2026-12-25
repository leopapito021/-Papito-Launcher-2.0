package br.papito.launcher

import java.text.Normalizer
import java.util.Locale

object Text {
    val PT: Locale = Locale("pt", "BR")

    /** Minúsculas, sem acento e sem pontuação: "Põe o Rádio!" -> "poe o radio" */
    fun norm(s: String): String {
        val n = Normalizer.normalize(s.lowercase(PT), Normalizer.Form.NFD)
        return n.replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** Semelhança de 0 a 1 entre dois textos (distância de Levenshtein). */
    fun similarity(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]
            d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(
                    d[j] + 1,
                    d[j - 1] + 1,
                    prev + if (a[i - 1] == b[j - 1]) 0 else 1
                )
                prev = tmp
            }
        }
        return 1.0 - d[b.length].toDouble() / maxOf(a.length, b.length)
    }
}

/**
 * Uma frase falada, palavra por palavra, em duas versões:
 * [lite] mantém os acentos (para mostrar e falar), [norm] serve para comparar.
 */
class Phrase private constructor(val lite: List<String>, val norm: List<String>) {

    val text: String get() = norm.joinToString(" ")
    val liteText: String get() = lite.joinToString(" ")
    val size: Int get() = norm.size

    fun isEmpty() = norm.isEmpty()

    fun drop(n: Int) = Phrase(lite.drop(n), norm.drop(n))

    fun dropLast(n: Int) = Phrase(lite.dropLast(n), norm.dropLast(n))

    private fun words(s: String) = Text.norm(s).split(" ").filter { it.isNotEmpty() }

    fun startsWith(prefix: String): Boolean {
        val p = words(prefix)
        return p.isNotEmpty() && norm.size >= p.size && norm.subList(0, p.size) == p
    }

    fun endsWith(suffix: String): Boolean {
        val s = words(suffix)
        return s.isNotEmpty() && norm.size >= s.size && norm.takeLast(s.size) == s
    }

    /** Se a frase começa com um dos prefixos (o mais longo vence), devolve o resto. */
    fun after(prefixes: List<String>): Phrase? {
        for (p in prefixes.sortedByDescending { words(it).size }) {
            if (startsWith(p)) return drop(words(p).size)
        }
        return null
    }

    /** Remove palavras do começo enquanto estiverem no conjunto (artigos etc.). */
    fun stripLeading(set: Set<String>): Phrase {
        var r = this
        while (!r.isEmpty() && r.norm[0] in set) r = r.drop(1)
        return r
    }

    /** Se terminar com um dos sufixos, devolve (frase sem o sufixo, valor). */
    fun <T> cutSuffix(options: List<Pair<String, T>>): Pair<Phrase, T>? {
        for ((suf, value) in options.sortedByDescending { words(it.first).size }) {
            if (endsWith(suf)) return dropLast(words(suf).size) to value
        }
        return null
    }

    companion object {
        fun of(raw: String): Phrase {
            val lite = raw.lowercase(Text.PT)
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .trim()
                .split(" ")
                .filter { it.isNotEmpty() && Text.norm(it).isNotEmpty() }
            return Phrase(lite, lite.map { Text.norm(it) })
        }
    }
}
