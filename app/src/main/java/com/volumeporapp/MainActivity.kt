package com.volumeporapp

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import rikka.shizuku.Shizuku

class MainActivity : Activity() {

    private val shizukuPkg = "moe.shizuku.privileged.api"
    private val reqShizuku = 42

    private lateinit var statusText: TextView
    private lateinit var shizukuButton: Button
    private lateinit var deviceText: TextView
    private lateinit var profileSpinner: Spinner
    private lateinit var appsBox: LinearLayout
    private lateinit var batteryButton: Button

    private var editingProfile: String = Store.DEFAULT_PROFILE
    private var shownApps: Set<String> = emptySet()
    private var shownProfiles: List<String> = emptyList()
    private var lastProfile: String = ""

    private val engineListener: () -> Unit = { refreshHeader() }
    private val permListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        runOnUiThread { Engine.requestApply(); refreshHeader() }
    }

    // ---------- ciclo de vida ----------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        editingProfile = Engine.currentProfile
        lastProfile = Engine.currentProfile
        setContentView(buildUi())
        askAndroidPermissions()
        VolumeService.start(this)
        Shizuku.addRequestPermissionResultListener(permListener)
    }

    override fun onResume() {
        super.onResume()
        Engine.addListener(engineListener)
        Engine.refreshProfile()
        refreshHeader()
        rebuildApps()
    }

    override fun onPause() {
        Engine.removeListener(engineListener)
        super.onPause()
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener)
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        VolumeService.start(this)
        Engine.refreshProfile()
    }

    private fun askAndroidPermissions() {
        val need = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) need.add(Manifest.permission.BLUETOOTH_CONNECT)
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
    }

    // ---------- tela ----------
    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(24))
        }

        root.addView(text("Volume por App", 24f, Color.WHITE, bold = true))
        root.addView(text("Cada app com o seu volume, salvo para cada dispositivo.", 14f, MUTED).also {
            (it.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = dp(12)
        })

        // Cartão de status
        val statusCard = card()
        statusText = text("", 14f, Color.WHITE)
        shizukuButton = button("") { onShizukuButton() }
        deviceText = text("", 15f, ACCENT, bold = true)
        statusCard.addView(text("Status", 12f, MUTED))
        statusCard.addView(statusText)
        statusCard.addView(shizukuButton)
        statusCard.addView(space(10))
        statusCard.addView(text("Tocando por agora", 12f, MUTED))
        statusCard.addView(deviceText)
        root.addView(statusCard)

        // Cartão do perfil
        val profileCard = card()
        profileCard.addView(text("Editando o perfil", 12f, MUTED))
        profileSpinner = Spinner(this, Spinner.MODE_DROPDOWN)
        profileSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val chosen = shownProfiles.getOrNull(pos) ?: return
                if (chosen != editingProfile) {
                    editingProfile = chosen
                    rebuildApps(force = true)
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        profileCard.addView(profileSpinner)
        profileCard.addView(text(
            "Os perfis aparecem sozinhos quando você conecta um Bluetooth (carro, fone, caixa). " +
                "Os volumes são uma porcentagem do volume de mídia do celular.", 12f, MUTED
        ))
        val profileButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        profileButtons.addView(button("Excluir perfil") { confirmDeleteProfile() }, weight())
        profileButtons.addView(button("Zerar ajustes") { resetProfile() }, weight())
        profileCard.addView(profileButtons)
        root.addView(profileCard)

        // Lista de apps
        val appsCard = card()
        appsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        appsCard.addView(appsBox)
        appsCard.addView(button("+ Adicionar app") { pickApp() })
        appsCard.addView(text(
            "Apps que tocarem áudio entram na lista sozinhos. Toque e segure um app para tirá-lo.",
            12f, MUTED
        ))
        root.addView(appsCard)

        // Bateria
        batteryButton = button("Liberar o app na economia de bateria") { openBattery() }
        root.addView(batteryButton)

        return ScrollView(this).apply {
            setBackgroundColor(BG)
            addView(root)
        }
    }

    private fun refreshHeader() {
        val running = Engine.shizukuRunning()
        val granted = Engine.shizukuGranted()
        val installed = isInstalled(shizukuPkg)
        statusText.text = when {
            !installed -> "O Shizuku não está instalado. Ele é necessário para mudar o volume dos outros apps."
            !running -> "O Shizuku está instalado, mas não está ativo. Abra ele e toque em Iniciar (depuração sem fio)."
            !granted -> "O Shizuku está ativo. Falta autorizar este app."
            else -> Engine.status
        }
        shizukuButton.visibility = if (installed && running && granted) View.GONE else View.VISIBLE
        shizukuButton.text = when {
            !installed -> "Baixar o Shizuku"
            !running -> "Abrir o Shizuku"
            else -> "Autorizar no Shizuku"
        }
        deviceText.text = Engine.currentProfile

        val pm = getSystemService(PowerManager::class.java)
        batteryButton.visibility =
            if (pm.isIgnoringBatteryOptimizations(packageName)) View.GONE else View.VISIBLE

        // Se o dispositivo mudou, passa a editar o perfil novo.
        if (Engine.currentProfile != lastProfile) {
            lastProfile = Engine.currentProfile
            editingProfile = Engine.currentProfile
            rebuildApps(force = true)
        } else if (Store.apps() != shownApps || Store.profiles() != shownProfiles) {
            rebuildApps(force = true)
        }
    }

    private fun rebuildProfiles() {
        shownProfiles = Store.profiles()
        if (editingProfile !in shownProfiles) editingProfile = Store.DEFAULT_PROFILE
        val labels = shownProfiles.map { if (it == Engine.currentProfile) "$it  (conectado)" else it }
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getView(position, convertView, parent) as TextView).apply {
                    setTextColor(Color.WHITE); textSize = 17f
                }
        }
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        profileSpinner.adapter = adapter
        profileSpinner.setSelection(shownProfiles.indexOf(editingProfile).coerceAtLeast(0))
    }

    private fun rebuildApps(force: Boolean = false) {
        val apps = Store.apps()
        if (!force && apps == shownApps && Store.profiles() == shownProfiles) return
        rebuildProfiles()
        shownApps = apps
        appsBox.removeAllViews()

        val pm = packageManager
        val rows = apps.mapNotNull { pkg ->
            try {
                val info = pm.getApplicationInfo(pkg, 0)
                Triple(pkg, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info))
            } catch (_: Exception) { null }
        }.sortedBy { it.second.lowercase() }

        if (rows.isEmpty()) {
            appsBox.addView(text("Nenhum app ainda. Toque algo no Spotify, YouTube... ou adicione abaixo.", 14f, MUTED))
        }
        for ((pkg, label, icon) in rows) appsBox.addView(appRow(pkg, label, icon))
    }

    private fun appRow(pkg: String, label: String, icon: android.graphics.drawable.Drawable): View {
        val saved = Store.volume(editingProfile, pkg)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val iv = ImageView(this).apply { setImageDrawable(icon) }
        row.addView(iv, LinearLayout.LayoutParams(dp(40), dp(40)))

        val mid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        mid.addView(text(label, 15f, Color.WHITE, bold = true))
        val seek = SeekBar(this).apply { max = 100; progress = saved ?: 100 }
        mid.addView(seek)
        row.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val value = text(if (saved == null) "100%" else "$saved%", 15f, ACCENT, bold = true).apply {
            gravity = Gravity.END
        }
        row.addView(value, LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT))

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                value.text = "$p%"
                Store.setVolume(editingProfile, pkg, p)
                if (editingProfile == Engine.currentProfile) Engine.requestApply(80)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) { Engine.requestApply() }
        })

        row.setOnLongClickListener {
            AlertDialog.Builder(this)
                .setTitle("Tirar $label da lista?")
                .setMessage("O volume dele volta ao normal em todos os perfis.")
                .setPositiveButton("Tirar") { _, _ ->
                    Store.removeApp(pkg)
                    Engine.requestApply()
                    rebuildApps(force = true)
                }
                .setNegativeButton("Cancelar", null)
                .show()
            true
        }
        return row
    }

    // ---------- ações ----------
    private fun onShizukuButton() {
        when {
            !isInstalled(shizukuPkg) -> openUrl("https://play.google.com/store/apps/details?id=$shizukuPkg")
            !Engine.shizukuRunning() -> packageManager.getLaunchIntentForPackage(shizukuPkg)?.let { startActivity(it) }
            else -> try {
                Shizuku.requestPermission(reqShizuku)
            } catch (_: Throwable) {
            }
        }
    }

    private fun pickApp() {
        val pm = packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName && it.first !in Store.apps() }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        AlertDialog.Builder(this)
            .setTitle("Escolha o app")
            .setItems(list.map { it.second }.toTypedArray()) { _, i ->
                Store.addApp(list[i].first)
                rebuildApps(force = true)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun confirmDeleteProfile() {
        if (editingProfile == Store.DEFAULT_PROFILE) {
            toastDialog("O perfil do alto-falante do celular não pode ser excluído.")
            return
        }
        val name = editingProfile
        AlertDialog.Builder(this)
            .setTitle("Excluir o perfil \"$name\"?")
            .setMessage("Se esse dispositivo conectar de novo, o perfil volta, com todos os volumes em 100%.")
            .setPositiveButton("Excluir") { _, _ ->
                Store.removeProfile(name)
                editingProfile = Engine.currentProfile
                Engine.requestApply()
                rebuildApps(force = true)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun resetProfile() {
        val name = editingProfile
        AlertDialog.Builder(this)
            .setTitle("Voltar todos os apps para 100% em \"$name\"?")
            .setPositiveButton("Sim") { _, _ ->
                Store.apps().forEach { Store.setVolume(name, it, 100) }
                Engine.requestApply()
                rebuildApps(force = true)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun openBattery() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:$packageName"))
            )
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:$packageName")))
        }
    }

    // ---------- utilidades ----------
    private fun isInstalled(pkg: String) = try {
        packageManager.getPackageInfo(pkg, 0); true
    } catch (_: Exception) { false }

    private fun openUrl(url: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
    }

    private fun toastDialog(msg: String) =
        AlertDialog.Builder(this).setMessage(msg).setPositiveButton("OK", null).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun button(s: String, onClick: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun space(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = GradientDrawable().apply {
            setColor(CARD); cornerRadius = dp(14).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    companion object {
        private val BG = Color.parseColor("#121820")
        private val CARD = Color.parseColor("#1E2A3A")
        private val MUTED = Color.parseColor("#9AA8B8")
        private val ACCENT = Color.parseColor("#4FC3F7")
    }
}
