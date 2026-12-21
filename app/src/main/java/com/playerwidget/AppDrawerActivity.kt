package com.playerwidget

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/** Todos os apps. Toque abre; toque longo adiciona/remove dos atalhos da tela inicial. */
class AppDrawerActivity : Activity() {

    private data class App(val label: String, val icon: Drawable, val cn: ComponentName)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pm = packageManager
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map {
            App(
                it.loadLabel(pm).toString(),
                it.loadIcon(pm),
                ComponentName(it.activityInfo.packageName, it.activityInfo.name)
            )
        }.sortedBy { it.label.lowercase() }

        val pickMode = intent.getBooleanExtra(EXTRA_PICK, false)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xF20B0F14.toInt())
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        root.addView(TextView(this).apply {
            text = if (pickMode) "Escolha o app para o atalho"
            else "Todos os apps  ·  segure um app para adicionar ou remover dos atalhos"
            textSize = 14f
            setTextColor(0xFFAAB4BE.toInt())
            setPadding(dp(4), 0, 0, dp(10))
        })

        val grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = dp(104)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = dp(8)
            adapter = object : BaseAdapter() {
                override fun getCount() = apps.size
                override fun getItem(position: Int): Any = apps[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                    val app = apps[position]
                    val box = (convertView as? LinearLayout) ?: LinearLayout(this@AppDrawerActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(4), dp(8), dp(4), dp(8))
                        addView(ImageView(context), LinearLayout.LayoutParams(dp(56), dp(56)))
                        addView(TextView(context).apply {
                            textSize = 12f
                            maxLines = 2
                            gravity = Gravity.CENTER
                            setTextColor(0xFFFFFFFF.toInt())
                        })
                    }
                    (box.getChildAt(0) as ImageView).setImageDrawable(app.icon)
                    val fav = LauncherPrefs.isFavorite(this@AppDrawerActivity, app.cn)
                    (box.getChildAt(1) as TextView).text = (if (fav) "★ " else "") + app.label
                    return box
                }
            }
            setOnItemClickListener { _, _, pos, _ ->
                if (pickMode) {
                    // Escolhendo um app para um atalho da tela inicial
                    setResult(RESULT_OK, Intent().putExtra(EXTRA_COMPONENT, apps[pos].cn.flattenToString()))
                } else {
                    LauncherPrefs.launch(this@AppDrawerActivity, apps[pos].cn)
                }
                finish()
            }
            setOnItemLongClickListener { _, _, pos, _ ->
                val added = LauncherPrefs.toggleFavorite(this@AppDrawerActivity, apps[pos].cn)
                Toast.makeText(
                    this@AppDrawerActivity,
                    if (added) "Adicionado aos atalhos" else "Removido dos atalhos",
                    Toast.LENGTH_SHORT
                ).show()
                (adapter as BaseAdapter).notifyDataSetChanged()
                true
            }
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    companion object {
        const val EXTRA_PICK = "pick"
        const val EXTRA_COMPONENT = "component"
    }
}
