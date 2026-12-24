package com.playerwidget

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Tela inicial da central (Player Launcher) — tema "Linha".
 * Sem moldura e sem contornos; tudo simétrico numa grade fixa:
 *
 *   [⏻]                 17:18                 [⚙]
 *                      QUI, 24 DEZ
 *                          75
 *   [app]                 KM/H                [app]
 *   [app]                                     [app]
 *   [app]                                     [app]
 *                     Caribbean Blue
 *                  Enya · Shepherd Moons
 *            −    ⏮    ( ⏸ )    ⏭    +
 */
class LauncherActivity : Activity() {

    private lateinit var background: ImageView
    private lateinit var clockBox: LinearLayout
    private lateinit var clockText: TextClock
    private lateinit var dateText: TextClock
    private lateinit var speedBox: LinearLayout
    private lateinit var speedText: TextView
    private lateinit var speedUnit: TextView
    private lateinit var titleText: TextView
    private lateinit var subText: TextView
    private lateinit var playButton: IconButton
    private lateinit var visualizer: VisualizerView
    private val iconButtons = mutableListOf<IconButton>()
    private val volButtons = mutableListOf<IconButton>()
    private val cornerButtons = mutableListOf<View>()
    private val slotViews = mutableListOf<FrameLayout>()
    private var bgShownFor = ""

    private var locationManager: LocationManager? = null
    private var lastLocation: Location? = null
    private var speedRunning = false
    private var askedPermissions = false

    private val bus = Runnable { refreshAll() }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) = showSpeed(location)

        @Deprecated("Necessário no Android 8")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {
            speedText.text = "--"
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
    private fun dpf(v: Float) = v * resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initSlotsOnce()
        buildUi()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bgShownFor = ""
        stopSpeed()
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        UiBus.add(bus)
        CarBluetooth.start(this)
        AudioFx.apply(this)
        refreshAll()
    }

    override fun onPause() {
        UiBus.remove(bus)
        stopSpeed()
        if (::visualizer.isInitialized) visualizer.stop()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullscreen()
    }

    /** "Voltar" não sai da tela inicial. */
    @Deprecated("Tela inicial")
    override fun onBackPressed() {}

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == REQ_PERMS) {
            updateSpeedState()
            updateVisualizerState()
        }
    }

    /** Tela cheia: esconde a barra de status (internet, localização, hora) e a de navegação. */
    private fun applyFullscreen() {
        val fs = StyleStore.load(this).fullscreen
        @Suppress("DEPRECATION")
        if (fs) {
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    // ------------------------------------------------------------------ montagem

    private fun buildUi() {
        iconButtons.clear()
        volButtons.clear()
        cornerButtons.clear()
        slotViews.clear()

        val padH = dp(PAD_H)
        val padV = dp(PAD_V)
        val col = dp(TILE)                // largura das colunas laterais
        val corner = dp(CORNER)

        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            isLongClickable = true
            setOnLongClickListener { openAllApps(); true }   // segurar no fundo: todos os apps
        }
        background = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        root.addView(background, FrameLayout.LayoutParams(-1, -1))

        // ---- topo: botões dos cantos, centralizados sobre as colunas de atalhos
        val headerH = dp(HEADER)
        val power = cornerButton(IconButton.Kind.POWER, "Desligar a tela") { ScreenOff.turnOff(this) }
        root.addView(power, FrameLayout.LayoutParams(corner, corner, Gravity.TOP or Gravity.START).apply {
            leftMargin = padH + (col - corner) / 2
            topMargin = padV + (headerH - corner) / 2
        })
        val gear = cornerButton(IconButton.Kind.GEAR, getString(R.string.cd_settings)) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        root.addView(gear, FrameLayout.LayoutParams(corner, corner, Gravity.TOP or Gravity.END).apply {
            rightMargin = padH + (col - corner) / 2
            topMargin = padV + (headerH - corner) / 2
        })

        // ---- topo centro: hora com a data pequena embaixo (toque abre todos os apps)
        clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setOnClickListener { openAllApps() }
        }
        clockText = TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            textSize = 46f
            typeface = Typeface.create("sans-serif-condensed-light", Typeface.NORMAL)
            letterSpacing = 0.02f
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        dateText = TextClock(this).apply {
            format24Hour = "EEE, d MMM"
            format12Hour = "EEE, d MMM"
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.16f
            isAllCaps = true
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        clockBox.addView(clockText)
        clockBox.addView(dateText, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        root.addView(clockBox, FrameLayout.LayoutParams(-2, headerH, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = padV
        })

        // ---- velocidade, logo abaixo do relógio
        speedBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        speedText = TextView(this).apply {
            text = "--"
            textSize = 112f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        speedUnit = TextView(this).apply {
            text = "KM/H"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.45f
            gravity = Gravity.CENTER
        }
        speedBox.addView(speedText)
        speedBox.addView(speedUnit, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
        root.addView(speedBox, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = padV + headerH + dp(22)
        })

        // ---- atalhos: 3 de cada lado, centralizados na altura da tela
        root.addView(slotColumn(0), FrameLayout.LayoutParams(col, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = padH
        })
        root.addView(slotColumn(3), FrameLayout.LayoutParams(col, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            rightMargin = padH
        })

        // ---- base: faixa e artista · controles
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setOnClickListener { openPlayerApp() }
        }
        titleText = TextView(this).apply {
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        subText = TextView(this).apply {
            textSize = 14f
            letterSpacing = 0.03f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            alpha = 0.6f
        }
        footer.addView(titleText, LinearLayout.LayoutParams(dp(560), -2))
        footer.addView(subText, LinearLayout.LayoutParams(dp(560), -2).apply { topMargin = dp(2) })

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun control(kind: IconButton.Kind, size: Int, label: String, action: () -> Unit): IconButton {
            val b = IconButton(this, kind).apply {
                filled = false
                contentDescription = label
            }
            b.setOnClickListener {
                action()
                b.postDelayed({ refreshMedia() }, 400)
                b.postDelayed({ refreshMedia() }, 1200)
            }
            val lp = LinearLayout.LayoutParams(dp(size), dp(size))
            if (controls.childCount > 0) lp.leftMargin = dp(CONTROL_GAP)
            controls.addView(b, lp)
            return b
        }
        volButtons.add(control(IconButton.Kind.VOL_DOWN, VOL, "Diminuir volume") { MediaActions.volume(this, up = false) })
        iconButtons.add(control(IconButton.Kind.PREV, SKIP, "Faixa anterior") { MediaActions.previous(this) })
        playButton = control(IconButton.Kind.PLAY_PAUSE, PLAY, "Reproduzir ou pausar") { MediaActions.playPause(this) }
        playButton.filled = true
        iconButtons.add(control(IconButton.Kind.NEXT, SKIP, "Próxima faixa") { MediaActions.next(this) })
        volButtons.add(control(IconButton.Kind.VOL_UP, VOL, "Aumentar volume") { MediaActions.volume(this, up = true) })
        footer.addView(controls, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14) })

        root.addView(footer, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = padV
        })

        // ---- visualizador (opcional), no espaço entre a velocidade e a música
        visualizer = VisualizerView(this)
        root.addView(visualizer, FrameLayout.LayoutParams(dp(360), dp(64), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = padV + dp(PLAY) + dp(14) + dp(50) + dp(24)
        })

        setContentView(root)
        refreshAll()
    }

    private fun cornerButton(kind: IconButton.Kind, label: String, onClick: () -> Unit): IconButton =
        IconButton(this, kind).apply {
            filled = false
            iconScale = if (kind == IconButton.Kind.GEAR) 0.62f else 0.85f
            contentDescription = label
            setOnClickListener { onClick() }
            cornerButtons.add(this)
        }

    private fun slotColumn(first: Int): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        for (i in first until first + 3) {
            val slot = FrameLayout(this)
            slot.setOnClickListener { onSlotClick(i) }
            slot.setOnLongClickListener { onSlotLongClick(i); true }
            slotViews.add(slot)
            val lp = LinearLayout.LayoutParams(dp(TILE), dp(TILE))
            if (i > first) lp.topMargin = dp(TILE_GAP)
            col.addView(slot, lp)
        }
        return col
    }

    // ------------------------------------------------------------------ atualização

    private fun rounded(color: Int, radiusDp: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dpf(radiusDp)
    }

    private fun refreshAll() {
        if (!::clockText.isInitialized) return
        val st = StyleStore.load(this)

        clockText.setTextColor(st.lClock)
        dateText.setTextColor(st.lDate)
        clockText.visibility = if (st.showClock) View.VISIBLE else View.GONE
        dateText.visibility = if (st.showDate) View.VISIBLE else View.GONE
        clockBox.visibility = if (st.showClock || st.showDate) View.VISIBLE else View.GONE

        speedText.setTextColor(st.lSpeed)
        speedUnit.setTextColor(st.lUnit)
        titleText.setTextColor(st.lText)
        subText.setTextColor(st.lText)

        for (b in cornerButtons) {
            b.background = rounded(st.lTiles, 14f)
            (b as IconButton).colorOverride = WidgetRenderer.tint(st.lIcons, 0, 0.6f)
            b.invalidate()
        }
        for (b in iconButtons) { b.colorOverride = st.lIcons; b.invalidate() }
        for (b in volButtons) { b.colorOverride = WidgetRenderer.tint(st.lIcons, 0, 0.7f); b.invalidate() }
        playButton.fillOverride = st.lPlay
        playButton.colorOverride = st.lPlayIcon
        playButton.invalidate()
        visualizer.barColor = st.lVisualizer

        applyFullscreen()
        loadBackground()
        refreshSlots(st)
        refreshMedia()
        requestMissingPermissions(st)
        updateSpeedState()
        updateVisualizerState()
    }

    private fun refreshMedia() {
        if (!::titleText.isInitialized) return
        val np = MediaHub.displayState(this)
        if (np.hasMedia) {
            titleText.text = np.title ?: "Sem título"
            subText.text = listOfNotNull(np.artist, np.album).joinToString(" · ")
        } else {
            titleText.text = "Nada tocando"
            subText.text = ""
        }
        playButton.playing = np.isPlaying
    }

    private fun loadBackground() {
        val key = LauncherPrefs.backgroundKey(this)
        if (key == bgShownFor) return
        bgShownFor = key
        val dm = resources.displayMetrics
        background.setImageBitmap(LauncherPrefs.loadBackground(this, dm.widthPixels, dm.heightPixels))
    }

    // ------------------------------------------------------------------ atalhos

    private fun refreshSlots(st: WidgetStyle) {
        val pm = packageManager
        slotViews.forEachIndexed { i, slot ->
            slot.removeAllViews()
            slot.background = rounded(st.lTiles, 18f)
            val cn = LauncherPrefs.slot(this, i)
            val info = cn?.let { try { pm.getActivityInfo(it, 0) } catch (_: Exception) { null } }
            if (info != null) {
                slot.contentDescription = info.loadLabel(pm)
                slot.addView(ImageView(this).apply { setImageDrawable(info.loadIcon(pm)) },
                    FrameLayout.LayoutParams(-1, -1).apply { setMargins(dp(15), dp(15), dp(15), dp(15)) })
            } else {
                slot.contentDescription = "Adicionar atalho"
                slot.addView(IconButton(this, IconButton.Kind.PLUS).apply {
                    filled = false
                    isClickable = false
                    colorOverride = WidgetRenderer.tint(st.lIcons, 0, 0.4f)
                }, FrameLayout.LayoutParams(-1, -1).apply { setMargins(dp(18), dp(18), dp(18), dp(18)) })
            }
        }
    }

    private fun onSlotClick(i: Int) {
        val cn = LauncherPrefs.slot(this, i)
        if (cn == null || !LauncherPrefs.launch(this, cn)) pickApp(i)
    }

    private fun onSlotLongClick(i: Int) {
        if (LauncherPrefs.slot(this, i) == null) {
            pickApp(i)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Atalho ${i + 1}")
            .setItems(arrayOf("Trocar app", "Remover atalho")) { _, which ->
                if (which == 0) pickApp(i) else LauncherPrefs.setSlot(this, i, null)
            }
            .show()
    }

    private fun pickApp(i: Int) {
        @Suppress("DEPRECATION")
        startActivityForResult(
            Intent(this, AppDrawerActivity::class.java).putExtra(AppDrawerActivity.EXTRA_PICK, true),
            REQ_PICK + i
        )
    }

    @Deprecated("startActivityForResult por compatibilidade com Android 8")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val i = requestCode - REQ_PICK
        if (i in 0 until LauncherPrefs.SLOT_COUNT && resultCode == RESULT_OK) {
            val cn = data?.getStringExtra(AppDrawerActivity.EXTRA_COMPONENT)
                ?.let { ComponentName.unflattenFromString(it) } ?: return
            LauncherPrefs.setSlot(this, i, cn)
        }
    }

    /** Na primeira vez, preenche os atalhos com apps comuns que estiverem instalados. */
    private fun initSlotsOnce() {
        val p = getSharedPreferences("launcher", MODE_PRIVATE)
        if (p.getBoolean("slots_init", false)) return
        LauncherPrefs.favorites(this).take(LauncherPrefs.SLOT_COUNT).forEachIndexed { i, cn ->
            LauncherPrefs.setSlot(this, i, cn)
        }
        p.edit().putBoolean("slots_init", true).apply()
    }

    // ------------------------------------------------------------------ permissões, velocidade, visualizador

    /** Pede de uma vez só as permissões que faltam (localização e/ou microfone). */
    private fun requestMissingPermissions(st: WidgetStyle) {
        if (askedPermissions) return
        val need = mutableListOf<String>()
        if (st.showSpeed && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (st.showVisualizer && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.RECORD_AUDIO)
        if (need.isEmpty()) return
        askedPermissions = true
        requestPermissions(need.toTypedArray(), REQ_PERMS)
    }

    private fun updateSpeedState() {
        val show = StyleStore.load(this).showSpeed
        speedBox.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) {
            stopSpeed()
            return
        }
        if (speedRunning) return
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locationManager = lm
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locationListener)
            speedRunning = true
        } catch (_: Exception) {
            speedText.text = "--"
        }
    }

    private fun stopSpeed() {
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: Exception) {
        }
        speedRunning = false
    }

    private fun showSpeed(l: Location) {
        val mps = if (l.hasSpeed()) l.speed else {
            val prev = lastLocation
            if (prev != null && l.time > prev.time) l.distanceTo(prev) / ((l.time - prev.time) / 1000f) else 0f
        }
        lastLocation = l
        val kmh = (mps * 3.6f).roundToInt()
        speedText.text = if (kmh < 2) "0" else kmh.toString()
    }

    private fun updateVisualizerState() {
        val show = StyleStore.load(this).showVisualizer
        visualizer.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) {
            visualizer.stop()
            VisualizerView.status = "Visualizador: desligado"
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            VisualizerView.status = "Visualizador: falta a permissão de microfone"
            return
        }
        visualizer.start()
    }

    // ------------------------------------------------------------------ abrir

    private fun openAllApps() {
        startActivity(Intent(this, AppDrawerActivity::class.java))
    }

    private fun openPlayerApp() {
        try {
            if (MediaHub.showingCarBluetooth(this)) {
                packageManager.getLaunchIntentForPackage("com.autochips.bluetooth")?.let {
                    startActivity(it)
                    return
                }
            }
            MediaHub.controller?.sessionActivity?.let { it.send(); return }
            MediaHub.nowPlaying.packageName
                ?.let { packageManager.getLaunchIntentForPackage(it) }
                ?.let { startActivity(it) }
        } catch (_: Exception) {
        }
    }

    companion object {
        // Grade do tema "Linha" (dp)
        private const val PAD_H = 40        // margem lateral
        private const val PAD_V = 28        // margem de cima e de baixo
        private const val HEADER = 72       // altura da faixa do relógio
        private const val TILE = 72         // atalhos (e largura das colunas)
        private const val TILE_GAP = 16     // espaço entre atalhos
        private const val CORNER = 48       // botões dos cantos
        private const val VOL = 48          // botões de volume
        private const val SKIP = 56         // anterior / próxima
        private const val PLAY = 72         // play / pausa
        private const val CONTROL_GAP = 28  // espaço entre os controles

        private const val REQ_PICK = 100
        private const val REQ_PERMS = 1
    }
}
