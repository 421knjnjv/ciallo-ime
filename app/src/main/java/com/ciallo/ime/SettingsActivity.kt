package com.ciallo.ime

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.app.AlertDialog
import android.content.ClipboardManager
import android.widget.ScrollView
import android.widget.Switch
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.ciallo.ime.data.ClipboardHistory
import com.ciallo.ime.data.ImePreferences
import com.ciallo.ime.data.PersonalPhraseStore
import com.ciallo.ime.data.imePreferences
import com.ciallo.ime.input.PinyinEngine
import kotlinx.coroutines.flow.first
import com.ciallo.ime.data.WindowPlacementStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class SettingsActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        fun addTitle(text: String) {
            container.addView(TextView(this).apply {
                this.text = text
                textSize = 18f
                setPadding(0, dp(16), 0, dp(8))
            })
        }

        fun addButton(text: String, onClick: () -> Unit) {
            container.addView(Button(this).apply {
                this.text = text
                isAllCaps = false
                setOnClickListener { onClick() }
            })
        }

        container.addView(TextView(this).apply {
            this.text = getString(R.string.settings_title)
            textSize = 24f
        })
        container.addView(TextView(this).apply {
            text = getString(R.string.settings_intro)
            setPadding(0, dp(8), 0, 0)
        })

        addTitle(getString(R.string.settings_enable_title))
        addButton(getString(R.string.settings_enable_step1)) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        addButton(getString(R.string.settings_enable_step2)) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        val status = TextView(this)
        val controls = mutableListOf<Pair<Switch, Preferences.Key<Boolean>>>()
        fun addSwitch(label: String, key: Preferences.Key<Boolean>) {
            val control = Switch(this).apply {
                text = label
                isEnabled = false
                setPadding(0, dp(8), 0, dp(8))
                minHeight = dp(48)
            }
            controls += control to key
            container.addView(control)
        }

        addTitle(getString(R.string.settings_reset_title))
        addButton(getString(R.string.settings_reset_position)) {
            scope.launch {
                WindowPlacementStore(applicationContext).clear()
                status.text = getString(R.string.settings_reset_done)
            }
        }

        addTitle(getString(R.string.settings_keyboard))
        addSwitch(getString(R.string.settings_transparent_keyboard), ImePreferences.transparentKeyboard)
        container.addView(TextView(this).apply {
            setText(R.string.settings_transparent_keyboard_summary)
        })

        addTitle("拼音")
        PinyinEngine.fuzzyPairs.forEachIndexed { index, (left, right) ->
            addSwitch("$left ↔ $right", ImePreferences.fuzzy[index])
        }
        addSwitch("下一词预测", ImePreferences.prediction)
        addSwitch("输入中补全", ImePreferences.completion)
        addSwitch("惯用词组学习", ImePreferences.learning)

        addTitle("英文")
        addSwitch("英文联想", ImePreferences.englishSuggestions)

        addTitle("数据与隐私")
        addSwitch("联网词组联想", ImePreferences.online)
        container.addView(TextView(this).apply {
            text = "联网联想默认关闭。开启后，仅通过 HTTPS 向百度发送当前 2–32 个字母的拼音或英文词，用于提供联想。密码框、邮箱和网址等直接输入框，以及标记为禁用建议或个性化学习的输入框不会发起请求。英文联想默认启用，可离线使用。启用惯用词组学习后，英文词频和前后词统计保存在本机，可以清空。"
        })
        addButton("清空个人学习数据") {
            AlertDialog.Builder(this).setMessage("清空 Rime 用户词典、词频和前后词统计？")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空") { _, _ ->
                    scope.launch {
                        status.text = try {
                            PersonalPhraseStore(applicationContext).clear()
                            "个人学习数据已清空"
                        } catch (_: java.io.IOException) {
                            "用户词典清理失败，请重试"
                        }
                    }
                }.show()
        }
        addButton("清空常用符号和表情") {
            scope.launch {
                imePreferences.edit {
                    it.remove(ImePreferences.symbols)
                    it.remove(ImePreferences.emoji)
                }
                status.text = "常用记录已清空"
            }
        }
        addSwitch("保存剪贴板历史", ClipboardHistory.enabled)
        container.addView(TextView(this).apply {
            text = "默认开启。输入法使用期间最多在本机保存最近 10 条纯文本，重启后保留。密码等敏感输入框和系统标记的敏感剪贴板内容会被跳过。关闭开关会暂停保存，已有记录可单独清空。"
        })
        addButton("清空剪贴板历史") {
            AlertDialog.Builder(this).setMessage("清空 Ciallo 保存的剪贴板历史？")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空") { _, _ ->
                    val timestamp = getSystemService(ClipboardManager::class.java).primaryClipDescription?.timestamp
                    scope.launch {
                        imePreferences.edit { ClipboardHistory.clear(it, timestamp) }
                        status.text = "剪贴板历史已清空"
                    }
                }.show()
        }
        addButton("清空系统剪贴板") {
            getSystemService(ClipboardManager::class.java).clearText()
            status.text = "已请求清空系统剪贴板"
        }
        container.addView(status)

        addTitle("关于")
        addButton("开源许可") {
            val directory = "rime/licenses"
            val files = listOf("unicode-license.txt", "english-frequencies-license.txt") +
                assets.list(directory).orEmpty().sorted().map { "$directory/$it" }
            val labels = files.map { it.substringAfterLast('/').removeSuffix(".txt") }.toTypedArray()
            AlertDialog.Builder(this).setTitle("开源许可与词典来源")
                .setItems(labels) { _, index ->
                    val license = assets.open(files[index]).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    AlertDialog.Builder(this).setTitle(labels[index]).setMessage(license)
                        .setPositiveButton("关闭", null).show()
                }.setNegativeButton("关闭", null).show()
        }
        setContentView(ScrollView(this).apply {
            addView(container)
            if (Build.VERSION.SDK_INT >= 35) {
                setOnApplyWindowInsetsListener { view, insets ->
                    val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                    insets
                }
            }
        })

        scope.launch {
            val prefs = imePreferences.data.first()
            controls.forEach { (control, key) ->
                control.isChecked = prefs[key] ?: (key != ImePreferences.online)
                control.isEnabled = true
                control.setOnCheckedChangeListener { _, checked ->
                    scope.launch { imePreferences.edit { it[key] = checked } }
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
