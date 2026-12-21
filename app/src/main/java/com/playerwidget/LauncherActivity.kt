package com.playerwidget

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Tela inicial da central (Player Launcher).
 *
 *  ┌──────────────────────────────────────────────┐
 *  │ ⏻                 12:34                    ⚙ │
 *  │                  seg, 21 dez                  │
 *  │ [app]                                         │
 *  │ [app]          (imagem de fundo)              │
 *  │ [app]                                         │
 *  │        Vol- ⏮  ▶  ⏭ Vol+        Faixa         │
 *  │                                  Álbum        │
 *  └──────────────────────────────────────────────┘
 */
class LauncherActivity : Activity() {

    private lateinit var frame: FrameLayout
    private lateinit var background: ImageView
    private lateinit var border: View
    private lateinit var titleText: TextView
    private lateinit var albumText: TextView
    private val buttons = mutableListOf<IconButton>()
    private lateinit var playButton: IconButton
    private val slotViews = mutableListOf<FrameLayout>()
    private val texts = mutableListOf<TextView>()
    private var bgShownFor = ""

    private val bus = Runnable { refreshAll() }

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
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        UiBus.add(bus)
        CarBluetooth.start(this)
        refreshAll()
    }

    override fun onPause() {
        UiBus.remove(bus)
        super.onPause()
    }

    /** "Voltar" não sai da tela inicial. */
    @Deprecated("Tela inicial")
    override fun onBackPressed() {}

    // ------------------------------------------------------------------ montagem

    private fun buildUi() {
        buttons.clear()
        slotViews.clear()
        texts.clear()

        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }

        // Moldura: imagem de fundo com cantos arredondados + borda
        frame = FrameLayout(this)
        root.addView(frame, FrameLayout.LayoutParams(-1, -1).apply {
            setMargins(dp(8), dp(8), dp(8), dp(8))
        })
        val radius = dpf(22f)
        frame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        frame.clipToOutline = true

        background = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF000000.toInt())
        }
        frame.addView(background, FrameLayout.LayoutParams(-1, -1))

        // Escurece a parte de baixo para o texto e os botões ficarem legíveis
        frame.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xB3000000.toInt(), 0x00000000)
            )
        }, FrameLayout.LayoutParams(-1, dp(150), Gravity.BOTTOM))

        // Toque longo no fundo abre todos os apps
        frame.isLongClickable = true
        frame.setOnLongClickListener { openAllApps(); true }

        // ---- topo esquerdo: desligar a tela
        val power = iconButton(IconButton.Kind.POWER, filled = true)
        power.setOnClickListener { startActivity(Intent(this, ScreenOffActivity::class.java)) }
        power.contentDescription = "Desligar a tela"
        frame.addView(power, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.START).apply {
            setMargins(dp(14), dp(14), 0, 0)
        })

        // ---- topo direito: configurações (pequeno)
        val gear = iconButton(IconButton.Kind.GEAR, filled = false)
        gear.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        gear.contentDescription = getString(R.string.cd_settings)
        frame.addView(gear, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(16), dp(16), 0)
        })

        // ---- topo centro: relógio e data (toque abre todos os apps)
        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setOnClickListener { openAllApps() }
        }
        clockBox.addView(TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            textSize = 52f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
            shadow(this)
        })
        clockBox.addView(TextClock(this).apply {
            format24Hour = "EEEE, d 'de' MMMM"
            format12Hour = "EEEE, d 'de' MMMM"
            textSize = 15f
            gravity = Gravity.CENTER
            shadow(this)
        })
        frame.addView(clockBox, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(6)
        })

        // ---- lateral esquerda: 3 atalhos
        val slots = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        for (i in 0 until LauncherPrefs.SLOT_COUNT) {
            val slot = FrameLayout(this)
            slot.setOnClickListener { onSlotClick(i) }
            slot.setOnLongClickListener { onSlotLongClick(i); true }
            slotViews.add(slot)
            slots.addView(slot, LinearLayout.LayoutParams(dp(68), dp(68)).apply {
                setMargins(0, dp(7), 0, dp(7))
            })
        }
        frame.addView(slots, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            leftMargin = dp(16)
        })

        // ---- base: [espaço] [Vol- ⏮ ▶ ⏭ Vol+] [faixa / álbum]
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(dp(16), 0, dp(20), dp(16))
        }
        bottom.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun control(kind: IconButton.Kind, size: Int, action: () -> Unit): IconButton {
            val b = iconButton(kind, filled = true)
            b.setOnClickListener {
                action()
                b.postDelayed({ refreshMedia() }, 400)
                b.postDelayed({ refreshMedia() }, 1200)
            }
            controls.addView(b, LinearLayout.LayoutParams(dp(size), dp(size)).apply {
                setMargins(dp(7), 0, dp(7), 0)
            })
            return b
        }
        control(IconButton.Kind.VOL_DOWN, 54) { MediaActions.volume(this, up = false) }
        control(IconButton.Kind.PREV, 58) { MediaActions.previous(this) }
        playButton = control(IconButton.Kind.PLAY_PAUSE, 72) { MediaActions.playPause(this) }
        playButton.accent = true
        control(IconButton.Kind.NEXT, 58) { MediaActions.next(this) }
        control(IconButton.Kind.VOL_UP, 54) { MediaActions.volume(this, up = true) }
        bottom.addView(controls, LinearLayout.LayoutParams(-2, -2))

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END or Gravity.BOTTOM
            setOnClickListener { openPlayerApp() }
        }
        titleText = text(19f, bold = true)
        albumText = text(14f, bold = false).apply { alpha = 0.8f }
        info.addView(titleText, LinearLayout.LayoutParams(-1, -2))
        info.addView(albumText, LinearLayout.LayoutParams(-1, -2))
        bottom.addView(info, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(16) })

        frame.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        // Moldura por cima de tudo (não recebe toques)
        border = View(this).apply { isClickable = false; isFocusable = false }
        frame.addView(border, FrameLayout.LayoutParams(-1, -1))

        setContentView(root)
        refreshAll()
    }

    private fun iconButton(kind: IconButton.Kind, filled: Boolean) =
        IconButton(this, kind).also {
            it.filled = filled
            buttons.add(it)
        }

    private fun text(size: Float, bold: Boolean) = TextView(this).apply {
        textSize = size
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        gravity = Gravity.END
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        shadow(this)
    }

    private fun shadow(t: TextView) {
        t.setShadowLayer(dpf(3f), 0f, dpf(1f), 0xB3000000.toInt())
        texts.add(t)
    }

    // ------------------------------------------------------------------ atualização

    private fun refreshAll() {
        val st = StyleStore.load(this)
        for (t in texts) t.setTextColor(st.textColor)
        border.background = GradientDrawable().apply {
            setColor(0x00000000)
            cornerRadius = dpf(22f)
            setStroke(dp(3), WidgetRenderer.tint(st.accentColor, 0, 0.85f))
        }
        for (b in buttons) b.invalidate()
        loadBackground()
        refreshSlots()
        refreshMedia()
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

    private fun refreshSlots() {
        val st = StyleStore.load(this)
        val pm = packageManager
        slotViews.forEachIndexed { i, slot ->
            slot.removeAllViews()
            slot.background = GradientDrawable().apply {
                setColor(WidgetRenderer.tint(st.buttonColor, st.buttonTransparency))
                cornerRadius = dpf(16f)
            }
            val cn = LauncherPrefs.slot(this, i)
            val icon = cn?.let { try { pm.getActivityInfo(it, 0).loadIcon(pm) } catch (_: Exception) { null } }
            if (icon != null) {
                slot.contentDescription = try { pm.getActivityInfo(cn!!, 0).loadLabel(pm) } catch (_: Exception) { null }
                slot.addView(ImageView(this).apply { setImageDrawable(icon) },
                    FrameLayout.LayoutParams(-1, -1).apply { setMargins(dp(9), dp(9), dp(9), dp(9)) })
            } else {
                slot.contentDescription = "Adicionar atalho"
                slot.addView(IconButton(this, IconButton.Kind.PLUS).apply {
                    filled = false
                    isClickable = false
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
        private const val REQ_PICK = 100
    }
}
