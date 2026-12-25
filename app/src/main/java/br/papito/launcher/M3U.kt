package br.papito.launcher

/** Um canal da lista IPTV. */
data class Channel(
    val name: String,
    val url: String,
    val logo: String?,
    val group: String?,
    val headers: Map<String, String>
) {
    /** Nome normalizado para busca ("Globo SP HD" -> "globo sp hd"). */
    val key: String = Text.norm(name)
    val groupKey: String = Text.norm(group ?: "")
}

/** Lê listas no formato M3U / M3U8 (#EXTM3U + #EXTINF). */
object M3U {

    private val attr = Regex("([\\w-]+)=\"([^\"]*)\"")

    fun parse(text: String): List<Channel> {
        val out = ArrayList<Channel>()
        var name: String? = null
        var logo: String? = null
        var group: String? = null
        val extra = HashMap<String, String>()

        for (raw in text.lineSequence()) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                    group = attrs["group-title"]?.takeIf { it.isNotBlank() }
                    // O nome vem depois da vírgula que fica depois do último atributo entre aspas
                    val lastQuote = line.lastIndexOf('"')
                    val comma = line.indexOf(',', if (lastQuote >= 0) lastQuote else 0)
                    val n = if (comma >= 0) line.substring(comma + 1).trim() else ""
                    name = n.ifEmpty { attrs["tvg-name"]?.takeIf { it.isNotBlank() } ?: "Canal" }
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(":")
                    when {
                        opt.startsWith("http-user-agent=", true) -> extra["User-Agent"] = opt.substringAfter("=")
                        opt.startsWith("http-referrer=", true) -> extra["Referer"] = opt.substringAfter("=")
                        opt.startsWith("http-origin=", true) -> extra["Origin"] = opt.substringAfter("=")
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    var url = line
                    val headers = HashMap(extra)
                    // Formato "url|User-Agent=xxx&Referer=yyy"
                    if (url.contains("|")) {
                        val parts = url.split("|", limit = 2)
                        url = parts[0]
                        parts[1].split("&").forEach { kv ->
                            val i = kv.indexOf('=')
                            if (i > 0) headers[kv.substring(0, i).trim()] = kv.substring(i + 1).trim()
                        }
                    }
                    if (url.startsWith("http", true) || url.startsWith("rtmp", true) || url.startsWith("rtsp", true)) {
                        out.add(Channel(name ?: "Canal ${out.size + 1}", url, logo, group, headers))
                    }
                    name = null
                    logo = null
                    group = null
                    extra.clear()
                }
            }
        }
        return out
    }

    /** Acha o canal mais parecido com o nome falado. */
    fun find(list: List<Channel>, query: String): Channel? {
        val q = Text.norm(query)
        if (q.isEmpty()) return null
        list.firstOrNull { it.key == q }?.let { return it }
        list.firstOrNull { it.key.startsWith("$q ") || it.key.startsWith(q) }?.let { return it }
        list.firstOrNull { it.key.contains(q) }?.let { return it }
        val best = list.map { it to Text.similarity(it.key, q) }.maxByOrNull { it.second }
        return if (best != null && best.second >= 0.6) best.first else null
    }
}
