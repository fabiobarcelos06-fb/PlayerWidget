package com.playerwidget

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Tela inicial da central: player, velocímetro (GPS), relógio e data,
 * atalhos de apps e botões "Apps" e "Configurações", sobre a imagem escolhida.
 */
class LauncherActivity : Activity() {

    private lateinit var background: ImageView
    private lateinit var player: PlayerView
    private lateinit var speedText: TextView
    private lateinit var dockRow: LinearLayout
    private val cards = mutableListOf<View>()
    private val texts = mutableListOf<TextView>()

    private var locationManager: LocationManager? = null
    private var lastLocation: Location? = null
    private var bgShownFor = ""

    private val bus = Runnable { applyStyle(); loadBackground(); buildDock() }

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
        buildUi()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), REQ_LOCATION)
        }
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
        applyStyle()
        loadBackground()
        buildDock()
        player.refresh()
        startSpeed()
    }

    override fun onPause() {
        UiBus.remove(bus)
        stopSpeed()
        super.onPause()
    }

    /** Botão "voltar" não sai da tela inicial. */
    @Deprecated("Tela inicial")
    override fun onBackPressed() {}

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        if (code == REQ_LOCATION) startSpeed()
    }

    // ------------------------------------------------------------------ tela

    private fun buildUi() {
        cards.clear()
        texts.clear()
        val landscape = resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT

        val root = FrameLayout(this).apply { setBackgroundColor(0xFF0B0F14.toInt()) }
        background = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        root.addView(background, FrameLayout.LayoutParams(-1, -1))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(10))
        }
        root.addView(content, FrameLayout.LayoutParams(-1, -1))

        player = PlayerView(this)
        val speedCard = buildSpeedCard()
        val clockCard = buildClockCard()

        if (landscape) {
            // [ player ][ velocidade ][ relógio ]
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            top.addView(player, LinearLayout.LayoutParams(0, -1, 1.5f).apply { marginEnd = dp(12) })
            top.addView(speedCard, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(12) })
            top.addView(clockCard, LinearLayout.LayoutParams(0, -1, 1f))
            content.addView(top, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(speedCard, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(12) })
            row.addView(clockCard, LinearLayout.LayoutParams(0, -1, 1f))
            content.addView(row, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(12) })
            content.addView(player, LinearLayout.LayoutParams(-1, 0, 1f))
        }

        // Dock de atalhos
        dockRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val dockScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(dockRow, FrameLayout.LayoutParams(-2, -1))
        }
        cards.add(dockScroll)
        content.addView(dockScroll, LinearLayout.LayoutParams(-1, dp(104)).apply { topMargin = dp(12) })

        setContentView(root)
        applyStyle()
        buildDock()
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        cards.add(this)
    }

    private fun text(size: Float, bold: Boolean = false): TextView = TextView(this).apply {
        textSize = size
        gravity = Gravity.CENTER
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setShadowLayer(dpf(3f), 0f, dpf(1f), 0x99000000.toInt())
        texts.add(this)
    }

    private fun buildSpeedCard(): View {
        val c = card()
        c.addView(text(15f).apply { text = "Velocidade" })
        speedText = text(64f, bold = true).apply { text = "--" }
        c.addView(speedText)
        c.addView(text(16f).apply { text = "km/h" })
        return c
    }

    private fun buildClockCard(): View {
        val c = card()
        val time = TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            textSize = 60f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setShadowLayer(dpf(3f), 0f, dpf(1f), 0x99000000.toInt())
        }
        val date = TextClock(this).apply {
            format24Hour = "EEE, d 'de' MMM"
            format12Hour = "EEE, d 'de' MMM"
            textSize = 18f
            gravity = Gravity.CENTER
            setShadowLayer(dpf(3f), 0f, dpf(1f), 0x99000000.toInt())
        }
        texts.add(time)
        texts.add(date)
        c.addView(time)
        c.addView(date)
        return c
    }

    /** Cores e transparências vêm das mesmas configurações do player. */
    private fun applyStyle() {
        val st = StyleStore.load(this)
        val bg = WidgetRenderer.tint(st.bgColor, st.bgTransparency)
        for (v in cards) {
            v.background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dpf(18f)
            }
        }
        for (t in texts) t.setTextColor(st.textColor)
        if (::player.isInitialized) player.refresh()
    }

    private fun loadBackground() {
        val key = if (LauncherPrefs.hasBackground(this))
            "img:" + java.io.File(filesDir, "launcher_bg.jpg").lastModified() else "none"
        if (key == bgShownFor) return
        bgShownFor = key
        val dm = resources.displayMetrics
        val bmp = LauncherPrefs.loadBackground(this, dm.widthPixels, dm.heightPixels)
        if (bmp != null) {
            background.setImageBitmap(bmp)
        } else {
            background.setImageDrawable(
                GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(0xFF1C2833.toInt(), 0xFF0B0F14.toInt())
                )
            )
        }
    }

    // ------------------------------------------------------------------ dock

    private fun buildDock() {
        if (!::dockRow.isInitialized) return
        dockRow.removeAllViews()
        val st = StyleStore.load(this)
        val pm = packageManager
        for (cn in LauncherPrefs.favorites(this)) {
            val (label, icon) = try {
                val ai = pm.getActivityInfo(cn, 0)
                ai.loadLabel(pm).toString() to ai.loadIcon(pm)
            } catch (_: Exception) {
                continue
            }
            dockRow.addView(dockItem(label, st.textColor, {
                setImageDrawable(icon)
            }, onClick = { LauncherPrefs.launch(this, cn) }, onLong = { askRemove(cn, label) }))
        }
        dockRow.addView(dockItem("Apps", st.textColor, {
            setImageBitmap(appsIcon(st.iconColor))
        }, onClick = { startActivity(Intent(this, AppDrawerActivity::class.java)) }, onLong = null))
        dockRow.addView(dockItem("Configurações", st.textColor, {
            setImageBitmap(gearIcon(st.iconColor))
        }, onClick = { startActivity(Intent(this, SettingsActivity::class.java)) }, onLong = null))
    }

    private fun dockItem(
        label: String,
        textColor: Int,
        setIcon: ImageView.() -> Unit,
        onClick: () -> Unit,
        onLong: (() -> Unit)?
    ): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(2), dp(10), dp(2))
            isClickable = true
            background = getDrawable(android.R.drawable.list_selector_background)
            setOnClickListener { onClick() }
            if (onLong != null) setOnLongClickListener { onLong(); true }
        }
        box.addView(ImageView(this).apply { setIcon() }, LinearLayout.LayoutParams(dp(54), dp(54)))
        box.addView(TextView(this).apply {
            text = label
            textSize = 12f
            maxLines = 1
            setTextColor(textColor)
            gravity = Gravity.CENTER
            setShadowLayer(dpf(2f), 0f, dpf(1f), 0x99000000.toInt())
        }, LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
        return box
    }

    private fun askRemove(cn: ComponentName, label: String) {
        AlertDialog.Builder(this)
            .setMessage("Remover \"$label\" dos atalhos?")
            .setPositiveButton("Remover") { _, _ -> LauncherPrefs.toggleFavorite(this, cn) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun appsIcon(color: Int): Bitmap {
        val s = dp(54)
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val step = s / 4f
        for (i in 1..3) for (j in 1..3) c.drawCircle(step * i, step * j, s * 0.07f, p)
        return b
    }

    private fun gearIcon(color: Int): Bitmap {
        val s = dp(54)
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        WidgetRenderer.drawGear(Canvas(b), s / 2f, s / 2f, s * 0.36f, p)
        return b
    }

    // ------------------------------------------------------------------ velocímetro

    private fun startSpeed() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            speedText.text = "--"
            return
        }
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        locationManager = lm
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locationListener)
        } catch (_: Exception) {
            speedText.text = "--"
        }
    }

    private fun stopSpeed() {
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: Exception) {
        }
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

    companion object {
        private const val REQ_LOCATION = 1
    }
}
