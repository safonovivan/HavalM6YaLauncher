package com.haval.yamlauncher

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.text.Collator
import java.util.Locale

class CityDialog(
    private val activity: Activity,
    private val p: Palette,
    private val selected: String?,
    private val onPick: (String?) -> Unit
) {
    private val dialog = Dialog(activity)
    private val body = FrameLayout(activity)
    private val search = EditText(activity)
    private val adapter = Adapter()
    private var cities: List<String> = emptyList()
    private var filtered: List<String> = emptyList()

    private val readyListener: () -> Unit = {
        activity.runOnUiThread { loadCities() }
    }

    init {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(22), activity.dp(18), activity.dp(22), activity.dp(18))
            background = activity.rounded(p.card, 26, p.stroke)
        }
        card.addView(text("Город", 22f, p.text, 600))
        search.apply {
            setSingleLine(true)
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(p.text)
            setHintTextColor(p.muted)
            typeface = Fonts.of(activity, 500)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setPadding(activity.dp(14), 0, activity.dp(14), 0)
            background = activity.rounded(p.cardHi, 14, p.stroke)
            hint = "Поиск"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                }

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                }

                override fun afterTextChanged(s: Editable?) {
                    applyFilter(s?.toString().orEmpty())
                }
            })
        }
        card.addView(search, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(56)
        ).apply { topMargin = activity.dp(12) })

        card.addView(noCityRow(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(64)
        ).apply { topMargin = activity.dp(8) })

        card.addView(body, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = activity.dp(8) })

        dialog.setContentView(card)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(activity.dp(780), activity.dp(518))
            setGravity(Gravity.CENTER)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        dialog.setOnDismissListener { M6RadioDb.removeListener(readyListener) }
        M6RadioDb.addListener(readyListener)
        loadCities()
    }

    fun show() {
        dialog.show()
    }

    private fun noCityRow(): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(activity.dp(14), 0, activity.dp(14), 0)
            background = activity.ripple(activity.rounded(0x00000000, 14), 14, p.dark)
            isClickable = true
            setOnClickListener { pick(null) }
        }
        row.addView(text("Не выбран", 20f, p.text, 500), LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        row.addView(check(selected == null), LinearLayout.LayoutParams(activity.dp(24), activity.dp(24)))
        return row
    }

    private fun loadCities() {
        if (cities.isNotEmpty()) return
        val db = M6RadioDb.db()
        if (db == null) {
            showMessage(if (M6RadioDb.failed) "База недоступна" else "Загрузка…")
            return
        }
        val list = ArrayList<String>()
        try {
            db.rawQuery("SELECT DISTINCT city FROM broadcasts WHERE band = 'FM'", null).use { cursor ->
                while (cursor.moveToNext()) list.add(cursor.getString(0))
            }
        } catch (t: Throwable) {
            RadioLog.d("m6 city list: " + t.javaClass.simpleName + " " + t.message)
            showMessage("База недоступна")
            return
        }
        val collator = Collator.getInstance(Locale.forLanguageTag("ru"))
        list.sortWith(Comparator { a, b -> collator.compare(a, b) })
        cities = list
        buildList()
        applyFilter(search.text?.toString().orEmpty())
    }

    private fun buildList() {
        body.removeAllViews()
        val list = ListView(activity).apply {
            divider = null
            dividerHeight = 0
            setBackgroundColor(Color.TRANSPARENT)
            adapter = this@CityDialog.adapter
            setOnItemClickListener { _, _, position, _ ->
                filtered.getOrNull(position)?.let { pick(it) }
            }
        }
        val empty = text("Ничего не найдено", 18f, p.muted, 400).apply {
            gravity = Gravity.CENTER
        }
        body.addView(list, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        body.addView(empty, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        list.emptyView = empty
    }

    private fun applyFilter(query: String) {
        val q = query.trim()
        filtered = if (q.isEmpty()) cities else cities.filter { it.contains(q, ignoreCase = true) }
        adapter.notifyDataSetChanged()
    }

    private fun showMessage(value: String) {
        body.removeAllViews()
        body.addView(text(value, 18f, p.muted, 400).apply {
            gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
    }

    private fun pick(city: String?) {
        onPick(city)
        dialog.dismiss()
    }

    private fun check(on: Boolean): ImageView = ImageView(activity).apply {
        setImageResource(R.drawable.ic_check)
        setColorFilter(p.accent)
        visibility = if (on) View.VISIBLE else View.INVISIBLE
    }

    private fun text(value: String, sizeSp: Float, color: Int, weight: Int): TextView =
        TextView(activity).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = Fonts.of(activity, weight)
            includeFontPadding = false
        }

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = filtered.size

        override fun getItem(position: Int): Any = filtered[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView as? LinearLayout ?: LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(activity.dp(14), 0, activity.dp(14), 0)
                background = activity.ripple(activity.rounded(0x00000000, 14), 14, p.dark)
                layoutParams = android.widget.AbsListView.LayoutParams(
                    android.widget.AbsListView.LayoutParams.MATCH_PARENT,
                    activity.dp(64)
                )
                addView(text("", 20f, p.text, 500).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(check(false), LinearLayout.LayoutParams(activity.dp(24), activity.dp(24)))
            }
            val city = filtered[position]
            (row.getChildAt(0) as TextView).text = city
            (row.getChildAt(1) as ImageView).visibility =
                if (city == selected) View.VISIBLE else View.INVISIBLE
            return row
        }
    }
}
