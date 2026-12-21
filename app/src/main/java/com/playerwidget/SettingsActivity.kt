package com.playerwidget

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.min

/** Tela aberta pela engrenagem do widget (ou pelo ícone do app). */
class SettingsActivity : Activity() {

    private lateinit var st: WidgetStyle
    private lateinit var preview: ImageView
    private lateinit var accessText: TextView
    private lateinit var diagText: TextView

    private val palette = intArrayOf(
        0xFF000000.toInt(), 0xFF101418.toInt(), 0xFF26313B.toInt(), 0xFF455A64.toInt(),
        0xFF9E9E9E.toInt(), 0xFFFFFFFF.toInt(), 0xFF3D7BFF.toInt(), 0xFF00BCD4.toInt(),
        0xFF1DB954.toInt(), 0xFFFFA000.toInt(), 0xFFFFC107.toInt(), 0xFFFF5722.toInt(), 0xFFE91E63.toInt(),
        0xFF9C27B0.toInt(), 0xFF795548.toInt()
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        st = StyleStore.load(this)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        CarBluetooth.start(this)
        refreshAccess()
        if (MediaHub.hasNotificationAccess(this)) {
            try {
                NotificationListenerService.requestRebind(
                    ComponentName(this, MediaListenerService::class.java)
                )
            } catch (_: Exception) {
            }
        }
        renderPreview()
        WidgetUpdater.updateAll(this)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // -------------------------------------------------------------------- UI

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(32))
        }

        // Prévia ao vivo, sobre um fundo "de papel de parede" para ver a transparência
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3A6073.toInt(), 0xFF16222A.toInt())
            ).apply { cornerRadius = dp(12).toFloat() }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
                if (r - l != oldR - oldL || b - t != oldB - oldT) renderPreview()
            }
        }
        root.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)))

        root.addView(Button(this).apply {
            text = "Adicionar widget à tela inicial"
            setOnClickListener { pinWidget() }
        })

        root.addView(header("Informações da música"))
        accessText = TextView(this).apply { textSize = 14f }
        root.addView(accessText)
        diagText = TextView(this).apply {
            textSize = 12f
            setTextColor(0xFFAAB4BE.toInt())
            setPadding(0, dp(6), 0, dp(6))
        }
        root.addView(diagText)
        root.addView(Button(this).apply {
            text = "Abrir acesso às notificações"
            setOnClickListener { openAccess() }
        })

        root.addView(carBluetoothSection())
        root.addView(launcherSection())

        root.addView(header("Tamanho"))
        root.addView(slider("Tamanho dos botões", 50, 130, st.buttonScale) {
            st = st.copy(buttonScale = it)
        })
        root.addView(slider("Arredondamento dos cantos", 0, 50, st.cornerRadius) {
            st = st.copy(cornerRadius = it)
        })

        root.addView(header("Posição (ajuste fino dentro da área do widget)"))
        root.addView(slider("Horizontal (− esquerda / + direita)", -150, 150, st.offsetX, " dp") {
            st = st.copy(offsetX = it)
        })
        root.addView(slider("Vertical (− cima / + baixo)", -150, 150, st.offsetY, " dp") {
            st = st.copy(offsetY = it)
        })

        root.addView(header("Transparência"))
        root.addView(slider("Transparência do fundo", 0, 100, st.bgTransparency) {
            st = st.copy(bgTransparency = it)
        })
        root.addView(slider("Transparência dos botões", 0, 100, st.buttonTransparency) {
            st = st.copy(buttonTransparency = it)
        })
        root.addView(slider("Transparência dos ícones", 0, 90, st.iconTransparency) {
            st = st.copy(iconTransparency = it)
        })

        root.addView(header("Cores"))
        root.addView(colorRow("Fundo", st.bgColor) { st = st.copy(bgColor = it) })
        root.addView(colorRow("Botões e painel", st.buttonColor) { st = st.copy(buttonColor = it) })
        root.addView(colorRow("Botão Play/Pausa", st.accentColor) { st = st.copy(accentColor = it) })
        root.addView(colorRow("Ícones", st.iconColor) { st = st.copy(iconColor = it) })
        root.addView(colorRow("Texto", st.textColor) { st = st.copy(textColor = it) })

        root.addView(header("Exibição"))
        root.addView(toggle("Mostrar capa do álbum", st.showArt) { st = st.copy(showArt = it) })
        root.addView(toggle("Mostrar nome do álbum", st.showAlbum) { st = st.copy(showAlbum = it) })

        root.addView(Button(this).apply {
            text = "Restaurar padrão"
            setOnClickListener {
                st = WidgetStyle()
                commit()
                buildUi()
            }
        })

        setContentView(ScrollView(this).apply { addView(root) })
        refreshAccess()
    }

    /** Opções do launcher: imagem de fundo e definir como tela inicial. */
    private fun launcherSection(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(header("Launcher (tela inicial)"))
        box.addView(TextView(this).apply {
            textSize = 13f
            text = "O Player Launcher usa as mesmas cores e transparências do player. " +
                "Para usá-lo, defina-o como tela inicial padrão."
        })
        box.addView(colorRow("Cor da moldura", st.frameColor) { st = st.copy(frameColor = it) })
        box.addView(colorRow("Cor da linha da moldura", st.frameLineColor) { st = st.copy(frameLineColor = it) })
        box.addView(colorRow("Cor dos botões, relógio e velocidade", st.launcherButtonColor) {
            st = st.copy(launcherButtonColor = it)
        })
        box.addView(toggle("Mostrar velocidade (GPS)", st.showSpeed) { st = st.copy(showSpeed = it) })
        box.addView(Button(this).apply {
            text = "Escolher imagem de fundo"
            setOnClickListener {
                val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                try {
                    startActivityForResult(Intent.createChooser(i, "Escolher imagem"), REQ_BG)
                } catch (_: Exception) {
                    Toast.makeText(this@SettingsActivity, "Nenhum app de imagens encontrado", Toast.LENGTH_LONG).show()
                }
            }
        })
        box.addView(Button(this).apply {
            text = "Remover imagem de fundo"
            setOnClickListener {
                LauncherPrefs.clearBackground(this@SettingsActivity)
                Toast.makeText(this@SettingsActivity, "Imagem removida", Toast.LENGTH_SHORT).show()
            }
        })
        box.addView(Button(this).apply {
            text = "Definir como tela inicial padrão"
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                } catch (_: Exception) {
                    // Sem a tela de "Apps padrão": pressionar Home mostra a escolha
                    startActivity(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        })
        return box
    }

    @Deprecated("Usa startActivityForResult por compatibilidade com Android 8")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_BG && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val ok = LauncherPrefs.setBackground(this, uri)
            Toast.makeText(
                this,
                if (ok) "Imagem de fundo definida" else "Não foi possível usar essa imagem",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    /** Escolha de como os botões comandam o celular quando a música vem pelo Bluetooth da central. */
    private fun carBluetoothSection(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(header("Controle pelo Bluetooth (central multimídia)"))
        box.addView(TextView(this).apply {
            textSize = 13f
            text = "Com a música tocando no celular, toque em \"Testar\" em cada opção. " +
                "Escolha \"Usar\" na que fizer a música avançar."
        })
        val labels = mutableListOf<TextView>()
        fun refresh() {
            val cur = CarBluetooth.method(this)
            labels.forEachIndexed { i, tv ->
                tv.text = (if (i == cur) "✓ " else "") + CarBluetooth.METHOD_NAMES[i]
                tv.typeface = if (i == cur) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }
        for (m in CarBluetooth.METHOD_NAMES.indices) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(4), 0, dp(4))
            }
            val tv = TextView(this).apply { textSize = 14f }
            labels.add(tv)
            row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Button(this).apply {
                text = "Testar ⏭"
                setOnClickListener {
                    val ok = CarBluetooth.send(this@SettingsActivity, CarBluetooth.Cmd.NEXT, m)
                    Toast.makeText(
                        this@SettingsActivity,
                        if (ok) "Comando enviado. A música avançou?" else "Esta opção não está disponível agora",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            })
            row.addView(Button(this).apply {
                text = "Usar"
                setOnClickListener {
                    CarBluetooth.setMethod(this@SettingsActivity, m)
                    refresh()
                }
            })
            box.addView(row)
        }
        refresh()
        return box
    }

    private fun header(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(0xFF5C93FF.toInt())
        setPadding(0, dp(20), 0, dp(4))
    }

    private fun slider(
        label: String, lo: Int, hi: Int, value: Int,
        unit: String = "%", onChange: (Int) -> Unit
    ): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val tv = TextView(this).apply { text = "$label: $value$unit"; textSize = 15f }
        val sb = SeekBar(this).apply {
            this.max = hi
            this.min = lo
            progress = value
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, fromUser: Boolean) {
                    tv.text = "$label: $v$unit"
                    onChange(v)
                    renderPreview()
                }

                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) = commit()
            })
        }
        box.addView(tv)
        box.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return box
    }

    private fun colorRow(label: String, current: Int, onPick: (Int) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        box.addView(TextView(this).apply { text = label; textSize = 15f })

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val swatches = mutableListOf<Pair<View, Int>>()
        var selected = current
        fun repaint() {
            for ((v, col) in swatches) v.background = swatch(col, col == selected)
        }
        for (col in palette) {
            val v = View(this)
            v.setOnClickListener {
                selected = col
                repaint()
                onPick(col)
                commit()
            }
            swatches.add(v to col)
            row.addView(v, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(10) })
        }
        repaint()
        box.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
        return box
    }

    private fun swatch(color: Int, selected: Boolean) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        val ring = if (Color.luminance(color) > 0.5f) Color.BLACK else Color.WHITE
        if (selected) setStroke(dp(4), ring) else setStroke(dp(1), 0x66FFFFFF)
    }

    private fun toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) =
        Switch(this).apply {
            text = label
            textSize = 15f
            isChecked = value
            setPadding(0, dp(10), 0, dp(10))
            setOnCheckedChangeListener { _, checked ->
                onChange(checked)
                commit()
            }
        }

    // ---------------------------------------------------------------- lógica

    private fun commit() {
        StyleStore.save(this, st)
        renderPreview()
        WidgetUpdater.updateAll(this)
    }

    private fun renderPreview() {
        if (!::preview.isInitialized) return
        val aw = preview.width - preview.paddingLeft - preview.paddingRight
        val ah = preview.height - preview.paddingTop - preview.paddingBottom
        if (aw <= 0 || ah <= 0) return
        val w = min(aw, (ah * 2.6f).toInt())   // proporção típica de um widget 5x2
        val np = MediaHub.nowPlaying.takeIf { it.hasMedia }
            ?: NowPlaying("Nome da música", "Nome do artista", "Nome do álbum", null, true)
        preview.setImageBitmap(WidgetRenderer.render(w, ah, st, np, WidgetStatus.OK))
    }

    private fun refreshAccess() {
        if (!::accessText.isInitialized) return
        if (::diagText.isInitialized) {
            val svc = if (MediaHub.listenerConnected) "conectado" else "NÃO conectado (reinicie o aparelho ou desligue e ligue o acesso)"
            val bt = CarBluetooth.nowPlaying
            val btLine = CarBluetooth.status +
                (if (bt.hasMedia) " — ${bt.title ?: ""} / ${bt.artist ?: ""}" else "")
            diagText.text = "Diagnóstico\nServiço: $svc\n" +
                MediaHub.debugInfo.ifBlank { "Sessões encontradas: nenhuma" } + "\n" + btLine
        }
        accessText.text = if (MediaHub.hasNotificationAccess(this))
            "✓ Acesso liberado: o widget mostra a música, o artista e a capa."
        else
            "✗ Acesso não liberado: os botões funcionam, mas o nome da música e a capa não aparecem."
    }

    /** Pede ao launcher para colocar o widget na tela inicial (Android 8.0+). */
    private fun pinWidget() {
        val mgr = getSystemService(AppWidgetManager::class.java)
        val provider = ComponentName(this, PlayerWidgetProvider::class.java)
        val supported = try {
            mgr != null && mgr.isRequestPinAppWidgetSupported
        } catch (_: Exception) {
            false
        }
        val requested = supported && try {
            mgr!!.requestPinAppWidget(provider, null, null)
        } catch (_: Exception) {
            false
        }
        if (requested) {
            Toast.makeText(this, "Confirme na janela que aparecer na tela", Toast.LENGTH_LONG).show()
        } else {
            AlertDialog.Builder(this)
                .setTitle("Launcher não permite")
                .setMessage(
                    "O launcher desta tela não aceita adicionar widgets por aplicativos.\n\n" +
                        "Opções: instalar um launcher com suporte a widgets (ex.: Nova Launcher) " +
                        "ou usar a janela flutuante do player."
                )
                .setPositiveButton("OK", null)
                .show()
        }
    }

    private fun openAccess() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Exception) {
            AlertDialog.Builder(this)
                .setTitle("Tela não encontrada")
                .setMessage(
                    "Este aparelho não tem a tela de acesso às notificações.\n\n" +
                        "Conecte pelo ADB e rode:\n\n" +
                        "adb shell cmd notification allow_listener " +
                        "com.playerwidget/com.playerwidget.MediaListenerService\n\n" +
                        "Os botões funcionam mesmo sem esse acesso; só as informações da música não aparecem."
                )
                .setPositiveButton("OK", null)
                .show()
        }
    }

    companion object {
        private const val REQ_BG = 7
    }
}
