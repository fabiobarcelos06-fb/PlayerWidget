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
 * Tela inicial da central (Player Launcher), no estilo "moldura com abas":
 * relógio na aba de cima, velocidade logo abaixo, desligar tela no canto superior
 * esquerdo, configurações no canto superior direito, 3 atalhos em cada lateral,
 * controles na aba de baixo e faixa/álbum no canto inferior direito.
 */
class LauncherActivity : Activity() {

    private lateinit var background: ImageView
    private lateinit var frameView: FrameView
    private lateinit var clockText: TextClock
    private lateinit var speedBox: LinearLayout
    private lateinit var speedText: TextView
    private lateinit var speedUnit: TextView
    private lateinit var titleText: TextView
    private lateinit var albumText: TextView
    private lateinit var playButton: IconButton
    private lateinit var visualizer: VisualizerView

    private val accentButtons = mutableListOf<IconButton>()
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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullscreen()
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

    override fun onPause() {
        UiBus.remove(bus)
        stopSpeed()
        if (::visualizer.isInitialized) visualizer.stop()
        super.onPause()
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

    // ------------------------------------------------------------------ montagem

    private fun buildUi() {
        accentButtons.clear()
        slotViews.clear()

        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            // Toque longo no fundo abre todos os apps
            isLongClickable = true
            setOnLongClickListener { openAllApps(); true }
        }

        background = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        root.addView(background, FrameLayout.LayoutParams(-1, -1))

        frameView = FrameView(this)
        root.addView(frameView, FrameLayout.LayoutParams(-1, -1))
        val side = frameView.side.roundToInt()

        // Grade padronizada: todas as distâncias saem destas três medidas
        val unit = dp(UNIT_DP)          // espaçamento padrão entre elementos
        val cell = dp(CELL_DP)          // tamanho dos atalhos e das células dos cantos
        val edge = side + unit          // distância da borda interna da moldura

        // ---- relógio, dentro da aba de cima (toque abre todos os apps)
        clockText = TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setOnClickListener { openAllApps() }
        }
        root.addView(clockText, FrameLayout.LayoutParams(
            frameView.topTabBottom.roundToInt(), frameView.topTabHeight.roundToInt(),
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = side })

        // ---- velocidade, logo abaixo da aba
        speedBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        speedText = TextView(this).apply {
            text = "--"
            textSize = 54f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setShadowLayer(dpf(4f), 0f, dpf(1f), 0xCC000000.toInt())
        }
        speedUnit = TextView(this).apply {
            text = "km/h"
            textSize = 13f
            gravity = Gravity.CENTER
            setShadowLayer(dpf(3f), 0f, dpf(1f), 0xCC000000.toInt())
        }
        speedBox.addView(speedText)
        speedBox.addView(speedUnit)
        root.addView(speedBox, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = side + frameView.topTabHeight.roundToInt() + unit / 2
        })

        // ---- canto superior esquerdo: desligar a tela
        val power = accentButton(IconButton.Kind.POWER, ring = false)
        power.contentDescription = "Desligar a tela"
        power.setOnClickListener { startActivity(Intent(this, ScreenOffActivity::class.java)) }
        val powerSize = dp(POWER_DP)
        root.addView(power, FrameLayout.LayoutParams(powerSize, powerSize, Gravity.TOP or Gravity.START).apply {
            setMargins(edge + (cell - powerSize) / 2, edge + (cell - powerSize) / 2, 0, 0)
        })

        // ---- canto superior direito: configurações (pequeno)
        val gear = accentButton(IconButton.Kind.GEAR, ring = false)
        gear.contentDescription = getString(R.string.cd_settings)
        gear.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        val gearSize = dp(GEAR_DP)
        root.addView(gear, FrameLayout.LayoutParams(gearSize, gearSize, Gravity.TOP or Gravity.END).apply {
            setMargins(0, edge + (cell - gearSize) / 2, edge + (cell - gearSize) / 2, 0)
        })

        // ---- laterais: 3 atalhos de cada lado
        root.addView(slotColumn(0, cell, unit), FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = edge
        })
        root.addView(slotColumn(3, cell, unit), FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            rightMargin = edge
        })

        // ---- visualizador de 16 bandas, acima da aba de baixo
        visualizer = VisualizerView(this)
        root.addView(visualizer, FrameLayout.LayoutParams(
            frameView.bottomTabBottom.roundToInt(), dp(VISUALIZER_DP), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = side + frameView.bottomTabHeight.roundToInt() + unit })

        // ---- controles, dentro da aba de baixo
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun control(kind: IconButton.Kind, size: Int, ring: Boolean, action: () -> Unit): IconButton {
            val b = accentButton(kind, ring)
            b.setOnClickListener {
                action()
                b.postDelayed({ refreshMedia() }, 400)
                b.postDelayed({ refreshMedia() }, 1200)
            }
            controls.addView(b, LinearLayout.LayoutParams(dp(size), dp(size)).apply {
                setMargins(unit / 2, 0, unit / 2, 0)
            })
            return b
        }
        // Todos os botões do mesmo tamanho; só o play/pausa é maior
        control(IconButton.Kind.VOL_DOWN, BUTTON_DP, false) { MediaActions.volume(this, up = false) }
        control(IconButton.Kind.PREV, BUTTON_DP, false) { MediaActions.previous(this) }
        playButton = control(IconButton.Kind.PLAY_PAUSE, PLAY_DP, true) { MediaActions.playPause(this) }
        control(IconButton.Kind.NEXT, BUTTON_DP, false) { MediaActions.next(this) }
        control(IconButton.Kind.VOL_UP, BUTTON_DP, false) { MediaActions.volume(this, up = true) }
        root.addView(controls, FrameLayout.LayoutParams(
            frameView.bottomTabTop.roundToInt(), frameView.bottomTabHeight.roundToInt(),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = side })

        // ---- canto inferior direito: faixa e álbum
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setOnClickListener { openPlayerApp() }
        }
        titleText = infoText(17f, bold = true)
        albumText = infoText(13f, bold = false).apply { alpha = 0.85f }
        info.addView(titleText, LinearLayout.LayoutParams(-1, -2))
        info.addView(albumText, LinearLayout.LayoutParams(-1, -2))
        val infoWidth = ((resources.displayMetrics.widthPixels - frameView.bottomTabBottom) / 2f - edge - unit)
            .roundToInt().coerceAtLeast(dp(120))
        root.addView(info, FrameLayout.LayoutParams(
            infoWidth, frameView.bottomTabHeight.roundToInt(), Gravity.BOTTOM or Gravity.END
        ).apply { setMargins(0, 0, edge, side) })

        setContentView(root)
        refreshAll()
    }

    private fun accentButton(kind: IconButton.Kind, ring: Boolean) =
        IconButton(this, kind).also {
            it.filled = false
            it.ring = ring
            accentButtons.add(it)
        }

    private fun infoText(size: Float, bold: Boolean) = TextView(this).apply {
        textSize = size
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        gravity = Gravity.END
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setShadowLayer(dpf(3f), 0f, dpf(1f), 0xCC000000.toInt())
    }

    private fun slotColumn(first: Int, cell: Int, unit: Int): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        for (i in first until first + 3) {
            val slot = FrameLayout(this)
            slot.setOnClickListener { onSlotClick(i) }
            slot.setOnLongClickListener { onSlotLongClick(i); true }
            slotViews.add(slot)
            col.addView(slot, LinearLayout.LayoutParams(cell, cell).apply {
                setMargins(0, unit / 2, 0, unit / 2)
            })
        }
        return col
    }

    // ------------------------------------------------------------------ atualização

    private fun refreshAll() {
        if (!::frameView.isInitialized) return
        val st = StyleStore.load(this)
        frameView.frameColor = st.frameColor
        frameView.lineColor = st.frameLineColor
        frameView.invalidate()

        clockText.setTextColor(st.clockColor)
        speedText.setTextColor(st.speedColor)
        speedUnit.setTextColor(st.speedColor)
        for (b in accentButtons) {
            b.colorOverride = st.launcherButtonColor
            b.invalidate()
        }
        titleText.setTextColor(st.launcherTextColor)
        albumText.setTextColor(st.launcherTextColor)
        visualizer.barColor = st.visualizerColor
        applyFullscreen()

        loadBackground()
        refreshSlots(st)
        refreshMedia()
        requestMissingPermissions(st)
        updateSpeedState()
        updateVisualizerState()
    }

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

    private fun refreshMedia() {
        if (!::titleText.isInitialized) return
        val np = MediaHub.displayState(this)
        if (np.hasMedia) {
            titleText.text = np.title ?: "Sem título"
            albumText.text = np.album ?: np.artist ?: ""
        } else {
            titleText.text = "Nada tocando"
            albumText.text = ""
        }
        playButton.playing = np.isPlaying
    }

    private fun loadBackground() {
        val key = if (LauncherPrefs.hasBackground(this))
            "img:" + java.io.File(filesDir, "launcher_bg.jpg").lastModified() else "none"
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
            slot.background = GradientDrawable().apply {
                setColor(WidgetRenderer.tint(st.frameColor, 0, 0.85f))
                cornerRadius = dpf(18f)
                setStroke(dp(2), st.frameLineColor)
            }
            val cn = LauncherPrefs.slot(this, i)
            val info = cn?.let { try { pm.getActivityInfo(it, 0) } catch (_: Exception) { null } }
            if (info != null) {
                slot.contentDescription = info.loadLabel(pm)
                slot.addView(ImageView(this).apply { setImageDrawable(info.loadIcon(pm)) },
                    FrameLayout.LayoutParams(-1, -1).apply { setMargins(dp(9), dp(9), dp(9), dp(9)) })
            } else {
                slot.contentDescription = "Adicionar atalho"
                slot.addView(IconButton(this, IconButton.Kind.PLUS).apply {
                    filled = false
                    isClickable = false
                    colorOverride = st.frameLineColor
                }, FrameLayout.LayoutParams(-1, -1).apply { setMargins(dp(14), dp(14), dp(14), dp(14)) })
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

    // ------------------------------------------------------------------ velocidade

    private fun updateSpeedState() {
        val show = StyleStore.load(this).showSpeed
        speedBox.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) {
            stopSpeed()
            return
        }
        if (speedRunning) return
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return
        }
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
        // Medidas padronizadas (dp)
        private const val UNIT_DP = 16      // espaçamento padrão
        private const val CELL_DP = 60      // atalhos e células dos cantos
        private const val POWER_DP = 40     // botão desligar tela
        private const val GEAR_DP = 32      // botão configurações (pequeno)
        private const val BUTTON_DP = 52    // botões de controle
        private const val PLAY_DP = 64      // botão play/pausa
        private const val VISUALIZER_DP = 96 // altura do visualizador

        private const val REQ_PICK = 100
        private const val REQ_PERMS = 1
    }
}
