package br.papito.launcher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        private const val REQ_MIC = 10
        private const val REQ_SPEECH = 11
    }

    private lateinit var apps: AppRepo
    private lateinit var voice: VoiceAssistant
    private lateinit var commands: CommandParser
    lateinit var media: MediaControl
        private set

    private lateinit var overlay: View
    private lateinit var ring: View
    private lateinit var voiceStatus: TextView
    private lateinit var voiceText: TextView
    private lateinit var voiceHint: TextView

    private lateinit var musicArt: ImageView
    private lateinit var musicTitle: TextView
    private lateinit var musicSub: TextView
    private lateinit var musicPlay: ImageView
    private lateinit var musicProgress: ProgressBar

    private val handler = Handler(Looper.getMainLooper())
    private val hideOverlayRunnable = Runnable { hideOverlay() }
    private val defaultHint = "Diga: “abre o Waze”, “toca Legião Urbana”, “me leva pra casa”"

    private var sessionManager: MediaSessionManager? = null
    private var controller: MediaController? = null

    // ======================================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        apps = AppRepo(this)
        media = MediaControl(this)
        commands = CommandParser(this, apps)
        voice = VoiceAssistant(this, voiceListener)

        overlay = findViewById(R.id.voice_overlay)
        ring = findViewById(R.id.voice_ring)
        voiceStatus = findViewById(R.id.voice_status)
        voiceText = findViewById(R.id.voice_text)
        voiceHint = findViewById(R.id.voice_hint)

        musicArt = findViewById(R.id.music_art)
        musicTitle = findViewById(R.id.music_title)
        musicSub = findViewById(R.id.music_sub)
        musicPlay = findViewById(R.id.music_play)
        musicProgress = findViewById(R.id.music_progress)
        musicArt.clipToOutline = true

        buildTiles()

        findViewById<View>(R.id.mic_button).setOnClickListener { startVoice() }
        findViewById<View>(R.id.papito_area).setOnClickListener { startVoice() }
        findViewById<View>(R.id.apps_button).setOnClickListener {
            startActivity(Intent(this, AppsActivity::class.java))
        }
        overlay.setOnClickListener {
            voice.cancel()
            hideOverlay()
        }

        findViewById<View>(R.id.music_prev).setOnClickListener { media.previous() }
        findViewById<View>(R.id.music_next).setOnClickListener { media.next() }
        musicPlay.setOnClickListener { media.toggle() }
        findViewById<View>(R.id.music_bar).setOnClickListener { onMusicBarClick() }

        if (!apps.flag("hint_long_press")) {
            apps.setFlag("hint_long_press")
            Toast.makeText(this, "Dica: segure um ícone para escolher qual app ele abre.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        hookSessions()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        unhookSessions()
    }

    override fun onDestroy() {
        voice.destroy()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Botão Home apertado com o launcher já aberto
        if (overlay.visibility == View.VISIBLE) {
            voice.cancel()
            hideOverlay()
        }
    }

    @Deprecated("Launcher: o voltar não fecha a tela inicial")
    override fun onBackPressed() {
        if (overlay.visibility == View.VISIBLE) {
            voice.cancel()
            hideOverlay()
        }
    }

    // ======================================================================
    // Ícones
    private fun buildTiles() {
        val container = findViewById<LinearLayout>(R.id.tiles)
        container.removeAllViews()
        Tiles.all.chunked(4).forEach { rowTiles ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            container.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            rowTiles.forEach { tile ->
                val v = layoutInflater.inflate(R.layout.tile, row, false)
                v.findViewById<ImageView>(R.id.tile_icon).setImageResource(tile.icon)
                v.findViewById<TextView>(R.id.tile_label).text = tile.label
                v.contentDescription = tile.label
                v.setOnClickListener { openTile(tile.key) }
                v.setOnLongClickListener { pickAppFor(tile); true }
                row.addView(v)
            }
        }
    }

    fun openTile(key: String): Boolean {
        val tile = Tiles.get(key)
        val pkg = apps.tilePackage(tile)
        if (pkg != null && apps.launch(pkg)) return true
        if (key == "tv") {
            openTv(null)
            return true
        }
        if (key == "config" && start(Intent(Settings.ACTION_SETTINGS))) return true
        pickAppFor(tile)
        return false
    }

    private fun pickAppFor(tile: Tile) {
        val all = apps.list()
        if (all.isEmpty()) return
        // Os mais prováveis primeiro, marcados com ★; embaixo, o nome técnico de cada app
        val top = apps.candidates(tile)
        val ordered = top + all.filter { a -> top.none { it.pkg == a.pkg } }
        val labels = ordered.map { a ->
            val star = if (top.any { it.pkg == a.pkg }) "★ " else ""
            "$star${a.label}\n${a.pkg}"
        }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Qual app abre em “${tile.label}”?")
            .setItems(labels) { _, which ->
                apps.setTilePackage(tile, ordered[which].pkg)
                apps.launch(ordered[which].pkg)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ======================================================================
    // Ações usadas pelos comandos de voz
    fun start(intent: Intent): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }

    fun openTv(channel: String?) {
        TvActivity.open(this, channel)
    }

    /** Globo ao vivo: app oficial Globoplay; sem ele, procura "Globo" na lista de canais. */
    fun openGlobo() {
        if (!apps.launch(TvActivity.GLOBOPLAY)) openTv("globo")
    }

    fun navigateTo(dest: String): Boolean {
        val n = Text.norm(dest)
        val enc = Uri.encode(dest)
        val waze = apps.isInstalled("com.waze")
        val maps = apps.isInstalled("com.google.android.apps.maps")
        if (waze) {
            val favorite = when (n) {
                "casa", "minha casa" -> "home"
                "trabalho", "meu trabalho", "servico" -> "work"
                else -> null
            }
            val uri = if (favorite != null) "waze://?favorite=$favorite&navigate=yes"
            else "https://waze.com/ul?q=$enc&navigate=yes"
            if (start(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage("com.waze"))) return true
        }
        if (maps && start(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$enc")).setPackage("com.google.android.apps.maps"))) return true
        return start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$enc")))
    }

    /** Toca uma busca no app de música. Devolve o nome do app usado, ou null. */
    fun playSearch(query: String, service: String?): String? {
        val known = linkedMapOf(
            "spotify" to ("com.spotify.music" to "Spotify"),
            "ytmusic" to ("com.google.android.apps.youtube.music" to "YouTube Music"),
            "deezer" to ("deezer.android.app" to "Deezer"),
            "youtube" to ("com.google.android.youtube" to "YouTube")
        )
        val knownPkgs = known.values.map { it.first }

        val pkg: String? = if (service != null) {
            known[service]?.first?.takeIf { apps.isInstalled(it) }
        } else {
            apps.tilePackage(Tiles.get("musica"))?.takeIf { it in knownPkgs }
                ?: knownPkgs.firstOrNull { apps.isInstalled(it) }
        }

        if (pkg == null) {
            val generic = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .putExtra(SearchManager.QUERY, query)
                .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            return if (start(generic)) "player" else null
        }

        val name = known.values.first { it.first == pkg }.second
        if (pkg == "com.google.android.youtube") {
            val yt = Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra("query", query)
            return if (start(yt)) name else null
        }
        val play = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage(pkg)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        if (start(play)) return name
        if (pkg == "com.spotify.music" &&
            start(Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(query))))
        ) return name
        return null
    }

    // ======================================================================
    // Voz
    private fun startVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        voice.stopSpeaking()
        if (!voice.available()) {
            fallbackRecognizer()
            return
        }
        showOverlay("Ouvindo…", "", defaultHint)
        voice.start()
    }

    private fun fallbackRecognizer() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(
                voice.recognizerIntent().putExtra(RecognizerIntent.EXTRA_PROMPT, "Fala, Papito!"),
                REQ_SPEECH
            )
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(
                this,
                "Para usar a voz, instale ou atualize o app Google pela Play Store.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startVoice()
            else Toast.makeText(this, "Sem o microfone eu não consigo te ouvir.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SPEECH && resultCode == RESULT_OK) {
            data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { runCommand(it) }
        }
    }

    private val voiceListener = object : VoiceAssistant.Listener {
        override fun onListening() {
            voiceStatus.text = "Ouvindo…"
        }

        override fun onRms(rms: Float) {
            val s = 1f + rms.coerceIn(0f, 10f) / 14f
            ring.scaleX = s
            ring.scaleY = s
        }

        override fun onPartial(text: String) {
            voiceText.text = text
        }

        override fun onResult(text: String) {
            runCommand(text)
        }

        override fun onError(message: String) {
            resetRing()
            voiceStatus.text = "Opa!"
            voiceHint.text = message
            handler.removeCallbacks(hideOverlayRunnable)
            handler.postDelayed(hideOverlayRunnable, 3000)
        }
    }

    private fun runCommand(text: String) {
        resetRing()
        showOverlay("Entendi:", text, "")
        val reply = commands.handle(text)
        voice.speak(reply.say)
        voiceStatus.text = if (reply.ok) "Feito!" else "Hmm…"
        voiceHint.text = reply.say
        handler.removeCallbacks(hideOverlayRunnable)
        handler.postDelayed(hideOverlayRunnable, if (reply.ok) 1500L else 4000L)
    }

    private fun showOverlay(status: String, text: String, hint: String) {
        handler.removeCallbacks(hideOverlayRunnable)
        voiceStatus.text = status
        voiceText.text = text
        voiceHint.text = hint
        overlay.visibility = View.VISIBLE
    }

    private fun hideOverlay() {
        handler.removeCallbacks(hideOverlayRunnable)
        overlay.visibility = View.GONE
        resetRing()
    }

    private fun resetRing() {
        ring.scaleX = 1f
        ring.scaleY = 1f
    }

    // ======================================================================
    // Barra de música (precisa do "Acesso a notificações")
    private fun hasNotificationAccess(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return enabled.contains(packageName)
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        setController(list)
    }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = updateMusic()
        override fun onPlaybackStateChanged(state: PlaybackState?) = updateMusic()
        override fun onSessionDestroyed() {
            setController(null)
        }
    }

    private fun hookSessions() {
        if (!hasNotificationAccess()) {
            setController(null)
            return
        }
        try {
            val msm = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
            val cn = ComponentName(this, MediaListener::class.java)
            msm.addOnActiveSessionsChangedListener(sessionsListener, cn)
            sessionManager = msm
            setController(msm.getActiveSessions(cn))
        } catch (e: SecurityException) {
            setController(null)
        }
    }

    private fun unhookSessions() {
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (e: Exception) {
        }
        sessionManager = null
        controller?.unregisterCallback(mediaCallback)
        controller = null
        media.controller = null
    }

    private fun setController(list: List<MediaController>?) {
        val best = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list?.firstOrNull()
        val current = controller
        if (best != null && current != null && best.sessionToken == current.sessionToken) {
            updateMusic()
            return
        }
        current?.unregisterCallback(mediaCallback)
        controller = best
        media.controller = best
        best?.registerCallback(mediaCallback, handler)
        updateMusic()
    }

    private fun updateMusic() {
        val c = controller
        val md = c?.metadata
        if (c == null || md == null) {
            val access = hasNotificationAccess()
            musicTitle.text = if (access) "Nada tocando" else "Barra de música"
            musicSub.text = if (access) "Diga: “toca Legião Urbana”" else "Toque aqui para mostrar o que está tocando"
            musicArt.setImageResource(R.drawable.ic_musica)
            musicPlay.setImageResource(R.drawable.glyph_play)
            musicProgress.progress = 0
            return
        }
        musicTitle.text = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Tocando agora"
        val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM)
            ?: ""
        musicSub.text = listOf(artist, apps.label(c.packageName)).filter { it.isNotBlank() }.joinToString(" · ")
        val art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
        if (art != null) musicArt.setImageBitmap(art) else musicArt.setImageResource(R.drawable.ic_musica)
        musicPlay.setImageResource(if (media.isPlaying()) R.drawable.glyph_pause else R.drawable.glyph_play)
        updateProgress()
    }

    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 1000)
        }
    }

    private fun updateProgress() {
        val c = controller ?: return
        val st = c.playbackState ?: return
        val dur = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        if (dur <= 0L) {
            musicProgress.progress = 0
            return
        }
        var pos = st.position
        if (st.state == PlaybackState.STATE_PLAYING) {
            pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
        }
        musicProgress.progress = (pos.coerceIn(0L, dur) * 1000L / dur).toInt()
    }

    private fun onMusicBarClick() {
        if (!hasNotificationAccess()) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Mostrar a música na barra")
                .setMessage("Na próxima tela, ative o “Papito Launcher (barra de música)”. Isso permite mostrar o nome da música e a capa do álbum.")
                .setPositiveButton("Abrir") { _, _ ->
                    if (!start(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) {
                        Toast.makeText(this, "Procure “Acesso a notificações” nas configurações.", Toast.LENGTH_LONG).show()
                    }
                }
                .setNegativeButton("Agora não", null)
                .show()
            return
        }
        val c = controller
        if (c != null) apps.launch(c.packageName) else openTile("musica")
    }
}
