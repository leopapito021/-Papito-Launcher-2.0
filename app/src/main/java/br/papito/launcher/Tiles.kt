package br.papito.launcher

/**
 * Um ícone da tela inicial.
 * [packages]: apps conhecidos, na ordem de preferência.
 * [keywords]: pedaços de nome ou pacote para achar o app nas centrais chinesas, que mudam de modelo para modelo.
 * [voiceNames]: como o ícone pode ser chamado por voz ("abre o rádio").
 * Se nada for encontrado, o launcher pergunta qual app usar (e você pode trocar segurando o ícone).
 */
data class Tile(
    val key: String,
    val label: String,
    val icon: Int,
    val packages: List<String>,
    val keywords: List<String>,
    val voiceNames: List<String>,
    /** Apps que NUNCA devem abrir neste ícone (ex.: entrada AV, que mostra "sem sinal"). */
    val avoid: List<String> = emptyList()
)

object Tiles {
    val all = listOf(
        Tile(
            "radio", "Rádio", R.drawable.ic_radio,
            listOf("com.syu.radio", "com.android.fmradio", "com.caf.fmradio", "com.microntek.radio", "com.ts.radio"),
            listOf("radio", "fmradio"),
            listOf("radio", "fm", "o radio")
        ),
        Tile(
            "musica", "Música", R.drawable.ic_musica,
            listOf("com.spotify.music", "com.google.android.apps.youtube.music", "deezer.android.app", "com.syu.music", "com.android.music"),
            listOf("spotify", "music", "musica"),
            listOf("musica", "musicas", "player")
        ),
        Tile(
            "telefone", "Telefone", R.drawable.ic_telefone,
            listOf("com.syu.bt", "com.syu.btphone", "com.microntek.bluetooth"),
            listOf("bluetooth", "btphone", "telefone", "dialer", "discador"),
            listOf("telefone", "bluetooth", "discador", "celular", "ligacao", "ligacoes")
        ),
        Tile(
            "gps", "GPS", R.drawable.ic_gps,
            listOf("com.waze", "com.google.android.apps.maps"),
            listOf("waze", "maps", "mapas", "navi", "gps"),
            listOf("gps", "mapa", "mapas", "navegador", "navegacao")
        ),
        Tile(
            "espelhamento", "Espelhamento", R.drawable.ic_espelhamento,
            listOf("com.zjinnova.zlink", "com.autokit.autokit", "com.suding.carlink", "net.easyconn", "com.syu.carlink", "com.carlinkit.carlink"),
            listOf("zlink", "carplay", "car play", "android auto", "carlink", "car link", "autokit", "tlink", "easyconn", "phonelink", "smartlink", "espelh", "mirror"),
            listOf("espelhamento", "carplay", "car play", "android auto", "espelhar", "espelho"),
            avoid = listOf("av", "avin", "av in", "aux", "auxin", "aux in", "camera", "avm", "dvr", "tv", "reverse", "video in", "entrada")
        ),
        Tile(
            "videos", "Vídeos", R.drawable.ic_videos,
            listOf("com.google.android.youtube", "com.syu.video"),
            listOf("youtube", "video"),
            listOf("video", "videos", "youtube")
        ),
        Tile(
            "tv", "TV ao vivo", R.drawable.ic_tv,
            emptyList(),
            emptyList(),
            listOf("tv", "televisao", "tv ao vivo", "iptv", "canais", "a tv")
        ),
        Tile(
            "config", "Configurações", R.drawable.ic_config,
            listOf("com.syu.settings", "com.android.settings"),
            listOf("settings", "configura", "ajustes"),
            listOf("configuracoes", "configuracao", "ajustes", "configurar")
        )
    )

    fun get(key: String): Tile = all.first { it.key == key }
}
