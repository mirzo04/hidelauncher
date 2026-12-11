package com.mirzo.hidelauncher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast

/**
 * Простой лаунчер (домашний экран) со скрытыми приложениями.
 *
 * - Обычные приложения показываются списком.
 * - Скрытые приложения в списке НЕ видны, но запускаются, если ввести
 *   в поиск их точное название (например: whatsapp, telegram).
 * - Кнопка ⚙ включает режим настройки: нажми на приложение,
 *   чтобы скрыть его или снова показать.
 * - Двойное нажатие на часы показывает список только скрытых приложений.
 *   Ещё одно двойное нажатие (или «Назад») возвращает обычный список.
 */
class MainActivity : Activity() {

    private data class AppItem(val label: String, val pkg: String, val icon: Drawable)

    private val prefs by lazy { getSharedPreferences("hide_launcher", Context.MODE_PRIVATE) }
    private var allApps: List<AppItem> = emptyList()
    private var manageMode = false
    private var showHidden = false

    private lateinit var searchBox: EditText
    private lateinit var modeButton: Button
    private lateinit var infoText: TextView
    private val appAdapter = AppAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        loadApps()
        refresh()
    }

    // Нажатие кнопки "Домой": сбрасываем поиск и режим настройки
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        manageMode = false
        showHidden = false
        searchBox.setText("")
        refresh()
    }

    // На домашнем экране "Назад" не должен закрывать лаунчер
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (searchBox.text.isNotEmpty() || manageMode || showHidden) {
            manageMode = false
            showHidden = false
            searchBox.setText("")
            refresh()
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xE6000000.toInt())
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        // Часы: двойное нажатие переключает показ скрытых приложений
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onDoubleTap(e: MotionEvent): Boolean {
                showHidden = !showHidden
                manageMode = false
                searchBox.setText("")
                refresh()
                return true
            }
        })
        val clock = TextClock(this).apply {
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 48f)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
            setOnTouchListener { _, event -> detector.onTouchEvent(event) }
        }
        root.addView(clock)

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        searchBox = EditText(this).apply {
            hint = "Поиск. Скрытое — точное название"
            setHintTextColor(0x99FFFFFF.toInt())
            setTextColor(Color.WHITE)
            isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) = refresh()
            })
        }
        topRow.addView(
            searchBox,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        modeButton = Button(this).apply {
            text = "⚙"
            setOnClickListener {
                manageMode = !manageMode
                refresh()
            }
        }
        topRow.addView(
            modeButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(topRow)

        infoText = TextView(this).apply {
            text = "Нажми на приложение, чтобы скрыть или показать его.\n🙈 — приложение скрыто."
            setTextColor(0xFFFFD54F.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            visibility = View.GONE
        }
        root.addView(infoText)

        val list = ListView(this).apply {
            adapter = appAdapter
            divider = null
            setOnItemClickListener { _, _, position, _ -> onItemClick(appAdapter.items[position]) }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
    }

    private fun loadApps() {
        val pm = packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        allApps = pm.queryIntentActivities(query, 0)
            .map { AppItem(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.loadIcon(pm)) }
            .filter { it.pkg != packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    private fun hiddenSet(): Set<String> =
        prefs.getStringSet(KEY_HIDDEN, emptySet()) ?: emptySet()

    private fun refresh() {
        val q = searchBox.text.toString().trim().lowercase()
        val hidden = hiddenSet()

        val items = if (showHidden) {
            // Секретный режим: только скрытые приложения
            allApps.filter { it.pkg in hidden && (q.isEmpty() || it.label.lowercase().contains(q)) }
        } else if (manageMode) {
            // В режиме настройки видны все приложения
            allApps.filter { q.isEmpty() || it.label.lowercase().contains(q) }
        } else {
            allApps.filter { app ->
                if (app.pkg in hidden) {
                    // Скрытое приложение: только при точном совпадении названия
                    q.isNotEmpty() && app.label.lowercase() == q
                } else {
                    q.isEmpty() || app.label.lowercase().contains(q)
                }
            }
        }

        appAdapter.items = items
        appAdapter.notifyDataSetChanged()
        infoText.visibility = if (manageMode) View.VISIBLE else View.GONE
        modeButton.text = if (manageMode) "✓" else "⚙"
    }

    private fun onItemClick(item: AppItem) {
        if (manageMode) {
            val set = HashSet<String>(hiddenSet())
            if (!set.add(item.pkg)) set.remove(item.pkg)
            prefs.edit().putStringSet(KEY_HIDDEN, set).apply()
            refresh()
            return
        }

        val intent = packageManager.getLaunchIntentForPackage(item.pkg)
        if (intent == null) {
            Toast.makeText(this, "Не удалось открыть ${item.label}", Toast.LENGTH_SHORT).show()
            return
        }
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchBox.windowToken, 0)
        startActivity(intent)
        showHidden = false
        searchBox.setText("")
        refresh()
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
    ).toInt()

    private fun makeRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(10), dp(8), dp(10))
        addView(ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        })
        addView(TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(16), 0, 0, 0)
        })
    }

    private inner class AppAdapter : BaseAdapter() {
        var items: List<AppItem> = emptyList()

        override fun getCount() = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView as? LinearLayout ?: makeRow()
            val item = items[position]
            (row.getChildAt(0) as ImageView).setImageDrawable(item.icon)

            val label = row.getChildAt(1) as TextView
            val isHidden = item.pkg in hiddenSet()
            label.text = if (manageMode && isHidden) "🙈  ${item.label}" else item.label
            label.alpha = if (manageMode && isHidden) 0.6f else 1f
            return row
        }
    }

    private companion object {
        const val KEY_HIDDEN = "hidden"
    }
}
