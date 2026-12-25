package br.papito.launcher

import java.text.SimpleDateFormat
import java.util.Calendar

/**
 * Entende o que foi falado e executa.
 * Exemplos: "abre o Waze", "toca Legião Urbana no Spotify", "pausa", "próxima",
 * "aumenta o volume", "me leva pra casa", "liga o rádio", "que horas são".
 */
class CommandParser(private val main: MainActivity, private val apps: AppRepo) {

    data class Reply(val say: String, val ok: Boolean = true)

    private val wakeWords = listOf("ei papito", "e ai papito", "ok papito", "oi papito", "fala papito", "papito")
    private val articles = setOf("o", "a", "os", "as", "um", "uma", "no", "na", "do", "da", "pro", "pra", "app", "aplicativo")

    fun handle(raw: String): Reply {
        var p = Phrase.of(raw)
        p.after(wakeWords)?.let { rest ->
            if (rest.isEmpty()) return Reply(greeting() + " O que vai ser?")
            p = rest
        }
        if (p.isEmpty()) return Reply("Fala, Papito! O que vai ser?")

        return media(p)
            ?: volume(p)
            ?: call(p)
            ?: navigate(p)
            ?: tv(p)
            ?: play(p)
            ?: open(p)
            ?: info(p)
            ?: openAnything(p)
            ?: Reply("Não entendi “$raw”. Tenta: abre o Waze, toca Legião Urbana ou me leva pra casa.", false)
    }

    // ---------- música: pausa, próxima, anterior, continuar ----------
    private val pauseWords = setOf(
        "pausa", "pausar", "pause", "pare", "para", "parar", "para a musica", "pausa a musica",
        "parar a musica", "pausar a musica", "para musica", "pausa musica", "para o som", "pausa o som"
    )
    private val nextWords = setOf(
        "proxima", "proxima musica", "pula", "pular", "pula essa", "pular musica", "pula a musica",
        "avanca", "avancar", "passa", "passa essa", "passa a musica", "proxima faixa", "vai pra proxima",
        "vai para a proxima", "vai para proxima", "outra", "outra musica", "troca a musica", "muda a musica"
    )
    private val prevWords = setOf(
        "anterior", "musica anterior", "volta", "voltar", "volta a musica", "voltar musica",
        "faixa anterior", "volta uma", "volta essa"
    )
    private val playWords = setOf(
        "continua", "continuar", "play", "despausa", "volta a tocar", "solta o som", "solta o som dj",
        "toca", "tocar", "continua a musica", "pode tocar", "manda ver"
    )

    private fun media(p: Phrase): Reply? {
        val t = p.text
        val m = main.media
        return when (t) {
            in pauseWords -> { m.pause(); Reply("Pausado.") }
            in nextWords -> { m.next(); Reply("Próxima!") }
            in prevWords -> { m.previous(); Reply("Voltando.") }
            in playWords -> { m.play(); Reply("Bora!") }
            else -> null
        }
    }

    // ---------- volume ----------
    private fun volume(p: Phrase): Reply? {
        val t = p.text
        val up = Regex("\\b(aument|sobe|subir|mais alto)").containsMatchIn(t)
        val down = Regex("\\b(abaix|diminu|baixa|baixar|mais baixo)").containsMatchIn(t)
        val talksVolume = t.contains("volume") || ((up || down) && Regex("\\bsom\\b").containsMatchIn(t))
        val mute = t == "mudo" || t.contains("silencio") || t.contains("tira o som") || t.contains("modo mudo")
        return when {
            mute -> { main.media.toggleMute(); Reply("") }
            talksVolume && up -> { main.media.volumeUp(); Reply("") }
            talksVolume && down -> { main.media.volumeDown(); Reply("") }
            else -> null
        }
    }

    // ---------- ligar para alguém ----------
    private fun call(p: Phrase): Reply? {
        val who = p.after(
            listOf(
                "ligar para", "liga para", "ligar pra", "liga pra", "ligue para", "ligue pra",
                "telefonar para", "telefona para", "telefona pra", "faz uma ligacao para", "faz uma ligacao pra"
            )
        ) ?: return null
        if (who.isEmpty()) return null
        main.openTile("telefone")
        return Reply("Abrindo o telefone pra você ligar pra ${who.liteText}.")
    }

    // ---------- GPS ----------
    private fun navigate(p: Phrase): Reply? {
        val rest = p.after(
            listOf(
                "navegar para", "navegar ate", "navega para", "navega pra", "navega ate",
                "me leva para", "me leva pra", "me leva pro", "me leva ate", "me leve para", "me leve pra", "me leve ate",
                "leva eu pra", "leva eu para", "ir para", "ir pra", "ir pro", "ir ate",
                "vamos para", "vamos pra", "vamos pro", "bora pra", "bora pro",
                "rota para", "rota pra", "rota ate", "traca rota para", "traca uma rota para",
                "como chegar em", "como chegar no", "como chegar na", "como chegar ao", "como chegar a",
                "como faco pra chegar em", "como faco pra chegar no", "como faco pra chegar na"
            )
        ) ?: return null
        val dest = rest.stripLeading(setOf("o", "a", "os", "as"))
        if (dest.isEmpty()) {
            main.openTile("gps")
            return Reply("Abrindo o GPS.")
        }
        return if (main.navigateTo(dest.liteText)) Reply("Bora pra ${dest.liteText}!")
        else Reply("Não achei um app de mapa instalado.", false)
    }

    // ---------- TV ao vivo ----------
    private val globoNames = setOf("globo", "rede globo", "tv globo", "globoplay", "globo ao vivo", "a globo")
    private val tvPrefixes = listOf(
        "assistir", "assiste", "quero ver", "quero assistir", "bota no canal", "coloca no canal", "coloque no canal",
        "poe no canal", "muda pro canal", "muda para o canal", "muda pra o canal", "troca pro canal", "troca para o canal",
        "sintoniza", "sintonizar", "vai pro canal", "liga no canal", "ver o canal", "ver canal", "canal"
    )

    private fun tv(p: Phrase): Reply? {
        val rest = p.after(tvPrefixes) ?: return null
        if (rest.text.contains("youtube") || rest.text.contains("video")) return null
        val ch = rest.stripLeading(setOf("o", "a", "no", "na", "canal", "da", "do", "de"))
        if (ch.isEmpty() || ch.text == "tv" || ch.text == "televisao") {
            main.openTv(null)
            return Reply("Abrindo a TV.")
        }
        if (ch.text in globoNames) {
            main.openGlobo()
            return Reply("Abrindo a Globo.")
        }
        main.openTv(ch.liteText)
        return Reply("Procurando ${ch.liteText}.")
    }

    // ---------- tocar música ----------
    private val playPrefixes = listOf(
        "tocar", "toca", "toque", "toca ai", "coloca", "coloque", "coloca ai", "bota", "bota ai", "bote",
        "poe", "poe ai", "escutar", "ouvir", "quero ouvir", "quero escutar", "reproduzir", "reproduz",
        "tocar a musica", "toca a musica", "play"
    )
    private val services = listOf(
        "no spotify" to "spotify", "do spotify" to "spotify", "pelo spotify" to "spotify",
        "no youtube music" to "ytmusic", "do youtube music" to "ytmusic", "no you tube music" to "ytmusic",
        "no youtube" to "youtube", "do youtube" to "youtube", "no you tube" to "youtube",
        "no deezer" to "deezer", "na deezer" to "deezer", "do deezer" to "deezer"
    )

    private fun play(p: Phrase): Reply? {
        var q = p.after(playPrefixes) ?: return null
        q = q.stripLeading(setOf("a", "o", "as", "os", "um", "uma", "uns", "umas", "ai", "musica", "musicas", "som", "do", "da", "de"))
        if (q.isEmpty()) {
            main.media.play()
            return Reply("Bora!")
        }
        if (q.norm.first() == "radio") {
            main.openTile("radio")
            return Reply("Ligando o rádio.")
        }
        var service: String? = null
        q.cutSuffix(services)?.let { (rest, s) ->
            q = rest
            service = s
        }
        if (q.isEmpty()) {
            // "abre o spotify" falado como "toca no spotify"
            val appName = when (service) {
                "spotify" -> "spotify"
                "ytmusic" -> "youtube music"
                "youtube" -> "youtube"
                "deezer" -> "deezer"
                else -> "musica"
            }
            return openTarget(appName)
        }
        val used = main.playSearch(q.liteText, service)
        return if (used != null) Reply("Tocando ${q.liteText} no $used.")
        else Reply("Não achei um app de música para tocar ${q.liteText}.", false)
    }

    // ---------- abrir apps ----------
    private val openPrefixes = listOf(
        "abrir", "abre", "abra", "abri", "abre ai", "iniciar", "inicia", "inicie", "executar", "executa",
        "entrar no", "entra no", "entrar na", "entra na", "liga o", "liga a", "ligar o", "ligar a",
        "mostrar", "mostra", "mostre", "vai no", "vai na", "ir no", "ir na"
    )

    private fun open(p: Phrase): Reply? {
        val target = p.after(openPrefixes)?.stripLeading(articles) ?: return null
        if (target.isEmpty()) return Reply("Abrir o quê?", false)
        return openTarget(target.liteText) ?: Reply("Não achei o app “${target.liteText}”.", false)
    }

    private fun openTarget(name: String): Reply? {
        val n = Text.norm(name)
        if (n in globoNames) {
            main.openGlobo()
            return Reply("Abrindo a Globo.")
        }
        Tiles.all.firstOrNull { tile -> n in tile.voiceNames }?.let { tile ->
            main.openTile(tile.key)
            return Reply("Abrindo ${tile.label.lowercase(Text.PT)}.")
        }
        apps.findByName(n)?.let { app ->
            return if (apps.launch(app.pkg)) Reply("Abrindo ${app.label}.")
            else Reply("Não consegui abrir ${app.label}.", false)
        }
        return null
    }

    /** Falou só o nome do app ("Waze", "Netflix")? Abre. */
    private fun openAnything(p: Phrase): Reply? {
        val target = p.stripLeading(articles)
        if (target.isEmpty() || target.size > 3) return null
        return openTarget(target.liteText)
    }

    // ---------- conversa ----------
    private val greetings = setOf("oi", "ola", "bom dia", "boa tarde", "boa noite", "e ai", "fala", "salve", "opa", "eae")

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val g = when (h) {
            in 5..11 -> "Bom dia"
            in 12..17 -> "Boa tarde"
            else -> "Boa noite"
        }
        return "$g, Papito!"
    }

    private fun info(p: Phrase): Reply? {
        val t = p.text
        val now = Calendar.getInstance()
        return when {
            t.contains("que horas") || t == "horas" || t == "hora" ->
                Reply(String.format(Text.PT, "Agora são %d e %02d.", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)))
            t.contains("que dia") || t.contains("data de hoje") ->
                Reply("Hoje é " + SimpleDateFormat("EEEE, d 'de' MMMM", Text.PT).format(now.time) + ".")
            t in greetings -> Reply(greeting() + " O que vai ser?")
            t.contains("ajuda") || t.contains("o que voce faz") || t.contains("o que voce sabe") ->
                Reply("Eu abro apps, toco música, ligo a TV, pauso, pulo, mexo no volume e te levo pra qualquer lugar. É só pedir!")
            t.contains("obrigad") || t.contains("valeu") || t.contains("brigad") -> Reply("Tamo junto!")
            t.contains("quem e voce") || t.contains("qual seu nome") -> Reply("Sou o assistente do Papito, a seu dispor!")
            else -> null
        }
    }
}
