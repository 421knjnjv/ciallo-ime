package com.ciallo.ime

import android.content.ClipboardManager
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.TextView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.text.InputType
import android.icu.text.BreakIterator
import android.graphics.drawable.GradientDrawable
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.ciallo.ime.data.ClipboardHistory
import com.ciallo.ime.data.ImePreferences
import com.ciallo.ime.data.PersonalPhraseStore
import com.ciallo.ime.data.imePreferences
import com.ciallo.ime.input.EnglishSuggestions
import com.ciallo.ime.input.OnlineSuggestions
import com.ciallo.ime.input.PinyinEngine
import com.ciallo.ime.input.RimeEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.ciallo.ime.data.WindowPlacementStore
import com.ciallo.ime.floating.DragHandleView
import com.ciallo.ime.floating.FloatingRootLayout
import com.ciallo.ime.floating.FloatingWindowController
import com.ciallo.ime.floating.ImeInsetsController
import com.ciallo.ime.floating.KeyboardForm
import com.ciallo.ime.floating.WindowMode
import com.ciallo.ime.keyboard.KeyboardLayout
import com.ciallo.ime.keyboard.KeyboardView
import com.ciallo.ime.keyboard.KeySpec
import com.ciallo.ime.keyboard.KeyType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FloatingImeService : InputMethodService() {

    private var rootView: FloatingRootLayout? = null
    private var panelView: View? = null
    private var keyboardView: KeyboardView? = null
    private var candidateScroll: HorizontalScrollView? = null
    private var oneHandButton: TextView? = null
    private var controller: FloatingWindowController? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var placementStore: WindowPlacementStore

    private var placementKey = ORIENTATION_LAND
    private var landscape = false
    private var preferences = emptyPreferences()
    private var ready = false
    private var caps = false
    private var english = false
    private var active = false
    private var sensitive = true
    private var direct = false
    private var noSuggestions = false
    private var rows = KeyboardLayout.rows
    private var code = ""
    private var previous = ""
    private var candidates = emptyList<String>()
    private var onlineRequest: Pair<String, Boolean>? = null
    private var onlineJob: Job? = null
    private var onlineCandidates = emptyList<String>()
    private var engine: PinyinEngine? = null
    private var englishEngine: EnglishSuggestions? = null
    private var rimeJob: Job? = null
    private var rimeRequest: Pair<String, RimeEngine.Profile>? = null
    private var rimeCandidates = emptyMap<String, RimeEngine.Candidate>()
    private lateinit var personal: PersonalPhraseStore
    private var mode = PanelContent.Mode.KEYS
    private var category = ""
    private var accessory: View? = null
    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    private var clipboardListening = false
    private var currentClipboardText: String? = null
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (syncClipboard()) showPanel()
    }
    private var selectionStart = -1
    private var selectionEnd = -1
    private val expectedSelections = ArrayDeque<Int>()
    private var placementGeneration = 0
    private var wasHidden = true
    private var rebuildingForRotation = false

    override fun onCreate() {
        super.onCreate()
        placementStore = WindowPlacementStore(applicationContext)
        personal = PersonalPhraseStore(applicationContext)
        serviceScope.launch {
            preferences = imePreferences.data.first()
            caps = preferences[ImePreferences.caps] ?: false
            english = preferences[ImePreferences.english] ?: false
            ready = true
            updateClipboardListener()
            if (mode == PanelContent.Mode.CLIPBOARD) showPanel()
            updateKeyboard()
            updateKeyboardAppearance()
            var warmed: RimeEngine.Profile? = null
            imePreferences.data.collect {
                if (englishComposition && it[ImePreferences.englishSuggestions] == false) {
                    finishCode(raw = true)
                    previous = ""
                }
                val clipboardChanged = it[ClipboardHistory.enabled] != preferences[ClipboardHistory.enabled] ||
                    ClipboardHistory.read(it) != ClipboardHistory.read(preferences)
                val appearanceChanged = it[ImePreferences.transparentKeyboard] != preferences[ImePreferences.transparentKeyboard]
                preferences = it
                if (appearanceChanged) updateKeyboardAppearance()
                updateClipboardListener()
                if (clipboardChanged && mode == PanelContent.Mode.CLIPBOARD) showPanel()
                if (it[ImePreferences.learning] == false) previous = ""
                val profile = rimeProfile()
                if (profile != warmed) {
                    warmed = profile
                    serviceScope.launch { RimeEngine.warm(applicationContext, profile) }
                }
                updateCandidates()
            }
        }
        serviceScope.launch {
            englishEngine = withContext(Dispatchers.IO) {
                fun records(name: String) = assets.open(name).bufferedReader().use { it.readLines() }
                runCatching {
                    EnglishSuggestions(records("english-frequencies.txt"), records("english-predictions.tsv"))
                }.getOrNull()
            }
            renderCandidates(resetScroll = false)
        }
        serviceScope.launch {
            engine = withContext(Dispatchers.IO) {
                fun records(name: String) = assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readLines() }
                runCatching {
                    PinyinEngine(
                        records("mandarin.tsv"),
                        records("phrases.tsv"),
                        records("predictions.tsv") + records("essay-predictions.tsv"),
                    )
                }.getOrNull()
            }
            renderCandidates(resetScroll = false)
        }
    }

    // ---------- 窗口与 InputView ----------

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onConfigureWindow(win: Window, isFullscreen: Boolean, isCandidatesOnly: Boolean) {
        // 共用完整 IME 视口，onComputeInsets 按面板形态报告占位。
        win.setLayout(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }

    override fun onCreateInputView(): View {
        // 根布局直接代码创建，避免 LayoutInflater 传入 null 根视图触发 InflateParams 警告。
        val config = resources.configuration
        landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
        val form = KeyboardForm.select(
            config.smallestScreenWidthDp, minOf(config.screenWidthDp, config.screenHeightDp), landscape,
        )
        val docked = !form.allowsOneHand
        placementKey = when {
            form == KeyboardForm.PHONE_FLOATING -> "phone_land"
            landscape -> ORIENTATION_LAND
            else -> ORIENTATION_PORT
        }
        val root = FloatingRootLayout(this).apply {
            keyboardForm = form
            if (form != KeyboardForm.TABLET_FLOATING) layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        root.layoutParams = android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
        )
        val panel = layoutInflater.inflate(R.layout.floating_keyboard_panel, root, false)
        root.addView(panel)

        val controller = FloatingWindowController(
            root = root,
            panel = panel,
            density = resources.displayMetrics.density,
            form = form,
            onInsetsDirty = { root.requestLayout() },
        )
        rootView = root
        panelView = panel
        candidateScroll = panel.findViewById(R.id.candidate_scroll)
        this.controller = controller

        if (docked) {
            (panel.layoutParams as FrameLayout.LayoutParams).gravity = android.view.Gravity.TOP or
                android.view.Gravity.START
            panel.elevation = 0f
            panel.findViewById<View>(R.id.drag_handle).visibility = View.GONE
            panel.findViewById<View>(R.id.resize_handle).visibility = View.GONE
        } else {
            setupDragHandle(panel, controller)
            panel.findViewById<DragHandleView>(R.id.resize_handle).listener = object : DragHandleView.Listener {
                override fun onDragStart() = Unit
                override fun onDragBy(dx: Float, dy: Float) = controller.resizeBy(dx, dy)
                override fun onDragEnd() = savePlacement(controller)
            }
        }
        setupToolbar(panel, controller)
        setupKeyboard(panel)
        accessory = null
        updateKeyboard()
        updateKeyboardAppearance()
        if (rebuildingForRotation) renderCandidates(resetScroll = false) else updateCandidates()
        showPanel()

        loadPlacement()
        return root
    }

    private fun setupDragHandle(panel: View, controller: FloatingWindowController) {
        val handle = panel.findViewById<DragHandleView>(R.id.drag_handle)
        handle.listener = object : DragHandleView.Listener {
            override fun onDragStart() {
                // 拖动期间不重建输入法视图，也不重建任何输入会话。
            }

            override fun onDragBy(dx: Float, dy: Float) {
                controller.dragBy(dx, dy)
            }

            override fun onDragEnd() {
                savePlacement(controller)
            }
        }
    }

    private fun setupToolbar(panel: View, controller: FloatingWindowController) {
        panel.findViewById<TextView>(R.id.toolbar_clipboard).setOnClickListener {
            togglePanel(PanelContent.Mode.CLIPBOARD, "")
        }
        panel.findViewById<TextView>(R.id.toolbar_emoji).setOnClickListener {
            togglePanel(PanelContent.Mode.EMOJI, "笑脸")
        }
        val oneHand = panel.findViewById<TextView>(R.id.toolbar_one_hand)
        oneHandButton = oneHand
        if (!controller.form.allowsOneHand) {
            oneHand.visibility = View.GONE
            return
        }
        updateOneHandLabel(controller.mode)
        oneHand.setOnClickListener {
            updateOneHandLabel(controller.toggleOneHand())
            savePlacement(controller)
        }
    }

    private fun updateOneHandLabel(mode: WindowMode) {
        oneHandButton?.text = if (mode == WindowMode.ONE_HAND) {
            getString(R.string.toolbar_one_hand_on_label)
        } else {
            getString(R.string.toolbar_one_hand)
        }
    }

    private fun setupKeyboard(panel: View) {
        val keyboard = panel.findViewById<KeyboardView>(R.id.keyboard_view)
        keyboardView = keyboard
        keyboard.compactPortrait = controller?.form == KeyboardForm.PHONE_DOCKED
        keyboard.keyListener = object : KeyboardView.KeyListener {
            override fun onKeyPressed(key: KeySpec) {
                handleKey(key)
            }
        }
    }

    private fun updateKeyboardAppearance() {
        val panel = panelView ?: return
        val docked = controller?.form == KeyboardForm.PHONE_DOCKED
        val transparent = landscape && !docked && preferences[ImePreferences.transparentKeyboard] != false
        val background = getColor(R.color.panel_bg)
        if (docked) {
            panel.setBackgroundColor(background)
        } else {
            (panel.background.mutate() as GradientDrawable).setColor(
                if (transparent) (background and 0x00FFFFFF) or 0x99000000.toInt() else background,
            )
        }
        candidateScroll?.setBackgroundColor(
            if (transparent) 0x33FFFFFF else getColor(R.color.panel_candidate_bg),
        )
        keyboardView?.apply {
            setBackgroundColor(if (transparent) 0x26E5E7EB else getColor(R.color.panel_keyboard_bg))
            translucentKeys = transparent
        }
    }

    // ---------- Insets ----------

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        val decor = window?.window?.decorView
        val height = decor?.height ?: 0
        val controller = controller
        val spec = if (isInputViewShown && rootView?.isShown == true && controller?.isLayoutReady == true) {
            controller.computeInsetsSpec(height)
        } else {
            com.ciallo.ime.floating.ImeInsetsCalculator.compute(height, 0, 0, 0, 0)
        }
        ImeInsetsController.apply(outInsets, spec)
    }

    private fun updateKeyboard() {
        keyboardView?.rows = rows
        keyboardView?.shiftLocked = caps
        keyboardView?.english = english || direct
    }

    private val pinyin: Boolean get() = !caps && !english && !direct
    private val englishComposition: Boolean
        get() = english && !caps && !direct && !sensitive && !noSuggestions &&
            preferences[ImePreferences.englishSuggestions] != false

    private val canLearn: Boolean get() = !sensitive && preferences[ImePreferences.learning] != false

    private fun handleKey(key: KeySpec) {
        if (!ready || !active || currentInputConnection == null) return
        when (key.type) {
            KeyType.CHAR, KeyType.PERIOD -> {
                if ((pinyin || englishComposition) && key.output.singleOrNull()?.let { it in 'a'..'z' } == true) {
                    if (pinyin && code.length >= 32) finishCode()
                    code += key.output
                } else {
                    finishCode(raw = englishComposition)
                    val output = when {
                        caps -> key.output.uppercase()
                        else -> key.output
                    }
                    val committed = insert(if (pinyin) output else output.replace('，', ',').replace('。', '.'))
                    if (committed && rows !== KeyboardLayout.rows && !sensitive &&
                        output.any { !it.isDigit() }) {
                        serviceScope.launch { ImePreferences.remember(applicationContext, ImePreferences.symbols, output) }
                    }
                }
            }
            KeyType.SPACE -> when {
                englishComposition && code.isNotEmpty() -> chooseEnglish(candidates.firstOrNull() ?: code)
                code.isNotEmpty() -> finishCode()
                else -> insert(" ")
            }
            KeyType.BACKSPACE -> {
                if (code.isNotEmpty()) code = code.dropLast(1)
                else deleteBackward()
                if (code.isEmpty()) previous = ""
            }
            KeyType.ENTER -> {
                if (code.isNotEmpty() && !englishComposition) finishCode(raw = true)
                else {
                    finishCode(raw = true)
                    previous = ""
                    performEnter()
                }
            }
            KeyType.SHIFT -> {
                finishCode(raw = englishComposition)
                previous = ""
                caps = !caps
                val value = caps
                serviceScope.launch { imePreferences.edit { it[ImePreferences.caps] = value } }
            }
            KeyType.LANGUAGE -> {
                finishCode(raw = englishComposition)
                previous = ""
                english = !english
                val value = english
                serviceScope.launch { imePreferences.edit { it[ImePreferences.english] = value } }
            }
            KeyType.SYMBOL -> {
                rows = if (rows === KeyboardLayout.rows) KeyboardLayout.symbolRows else KeyboardLayout.rows
            }
            KeyType.MORE_SYMBOLS -> togglePanel(PanelContent.Mode.SYMBOLS, "常用")
            KeyType.DIGIT_PAGE -> {
                rows = if (rows === KeyboardLayout.digitRows) KeyboardLayout.symbolRows else KeyboardLayout.digitRows
            }
        }
        updateKeyboard()
        updateCandidates()
    }

    private fun finishCode(raw: Boolean = false) {
        if (code.isNotEmpty()) {
            val first = candidates.firstOrNull { rimeCandidates[it]?.remaining.isNullOrEmpty() }
                ?.takeUnless { raw || englishComposition }
            if (first == null) {
                insert(code)
                code = ""
            } else choose(first)
        }
    }

    private fun chooseEnglish(word: String) {
        val spelling = code
        val prior = previous
        code = ""
        if (commitAtCursor("$word ")) {
            previous = word.substringAfterLast(' ').lowercase()
            if (canLearn) {
                val reset = preferences[ImePreferences.learningReset] ?: 0
                serviceScope.launch { personal.record(spelling, prior, word, reset, english = true) }
            }
        } else previous = ""
        updateCandidates()
    }

    private fun choose(word: String, fromRime: Boolean = true) {
        if (englishComposition) {
            chooseEnglish(word)
            return
        }
        val chosen = rimeCandidates[word]?.takeIf { fromRime }
        val remaining = chosen?.remaining.orEmpty()
        val spelling = code.dropLast(remaining.length)
        var nextCode = ""
        if (commitAtCursor(word)) {
            if (canLearn) {
                val prior = previous
                val profile = rimeProfile()
                serviceScope.launch { personal.record(spelling, prior, word, profile.reset) }
                if (chosen != null) serviceScope.launch { RimeEngine.learn(profile, spelling, word) }
            }
            previous = word
            nextCode = remaining
        } else previous = ""
        code = nextCode
        updateCandidates()
    }

    private fun insert(text: String): Boolean {
        previous = ""
        return commitAtCursor(text)
    }

    private fun commitAtCursor(text: String): Boolean {
        if (!active || currentInputConnection?.commitText(text, 1) != true) return false
        val start = minOf(selectionStart, selectionEnd)
        if (start >= 0) {
            val target = start + text.length
            selectionStart = target
            selectionEnd = target
            if (expectedSelections.size == 16) expectedSelections.removeFirst()
            expectedSelections.addLast(target)
        }
        return true
    }

    private fun rimeProfile() = RimeEngine.Profile(
        fuzzy = ImePreferences.fuzzy.indices.filter { preferences[ImePreferences.fuzzy[it]] != false }.toSet(),
        completion = preferences[ImePreferences.completion] != false,
        learning = preferences[ImePreferences.learning] != false,
        reset = preferences[ImePreferences.learningReset] ?: 0,
    )

    private fun updateCandidates() {
        updateRimeCandidates()
        updateOnlineSuggestions()
        renderCandidates()
    }

    private fun updateRimeCandidates() {
        val request = (code to rimeProfile()).takeIf { active && pinyin && !sensitive && code.isNotEmpty() }
        if (request == rimeRequest) return
        rimeJob?.cancel()
        rimeRequest = request
        rimeCandidates = emptyMap()
        if (request == null) return
        rimeJob = serviceScope.launch {
            val (query, profile) = request
            val results = RimeEngine.candidates(applicationContext, profile, query)
            rimeCandidates = results.groupBy { it.text }.mapValues { (_, options) ->
                options.minBy { it.remaining.length }
            }
            renderCandidates(resetScroll = false)
        }
    }

    private fun computeCandidates(): List<String> = when {
        !active -> emptyList()
        englishComposition -> when {
            code.isNotEmpty() -> {
                val learned = if (canLearn) personal.candidates(preferences, code, english = true) else emptyList()
                (learned + englishEngine?.complete(code, previous).orEmpty()).distinct().take(10)
            }
            previous.isNotEmpty() -> {
                val learned = if (canLearn) personal.predict(preferences, previous, english = true) else emptyList()
                (learned + englishEngine?.predict(previous).orEmpty()).distinct().take(10)
            }
            else -> emptyList()
        }
        !pinyin -> emptyList()
        code.isNotEmpty() -> {
            val fuzzy = ImePreferences.fuzzy.indices.filter { preferences[ImePreferences.fuzzy[it]] != false }.toSet()
            val learned = if (canLearn) personal.candidates(preferences, code) else emptyList()
            if (rimeCandidates.isNotEmpty()) {
                val supplemental = if (preferences[ImePreferences.completion] != false) {
                    engine?.completePhrases(code, fuzzy).orEmpty()
                } else emptyList()
                (learned + rimeCandidates.keys + supplemental).distinct()
            } else (learned + engine?.candidates(code, fuzzy, !sensitive && preferences[ImePreferences.completion] != false)
                .orEmpty()).distinct()
        }
        sensitive || previous.isEmpty() || preferences[ImePreferences.prediction] == false -> emptyList()
        else -> {
            val learned = if (canLearn) personal.predict(preferences, previous) else emptyList()
            (learned + engine?.predict(previous).orEmpty()).distinct().take(10)
        }
    }

    private fun updateOnlineSuggestions() {
        val request = (code to englishComposition).takeIf {
            active && (pinyin || englishComposition) && !sensitive && !noSuggestions &&
                preferences[ImePreferences.online] == true && code.length in 2..32
        }
        if (request == onlineRequest) return
        onlineJob?.cancel()
        onlineRequest = request
        onlineCandidates = emptyList()
        if (request == null) return
        onlineJob = serviceScope.launch {
            delay(300)
            onlineCandidates = OnlineSuggestions.request(request.first, request.second)
            renderCandidates(resetScroll = false)
        }
    }

    private fun renderCandidates(resetScroll: Boolean = true) {
        candidates = computeCandidates()
        val panel = panelView ?: return
        val bar = panel.findViewById<LinearLayout>(R.id.candidate_bar)
        val scroll = candidateScroll ?: return
        bar.removeAllViews()
        if (resetScroll) scroll.scrollTo(0, 0)
        val spelling = code
        val context = previous
        fun offline(word: String) = addCandidate(bar, word) {
            if (active && code == spelling && previous == context && word in candidates) choose(word)
        }
        val displayed = if (englishComposition) candidates.filterNot { it == spelling } else candidates
        val showCompletionFirst = englishComposition && spelling.isNotEmpty() &&
            displayed.isNotEmpty() && candidates.firstOrNull() != spelling
        if (showCompletionFirst) offline(displayed.first())
        if (spelling.isNotEmpty()) addCandidate(bar, spelling) {
            if (active && code == spelling) {
                if (englishComposition) chooseEnglish(spelling)
                else {
                    finishCode(raw = true)
                    updateCandidates()
                }
            }
        }
        val offlineFirst = 6
        displayed.take(offlineFirst).drop(if (showCompletionFirst) 1 else 0).forEach(::offline)
        val request = onlineRequest
        if (active && request != null) {
            onlineCandidates.filterNot { it in candidates || (request.second && it == spelling) }.forEach { word ->
                addCandidate(bar, getString(R.string.online_candidate, word)) {
                    if (active && code == request.first && onlineRequest == request && word in onlineCandidates) {
                        choose(word, fromRime = false)
                    }
                }
            }
        }
        displayed.drop(offlineFirst).forEach(::offline)

        val topBar = KeyboardTopBar.forContent(bar.childCount)
        scroll.visibility = if (topBar == KeyboardTopBar.CANDIDATES) View.VISIBLE else View.GONE
        panel.findViewById<View>(R.id.toolbar).visibility =
            if (topBar == KeyboardTopBar.TOOLS) View.VISIBLE else View.GONE
    }

    private fun addCandidate(bar: LinearLayout, label: String, action: () -> Unit) {
        bar.addView(TextView(this).apply {
            text = label
            setTextColor(getColor(R.color.panel_text))
            textSize = 17f
            maxLines = 1
            minWidth = dp(48)
            setBackgroundResource(android.R.drawable.list_selector_background)
            gravity = android.view.Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener { action() }
        }, LinearLayout.LayoutParams(-2, -1))
    }

    private fun togglePanel(next: PanelContent.Mode, initial: String) {
        if (!active) return
        mode = if (mode == next) PanelContent.Mode.KEYS else next
        category = initial
        if (mode == PanelContent.Mode.CLIPBOARD) syncClipboard()
        updateClipboardListener()
        showPanel()
    }

    private fun updateClipboardListener() {
        val listen = active && !sensitive &&
            ((ready && preferences[ClipboardHistory.enabled] != false) || mode == PanelContent.Mode.CLIPBOARD)
        if (listen == clipboardListening) return
        clipboardListening = listen
        if (listen) clipboard.addPrimaryClipChangedListener(clipboardListener)
        else clipboard.removePrimaryClipChangedListener(clipboardListener)
    }

    private fun syncClipboard(): Boolean {
        if (!active || sensitive) return false
        val panelOpen = mode == PanelContent.Mode.CLIPBOARD
        if (!panelOpen && preferences[ClipboardHistory.enabled] == false) return false
        val clip = clipboard.primaryClip
        val text = clip?.let {
            ClipboardHistory.plainText(
                sensitiveEditor = sensitive,
                flag = { key -> it.description.extras?.getBoolean(key) == true },
                items = { (0 until it.itemCount).asSequence().map { index -> it.getItemAt(index).text } },
            )
        }
        val changed = panelOpen && text != currentClipboardText
        if (changed) currentClipboardText = text
        if (clip != null && text != null) {
            serviceScope.launch {
                imePreferences.edit { ClipboardHistory.record(it, text, clip.description.timestamp) }
            }
        }
        return changed
    }

    private fun clearClipboardHistory() {
        val timestamp = clipboard.primaryClipDescription?.timestamp
        serviceScope.launch { imePreferences.edit { ClipboardHistory.clear(it, timestamp) } }
    }

    private fun showPanel() {
        val body = panelView?.findViewById<FrameLayout>(R.id.keyboard_body) ?: return
        accessory?.let(body::removeView)
        accessory = null
        keyboardView?.visibility = if (mode == PanelContent.Mode.KEYS) View.VISIBLE else View.GONE
        if (mode != PanelContent.Mode.CLIPBOARD) {
            currentClipboardText = null
            updateClipboardListener()
        }
        if (mode == PanelContent.Mode.KEYS) return
        keyboardView?.cancelGesture()
        val selectedMode = mode
        val historyKey = if (mode == PanelContent.Mode.EMOJI) ImePreferences.emoji else ImePreferences.symbols
        val recent = if (mode == PanelContent.Mode.CLIPBOARD) ClipboardHistory.read(preferences)
            else ImePreferences.history(preferences, historyKey)
        accessory = PanelContent(this).create(mode, category, recent, sensitive,
            clipboardText = currentClipboardText,
            saveClipboardHistory = preferences[ClipboardHistory.enabled] != false,
            onClearClipboardHistory = ::clearClipboardHistory,
            onClearSystemClipboard = {
                clipboard.clearText()
                currentClipboardText = null
                showPanel()
            },
            onCategory = { category = it; showPanel() },
            onBack = { mode = PanelContent.Mode.KEYS; showPanel() },
            onInsert = { text ->
                if (active && (selectedMode != PanelContent.Mode.CLIPBOARD || !sensitive)) {
                    finishCode()
                    if (insert(text) && !sensitive && selectedMode != PanelContent.Mode.CLIPBOARD) {
                        serviceScope.launch { ImePreferences.remember(applicationContext, historyKey, text) }
                    }
                    updateCandidates()
                }
                if (selectedMode == PanelContent.Mode.CLIPBOARD) {
                    mode = PanelContent.Mode.KEYS
                    showPanel()
                }
            },
        ).also { body.addView(it, FrameLayout.LayoutParams(-1, -1)) }
    }

    private val hasOpenPanel: Boolean
        get() = mode != PanelContent.Mode.KEYS || rows !== KeyboardLayout.rows

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && hasOpenPanel && isInputViewShown) {
            event.startTracking()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && hasOpenPanel && isInputViewShown) {
            if (mode == PanelContent.Mode.KEYS) rows = KeyboardLayout.rows
            mode = PanelContent.Mode.KEYS
            updateKeyboard()
            showPanel()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun deleteBackward() {
        val ic: InputConnection = currentInputConnection ?: return
        if (!ic.getSelectedText(0).isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        val before = if (sensitive) null else ic.getTextBeforeCursor(128, 0)?.toString()
        val count = if (!before.isNullOrEmpty()) {
            val iterator = BreakIterator.getCharacterInstance()
            iterator.setText(before)
            iterator.last()
            before.codePointCount(iterator.previous().coerceAtLeast(0), before.length)
        } else 1
        if (!ic.deleteSurroundingTextInCodePoints(count, 0)) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    private fun performEnter() {
        val inputType = currentInputEditorInfo?.inputType ?: 0
        val multi = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            inputType and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0
        if (multi) insert("\n")
        else if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    // ---------- 位置持久化 ----------

    private fun loadPlacement() {
        val current = controller ?: return
        if (!current.form.allowsOneHand) return
        val key = placementKey
        val generation = ++placementGeneration
        serviceScope.launch {
            val snapshot = placementStore.load(key, current.defaultPlacement)
            if (controller !== current || generation != placementGeneration) return@launch
            current.restore(snapshot)
            updateOneHandLabel(current.mode)
        }
    }

    private fun savePlacement(current: FloatingWindowController) {
        if (controller !== current || !current.form.allowsOneHand || !current.isLayoutReady) return
        placementGeneration++
        val snapshot = current.currentSnapshot()
        val key = placementKey
        serviceScope.launch {
            placementStore.save(key, snapshot)
        }
    }

    // ---------- 生命周期 ----------

    override fun onWindowShown() {
        super.onWindowShown()
        // 双保险：确保 IME 窗口覆盖可用区域（正常情况下 onConfigureWindow 已设置）。
        val win = window?.window
        if (win != null) {
            val lp = win.attributes
            if (lp.width != android.view.ViewGroup.LayoutParams.MATCH_PARENT ||
                lp.height != android.view.ViewGroup.LayoutParams.MATCH_PARENT
            ) {
                lp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT
                lp.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
                win.attributes = lp
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        rebuildingForRotation = active &&
            landscape != (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE)
        val oldScroll = candidateScroll?.scrollX ?: 0
        try {
            super.onConfigurationChanged(newConfig)
            if (rebuildingForRotation && oldScroll > 0) {
                candidateScroll?.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                    override fun onLayoutChange(
                        v: View, left: Int, top: Int, right: Int, bottom: Int,
                        oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int,
                    ) {
                        v.removeOnLayoutChangeListener(this)
                        if (v.isShown) v.scrollTo(oldScroll, 0)
                    }
                })
            }
        } finally {
            rebuildingForRotation = false
        }
    }

    override fun onStartInput(info: EditorInfo, restarting: Boolean) {
        super.onStartInput(info, restarting)
        // 系统重建视图时同步重启原编辑器。其他编辑器生命周期仍按原逻辑清理。
        if (rebuildingForRotation && restarting) return
        clearEditor()
        val type = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        noSuggestions = type == InputType.TYPE_CLASS_TEXT &&
            info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
        val privateField = when (type) {
            InputType.TYPE_CLASS_TEXT -> variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            )
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
        sensitive = privateField || info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        direct = privateField || type != InputType.TYPE_CLASS_TEXT || variation in setOf(
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
        )
        selectionStart = info.initialSelStart
        selectionEnd = info.initialSelEnd
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        active = true
        updateClipboardListener()
        if (wasHidden) loadPlacement()
        wasHidden = false
        updateKeyboard()
        showPanel()
        if (rebuildingForRotation) renderCandidates(resetScroll = false) else updateCandidates()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val expected = if (newSelStart == newSelEnd) expectedSelections.indexOf(newSelStart) else -1
        if (expected >= 0) {
            repeat(expected + 1) { expectedSelections.removeFirst() }
            if (expectedSelections.isNotEmpty()) return
        } else if (selectionStart >= 0 && (selectionStart != newSelStart || selectionEnd != newSelEnd)) {
            expectedSelections.clear()
            code = ""
            previous = ""
            updateCandidates()
        }
        selectionStart = newSelStart
        selectionEnd = newSelEnd
    }

    private fun clearEditor() {
        active = false
        updateClipboardListener()
        currentClipboardText = null
        expectedSelections.clear()
        code = ""
        previous = ""
        mode = PanelContent.Mode.KEYS
        rows = KeyboardLayout.rows
        updateKeyboard()
        keyboardView?.cancelGesture()
        showPanel()
        updateCandidates()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        if (englishComposition) finishCode(raw = true)
        clearEditor()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        clearEditor()
        super.onFinishInput()
    }

    override fun onWindowHidden() {
        wasHidden = true
        clearEditor()
        super.onWindowHidden()
    }

    override fun onDestroy() {
        clearEditor()
        serviceScope.cancel()
        CoroutineScope(Dispatchers.IO).launch { RimeEngine.close() }
        super.onDestroy()
    }

    companion object {
        const val ORIENTATION_LAND = "land"
        const val ORIENTATION_PORT = "port"
    }
}
