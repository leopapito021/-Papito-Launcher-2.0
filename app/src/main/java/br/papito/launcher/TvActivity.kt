package br.papito.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** TV ao vivo: toca canais de uma lista IPTV (M3U) e tem o atalho oficial da Globo. */
@OptIn(UnstableApi::class)
class TvActivity : Activity() {

    companion object {
        const val EXTRA_CHANNEL = "canal"
        const val GLOBOPLAY = "com.globo.globotv"
        private const val REQ_FILE = 21
        private const val UA =
            "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

        fun open(ctx: Context, channel: String?) {
            val i = Intent(ctx, TvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!channel.isNullOrBlank()) i.putExtra(EXTRA_CHANNEL, channel)
            ctx.startActivity(i)
        }
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var panel: View
    private lateinit var playerView: PlayerView
    private lateinit var status: TextView
    private lateinit var empty: View
    private lateinit var search: EditText
    private lateinit var countText: TextView
    private lateinit var listView: ListView

    private var player: ExoPlayer? = null
    private var all: List<Channel> = emptyList()
    private var shown: List<Channel> = emptyList()
    private var current: Channel? = null
    private var pendingChannel: String? = null

    private val logoCache = LruCache<String, Bitmap>(300)
    private val pool = Executors.newFixedThreadPool(3)
    private val listFile by lazy { File(filesDir, "lista.m3u") }
    private val adapter = ChannelAdapter()

    // ======================================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tv)
        prefs = getSharedPreferences("papito_tv", MODE_PRIVATE)

        panel = findViewById(R.id.tv_panel)
        playerView = findViewById(R.id.tv_player)
        status = findViewById(R.id.tv_status)
        empty = findViewById(R.id.tv_empty)
        search = findViewById(R.id.tv_search)
        countText = findViewById(R.id.tv_count)
        listView = findViewById(R.id.tv_channels)

        listView.adapter = adapter
        listView.setOnItemClickListener { _, _, position, _ -> play(shown[position]) }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })

        findViewById<View>(R.id.tv_back).setOnClickListener { finish() }
        findViewById<View>(R.id.tv_globo).setOnClickListener { openGlobo() }
        findViewById<View>(R.id.tv_list).setOnClickListener { askList() }
        findViewById<View>(R.id.tv_empty_button).setOnClickListener { askList() }
        findViewById<View>(R.id.tv_refresh).setOnClickListener { refresh() }
        findViewById<View>(R.id.tv_touch).setOnClickListener { toggleFullScreen() }

        pendingChannel = intent.getStringExtra(EXTRA_CHANNEL)
        loadSaved()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        pendingChannel = intent?.getStringExtra(EXTRA_CHANNEL)
        tryPending()
    }

    override fun onStart() {
        super.onStart()
        val p = ExoPlayer.Builder(this).build()
        p.addListener(playerListener)
        playerView.player = p
        player = p
        current?.let { play(it) }
    }

    override fun onStop() {
        super.onStop()
        playerView.player = null
        player?.release()
        player = null
    }

    override fun onDestroy() {
        pool.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Volta da tela cheia antes de sair")
    override fun onBackPressed() {
        if (panel.visibility != View.VISIBLE) {
            panel.visibility = View.VISIBLE
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    // ======================================================================
    // Lista de canais
    private fun loadSaved() {
        if (listFile.exists()) {
            val chans = try {
                M3U.parse(listFile.readText())
            } catch (e: Exception) {
                emptyList()
            }
            setChannels(chans)
            if (chans.isNotEmpty() && pendingChannel == null) {
                val last = prefs.getString("last_url", null)
                chans.firstOrNull { it.url == last }?.let { play(it) }
            }
        } else {
            setChannels(emptyList())
            prefs.getString("list_url", null)?.let { download(it) }
        }
    }

    private fun setChannels(list: List<Channel>) {
        all = list
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        applyFilter()
        tryPending()
    }

    private fun applyFilter() {
        val q = Text.norm(search.text?.toString() ?: "")
        shown = if (q.isEmpty()) all else all.filter { it.key.contains(q) || it.groupKey.contains(q) }
        countText.text = when {
            all.isEmpty() -> ""
            q.isEmpty() -> "${all.size} canais"
            else -> "${shown.size} de ${all.size} canais"
        }
        adapter.notifyDataSetChanged()
    }

    private fun tryPending() {
        val q = pendingChannel ?: return
        if (all.isEmpty()) {
            if (Text.norm(q).contains("globo")) showStatus("Para a Globo, toque em “Globo ao vivo”.")
            pendingChannel = null
            return
        }
        pendingChannel = null
        val ch = M3U.find(all, q)
        if (ch != null) play(ch) else showStatus("Não achei “$q” na sua lista.")
    }

    private fun askList() {
        val edit = EditText(this)
        edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        edit.hint = "https://…/lista.m3u"
        edit.setText(prefs.getString("list_url", ""))
        edit.setSingleLine(true)
        val box = FrameLayout(this)
        val pad = (20 * resources.displayMetrics.density).toInt()
        box.setPadding(pad, pad / 2, pad, 0)
        box.addView(edit)

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Lista de canais (M3U)")
            .setMessage("Cole o link da sua lista M3U ou M3U8, ou abra o arquivo de um pendrive.")
            .setView(box)
            .setPositiveButton("Carregar") { _, _ ->
                val url = edit.text.toString().trim()
                if (url.startsWith("http", ignoreCase = true)) {
                    prefs.edit().putString("list_url", url).apply()
                    download(url)
                } else {
                    showStatus("O link precisa começar com http:// ou https://")
                }
            }
            .setNeutralButton("Arquivo do pendrive") { _, _ -> pickFile() }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun refresh() {
        val url = prefs.getString("list_url", null)
        if (url.isNullOrBlank()) askList() else download(url)
    }

    private fun download(url: String) {
        showStatus("Baixando a lista de canais…")
        pool.execute {
            try {
                val text = openUrl(url).inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                val chans = M3U.parse(text)
                if (chans.isEmpty()) throw IOException("a lista está vazia ou não está no formato M3U")
                listFile.writeText(text)
                runOnUiThread {
                    setChannels(chans)
                    if (current == null) showStatus("Lista carregada: ${chans.size} canais. Escolha um na lista.")
                }
            } catch (e: Exception) {
                runOnUiThread { showStatus("Não consegui baixar a lista: ${e.message ?: "erro de conexão"}") }
            }
        }
    }

    private fun pickFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ_FILE)
        } catch (e: Exception) {
            showStatus("Esta central não tem um seletor de arquivos. Use um link.")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_FILE || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        showStatus("Lendo o arquivo…")
        pool.execute {
            try {
                val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: throw IOException("arquivo vazio")
                val chans = M3U.parse(text)
                if (chans.isEmpty()) throw IOException("o arquivo não é uma lista M3U")
                listFile.writeText(text)
                prefs.edit().remove("list_url").apply()
                runOnUiThread {
                    setChannels(chans)
                    if (current == null) showStatus("Lista carregada: ${chans.size} canais. Escolha um na lista.")
                }
            } catch (e: Exception) {
                runOnUiThread { showStatus("Não consegui ler o arquivo: ${e.message ?: "erro"}") }
            }
        }
    }

    // ======================================================================
    // Player
    private fun play(ch: Channel) {
        current = ch
        prefs.edit().putString("last_url", ch.url).apply()
        adapter.notifyDataSetChanged()
        val p = player ?: return
        showStatus("Carregando ${ch.name}…")

        val ua = ch.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: UA
        val others = ch.headers.filterKeys { !it.equals("User-Agent", true) }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setDefaultRequestProperties(others)
        val sourceFactory = DefaultMediaSourceFactory(this).setDataSourceFactory(http)

        val builder = MediaItem.Builder().setUri(ch.url)
        val lower = ch.url.lowercase()
        if (lower.contains(".m3u8") || lower.contains("/hls/") || lower.contains("type=m3u")) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        p.setMediaSource(sourceFactory.createMediaSource(builder.build()))
        p.prepare()
        p.playWhenReady = true
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> if (status.visibility != View.VISIBLE) showStatus("Carregando…")
                Player.STATE_READY -> status.visibility = View.GONE
                Player.STATE_ENDED -> showStatus("A transmissão terminou.")
                else -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = player
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && p != null) {
                p.seekToDefaultPosition()
                p.prepare()
                return
            }
            val name = current?.name ?: "este canal"
            showStatus("Não consegui abrir “$name”. O canal pode estar fora do ar ou bloqueado.")
        }
    }

    private fun showStatus(text: String) {
        status.text = text
        status.visibility = View.VISIBLE
    }

    private fun toggleFullScreen() {
        if (current == null) return
        panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    private fun openGlobo() {
        val apps = AppRepo(this)
        if (apps.launch(GLOBOPLAY)) return
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$GLOBOPLAY"))
        try {
            startActivity(market)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$GLOBOPLAY")))
            } catch (e2: Exception) {
                showStatus("Instale o app Globoplay pela Play Store para ver a Globo ao vivo.")
            }
        }
    }

    // ======================================================================
    // Rede
    private fun openUrl(address: String): HttpURLConnection {
        var url = URL(address)
        repeat(6) {
            val c = url.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", UA)
            val code = c.responseCode
            if (code in 300..399) {
                val location = c.getHeaderField("Location") ?: throw IOException("redirecionamento sem destino")
                c.disconnect()
                url = URL(url, location)
                return@repeat
            }
            if (code >= 400) {
                c.disconnect()
                throw IOException("o servidor respondeu $code")
            }
            return c
        }
        throw IOException("redirecionamentos demais")
    }

    private fun loadLogo(view: ImageView, address: String?) {
        view.tag = address
        if (address.isNullOrBlank() || !address.startsWith("http", true)) {
            view.setImageResource(R.drawable.ic_tv)
            return
        }
        logoCache.get(address)?.let {
            view.setImageBitmap(it)
            return
        }
        view.setImageResource(R.drawable.ic_tv)
        pool.execute {
            val bmp = try {
                openUrl(address).inputStream.use { BitmapFactory.decodeStream(it) }?.let { b ->
                    val max = 96
                    if (b.width > max || b.height > max) {
                        val s = max.toFloat() / maxOf(b.width, b.height)
                        Bitmap.createScaledBitmap(b, maxOf(1, (b.width * s).toInt()), maxOf(1, (b.height * s).toInt()), true)
                    } else b
                }
            } catch (e: Exception) {
                null
            }
            if (bmp != null) {
                logoCache.put(address, bmp)
                runOnUiThread { if (view.tag == address) view.setImageBitmap(bmp) }
            }
        }
    }

    // ======================================================================
    private inner class ChannelAdapter : BaseAdapter() {
        override fun getCount(): Int = shown.size
        override fun getItem(position: Int): Any = shown[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = convertView ?: layoutInflater.inflate(R.layout.channel_item, parent, false)
            val ch = shown[position]
            v.findViewById<TextView>(R.id.ch_name).text = ch.name
            v.findViewById<TextView>(R.id.ch_group).text = ch.group ?: ""
            loadLogo(v.findViewById(R.id.ch_logo), ch.logo)
            if (ch.url == current?.url) v.setBackgroundResource(R.drawable.bar_bg) else v.background = null
            return v
        }
    }
}
