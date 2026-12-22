package com.yaksh.nothingwidgets

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.yaksh.nothingwidgets.data.ClockStyle
import com.yaksh.nothingwidgets.data.ThemeStyle
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.data.WidgetThemes
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.util.RingerMode
import com.yaksh.nothingwidgets.util.StepReader
import com.yaksh.nothingwidgets.widget.MinuteTicker
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.StepsWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetRenderCoordinator
import com.yaksh.nothingwidgets.widget.renderers.WidgetRenderer
import com.yaksh.nothingwidgets.widget.renderers.faces.ClockFaces
import java.text.NumberFormat

/**
 * The one screen.
 *
 * It is organised by *widget*, not by setting: each entry in
 * [WidgetRenderCoordinator.catalog] gets a card, and that widget's own settings live inside
 * it. Before this the screen was a single column of unrelated panels — theme, step goal,
 * screen-time budget, permissions, pin list — each carrying a paragraph of explanation, so
 * changing the step goal meant scrolling past everything that had nothing to do with steps.
 *
 * Three tabs, switched by swapping visibility. There is no ViewPager because there are no
 * dependencies in this project at all, and three panes do not justify one.
 */
class MainActivity : Activity() {

    // ── Shell
    private lateinit var rootColumn: LinearLayout
    private lateinit var tabWidgets: TextView
    private lateinit var tabLook: TextView
    private lateinit var tabSystem: TextView
    private lateinit var paneWidgets: LinearLayout
    private lateinit var paneLook: LinearLayout
    private lateinit var paneSystem: LinearLayout

    // ── Look tab
    private lateinit var themeOpacityValue: TextView
    private lateinit var themeOpacitySeekBar: SeekBar
    private lateinit var themeAccentRow: LinearLayout
    private lateinit var themeDarkButton: Button
    private lateinit var themeLightButton: Button
    private lateinit var themeDynamicButton: Button

    // ── System tab
    private lateinit var ringerStatus: TextView
    private lateinit var statusBody: TextView
    private lateinit var refreshButton: Button
    private lateinit var notificationPermissionButton: Button

    /**
     * Controls that live inside a widget's card. Nullable because a card is only built for
     * a widget that declares a settings layout, and because ids repeat across cards — every
     * lookup below is scoped to one card's settings view rather than to the Activity.
     */
    private var clockFaceRow: LinearLayout? = null
    private var clockColorRow: LinearLayout? = null
    private var clockOpacityValue: TextView? = null
    private var clockOpacitySeekBar: SeekBar? = null
    private var goalValue: TextView? = null
    private var goalSummary: TextView? = null
    private var goalSeekBar: SeekBar? = null
    private var activityPermissionButton: Button? = null
    private var notificationPolicyButton: Button? = null
    private var timerAlertBody: TextView? = null
    private var timerNotificationButton: Button? = null

    private var pendingStepGoal = WidgetPrefs.DEFAULT_STEP_GOAL

    private val cards = mutableListOf<WidgetCard>()

    /** A card, plus the pieces of it that have to be refreshed as state changes. */
    private class WidgetCard(
        val renderer: WidgetRenderer,
        val root: View,
        val subtitle: TextView,
        val add: TextView,
        val chevron: ImageView,
        val settingsHost: LinearLayout,
        /** Live-sync label and button, present only on the widgets that offer it. */
        val liveSyncBody: TextView?,
        val liveSyncButton: Button?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bindShell()
        applyWindowInsets()
        configureTabs()
        buildWidgetCards()
        configureThemeControls()
        configureSystemTab()
        showTab(paneWidgets)
    }

    override fun onResume() {
        super.onResume()
        SensorServiceController.sync(this)
        // The one full repaint on the way in. The service no longer repaints on start, and
        // opening the app is the natural moment to correct anything changed behind our back
        // (a permission revoked in Settings, a theme changed while nothing was listening).
        WidgetRenderCoordinator.updateAll(this)
        // A drawn face or Steps widget pinned while the app was closed may never have armed
        // its tick.
        MinuteTicker.sync(this)
        updateStatus()
        readSteps()
    }

    /**
     * A fresh step count, read while the app is on screen: the one moment a read is sure to
     * get an answer (see [StepReader]). It also covers a tap on the Steps widget, which
     * opens the app. Repaints Steps itself if the count moved; the status line follows.
     */
    private fun readSteps() {
        StepReader.refreshAsync(this) {
            runOnUiThread { if (!isDestroyed) updateStatus() }
        }
    }

    private fun bindShell() {
        rootColumn = findViewById(R.id.rootColumn)
        tabWidgets = findViewById(R.id.tabWidgets)
        tabLook = findViewById(R.id.tabLook)
        tabSystem = findViewById(R.id.tabSystem)
        paneWidgets = findViewById(R.id.paneWidgets)
        paneLook = findViewById(R.id.paneLook)
        paneSystem = findViewById(R.id.paneSystem)
        themeOpacityValue = findViewById(R.id.themeOpacityValue)
        themeOpacitySeekBar = findViewById(R.id.themeOpacitySeekBar)
        themeAccentRow = findViewById(R.id.themeAccentRow)
        themeDarkButton = findViewById(R.id.themeDarkButton)
        themeLightButton = findViewById(R.id.themeLightButton)
        themeDynamicButton = findViewById(R.id.themeDynamicButton)
        ringerStatus = findViewById(R.id.ringerStatus)
        statusBody = findViewById(R.id.statusBody)
        refreshButton = findViewById(R.id.refreshButton)
        notificationPermissionButton = findViewById(R.id.notificationPermissionButton)
    }

    /** Edge-to-edge: the column owns the insets so the tab bar clears the status bar. */
    private fun applyWindowInsets() {
        rootColumn.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
    }

    private fun configureTabs() {
        listOf(tabWidgets to paneWidgets, tabLook to paneLook, tabSystem to paneSystem)
            .forEach { (tab, pane) -> tab.setOnClickListener { tap(it); showTab(pane) } }
    }

    private fun showTab(selected: LinearLayout) {
        listOf(tabWidgets to paneWidgets, tabLook to paneLook, tabSystem to paneSystem)
            .forEach { (tab, pane) ->
                val isSelected = pane === selected
                pane.visibility = if (isSelected) View.VISIBLE else View.GONE
                tab.isSelected = isSelected
                tab.setBackgroundResource(
                    if (isSelected) R.drawable.bg_action_button else 0
                )
                tab.setTextColor(
                    getColor(if (isSelected) R.color.app_on_fill else R.color.app_text_secondary)
                )
            }
    }

    // ────────────────────────────────────────────────────────────── Widgets tab

    /**
     * One card per catalogue entry, so adding a widget still needs no change to this screen
     * beyond the renderer declaring its own description and settings layout.
     */
    private fun buildWidgetCards() {
        WidgetRenderCoordinator.catalog.forEach { renderer ->
            val root = layoutInflater.inflate(R.layout.row_widget_card, paneWidgets, false)
            val header = root.findViewById<View>(R.id.cardHeader)
            val chevron = root.findViewById<ImageView>(R.id.cardChevron)
            val settingsHost = root.findViewById<LinearLayout>(R.id.cardSettings)
            val add = root.findViewById<TextView>(R.id.cardAdd)

            root.findViewById<TextView>(R.id.cardTitle).setText(renderer.nameRes)
            // Every card has an "Add"; spoken alone, TalkBack cannot say which widget it adds.
            add.contentDescription = getString(R.string.card_add_desc, getString(renderer.nameRes))

            var liveSyncBody: TextView? = null
            var liveSyncButton: Button? = null
            if (renderer.settingsLayout != 0) {
                val settings = layoutInflater.inflate(renderer.settingsLayout, settingsHost, false)
                settingsHost.addView(settings)
                wireSettings(renderer, settings)
                liveSyncBody = settings.findViewById(R.id.liveSyncBody)
                liveSyncButton = settings.findViewById(R.id.liveSyncButton)
                header.setOnClickListener { tap(it); toggleCard(settingsHost, chevron) }
            } else {
                chevron.visibility = View.GONE
            }

            add.setOnClickListener { tap(it); requestPin(renderer.providerClass) }
            paneWidgets.addView(root)
            cards += WidgetCard(
                renderer, root,
                root.findViewById(R.id.cardSubtitle), add, chevron, settingsHost,
                liveSyncBody, liveSyncButton
            )
        }
    }

    private fun toggleCard(settingsHost: View, chevron: ImageView) {
        val opening = settingsHost.visibility != View.VISIBLE
        settingsHost.visibility = if (opening) View.VISIBLE else View.GONE
        chevron.animate().rotation(if (opening) 180f else 0f).setDuration(150).start()
        chevron.contentDescription =
            getString(if (opening) R.string.card_settings_hide else R.string.card_settings)
    }

    /** Dispatches to the right wiring for whichever settings block the renderer declared. */
    private fun wireSettings(renderer: WidgetRenderer, settings: View) {
        if (settings.findViewById<View?>(R.id.clockFaceRow) != null) wireClockSettings(settings)
        if (settings.findViewById<View?>(R.id.goalSeekBar) != null) wireStepsSettings(settings)
        renderer.liveSyncTarget?.let { wireLiveSync(settings, renderer, it) }
        settings.findViewById<Button?>(R.id.notificationPolicyButton)?.let { button ->
            notificationPolicyButton = button
            button.setOnClickListener {
                tap(it)
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
        }
        settings.findViewById<Button?>(R.id.timerNotificationButton)?.let { button ->
            timerNotificationButton = button
            timerAlertBody = settings.findViewById(R.id.timerAlertBody)
            button.setOnClickListener { tap(it); requestNotificationPermission() }
        }
    }

    private fun wireLiveSync(
        settings: View,
        renderer: WidgetRenderer,
        target: WidgetPrefs.LiveSyncTarget
    ) {
        settings.findViewById<Button>(R.id.liveSyncButton).setOnClickListener {
            tap(it)
            val next = !WidgetPrefs.isLiveSyncEnabled(this, target)
            WidgetPrefs.setLiveSyncEnabled(this, target, next)
            SensorServiceController.sync(this)
            // Only this widget's state can have drifted while it was not following; the
            // rest of the set is untouched by the switch.
            WidgetRenderCoordinator.updateProvider(this, renderer.providerClass)
            updateStatus()
        }
    }

    // ────────────────────────────────────────────────────────────── Clock card

    private fun wireClockSettings(settings: View) {
        val faceRow = settings.findViewById<LinearLayout>(R.id.clockFaceRow)
        val colorRow = settings.findViewById<LinearLayout>(R.id.clockColorRow)
        clockFaceRow = faceRow
        clockColorRow = colorRow
        clockOpacityValue = settings.findViewById(R.id.clockOpacityValue)
        clockOpacitySeekBar = settings.findViewById(R.id.clockOpacitySeekBar)
        settings.findViewById<TextView>(R.id.clockFaceHint).setText(R.string.clock_face_hint)

        ClockStyle.entries.forEach { style ->
            val chip = layoutInflater.inflate(R.layout.row_clock_face, faceRow, false)
            val sample = chip.findViewById<TextView>(R.id.clockFaceSample)
            sample.text = CLOCK_SAMPLE_TIME
            // The chip previews the real face, so it loads the real font. getFont is the
            // framework's own (API 26+), which is why this works without AndroidX.
            if (style.fontRes != 0) sample.typeface = resources.getFont(style.fontRes)
            if (style == ClockStyle.FLAP) sample.setBackgroundResource(R.drawable.bg_clock_flap)
            if (style.kind == ClockStyle.Kind.CANVAS) {
                sample.visibility = View.GONE
                chip.findViewById<ImageView>(R.id.clockFacePreview).visibility = View.VISIBLE
            }
            chip.findViewById<TextView>(R.id.clockFaceLabel).setText(style.labelRes)
            // Spoken as the face's name alone: the "09:47" sample is the same on every chip.
            chip.contentDescription = getString(style.labelRes)
            chip.setOnClickListener {
                tap(it)
                WidgetPrefs.writeClockStyle(this, style)
                syncClockFromPrefs()
                repaintAllWidgets()
            }
            faceRow.addView(chip)
        }

        clockColors().forEachIndexed { index, color ->
            val swatch = layoutInflater.inflate(R.layout.row_accent_swatch, colorRow, false)
            val isThemeSwatch = color == WidgetPrefs.CLOCK_COLOR_THEME
            (swatch as ImageView).imageTintList = ColorStateList.valueOf(
                if (isThemeSwatch) getColor(R.color.app_text_muted) else color
            )
            // The first swatch is not a colour, it is "give it back to the theme" — which a
            // screen reader has no way to tell from a grey circle.
            swatch.contentDescription = getString(
                R.string.clock_color_desc,
                getString(
                    if (isThemeSwatch) R.string.clock_color_theme
                    else WidgetThemes.ACCENT_NAMES[index - 1]
                )
            )
            swatch.setOnClickListener {
                tap(it)
                WidgetPrefs.writeClockColor(this, color)
                syncClockFromPrefs()
                repaintAllWidgets()
            }
            colorRow.addView(swatch)
        }

        clockOpacitySeekBar?.apply {
            max = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    clockOpacityValue?.text = getString(R.string.theme_opacity_value, progress)
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit

                override fun onStopTrackingTouch(bar: SeekBar) {
                    tap(bar)
                    WidgetPrefs.writeClockOpacity(this@MainActivity, bar.progress)
                    repaintAllWidgets()
                }
            })
        }
        syncClockFromPrefs()
    }

    /**
     * The chip's preview of a canvas face: the real [ClockFaces] drawing at the sample
     * time, inked to sit on the chip rather than on a widget card.
     */
    private fun facePreview(style: ClockStyle, ink: Int, selected: Boolean): android.graphics.Bitmap {
        val density = resources.displayMetrics.density
        val previewW = resources.getDimension(R.dimen.clock_preview_width) / density
        val previewH = resources.getDimension(R.dimen.clock_preview_height) / density
        val faded = android.graphics.Color.argb(
            153, android.graphics.Color.red(ink), android.graphics.Color.green(ink), android.graphics.Color.blue(ink)
        )
        val accent = if (selected) ink else WidgetPrefs.readThemeAccent(this).let {
            // Mono's white accent vanishes on the light app surface; fall back to the ink.
            if (it == WidgetThemes.ACCENTS[0]) ink else it
        }
        val spec = ClockFaces.spec(
            widthDp = previewW,
            heightDp = previewH,
            displayDensity = density,
            time = CLOCK_SAMPLE_DATE_TIME,
            is24Hour = true,
            primary = ink,
            secondary = faded,
            muted = faded,
            accent = accent,
            track = android.graphics.Color.argb(
                if (selected) 70 else 40,
                android.graphics.Color.red(ink), android.graphics.Color.green(ink), android.graphics.Color.blue(ink)
            ),
            // A selected chip is filled with the opposite of the surface, so it flips too.
            isLight = selected == isNightMode()
        )
        return ClockFaces.bitmap(this, style, spec)
    }

    private fun isNightMode(): Boolean = resources.configuration.isNightModeActive

    /** "Theme" first, so handing the clock back to the theme is a tap and not a reset. */
    private fun clockColors(): IntArray =
        intArrayOf(WidgetPrefs.CLOCK_COLOR_THEME) + WidgetThemes.ACCENTS

    private fun syncClockFromPrefs() {
        val opacity = WidgetPrefs.readClockOpacity(this)
        clockOpacitySeekBar?.progress = opacity
        clockOpacityValue?.text = getString(R.string.theme_opacity_value, opacity)

        val style = WidgetPrefs.readClockStyle(this)
        clockFaceRow?.children()?.forEachIndexed { index, chip ->
            val selected = ClockStyle.entries[index] == style
            chip.isSelected = selected
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_action_button else R.drawable.bg_action_button_secondary
            )
            val ink = getColor(if (selected) R.color.app_on_fill else R.color.app_text)
            chip.findViewById<TextView>(R.id.clockFaceSample).setTextColor(ink)
            val face = ClockStyle.entries[index]
            if (face.kind == ClockStyle.Kind.CANVAS) {
                chip.findViewById<ImageView>(R.id.clockFacePreview)
                    .setImageBitmap(facePreview(face, ink, selected))
            }
            chip.findViewById<TextView>(R.id.clockFaceLabel).setTextColor(
                getColor(if (selected) R.color.app_on_fill else R.color.app_text_secondary)
            )
        }

        // A ring around the chosen swatch: the swatch is already a solid colour, so
        // selection cannot be shown by filling it the way the face chips are.
        val chosen = WidgetPrefs.readClockColor(this)
        val colors = clockColors()
        clockColorRow?.children()?.forEachIndexed { index, swatch ->
            markSwatch(swatch, colors[index] == chosen)
        }
    }

    // ────────────────────────────────────────────────────────────── Steps card

    private fun wireStepsSettings(settings: View) {
        goalValue = settings.findViewById(R.id.goalValue)
        goalSummary = settings.findViewById(R.id.goalSummary)
        goalSeekBar = settings.findViewById(R.id.goalSeekBar)
        activityPermissionButton = settings.findViewById(R.id.activityPermissionButton)

        activityPermissionButton?.setOnClickListener {
            tap(it)
            requestPermissions(
                arrayOf(Manifest.permission.ACTIVITY_RECOGNITION), REQUEST_ACTIVITY_PERMISSION
            )
        }
        goalSeekBar?.apply {
            max = GOAL_MAX_PROGRESS
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    pendingStepGoal = progressToGoal(progress)
                    updateGoalUi(pendingStepGoal)
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit

                override fun onStopTrackingTouch(bar: SeekBar) {
                    tap(bar)
                    WidgetPrefs.writeStepGoal(this@MainActivity, pendingStepGoal)
                    WidgetRenderCoordinator.updateProvider(
                        this@MainActivity, StepsWidgetProvider::class.java
                    )
                    updateStatus()
                }
            })
        }
        pendingStepGoal = WidgetPrefs.readStepGoal(this).coerceIn(GOAL_MIN, GOAL_MAX)
        goalSeekBar?.progress = goalToProgress(pendingStepGoal)
        updateGoalUi(pendingStepGoal)
    }

    private fun updateGoalUi(goalSteps: Int) {
        val formatted = NumberFormat.getIntegerInstance().format(goalSteps)
        goalValue?.text = formatted
        goalSummary?.text = getString(R.string.goal_summary, formatted)
        // Without this TalkBack reads the bar's raw position as a percentage.
        goalSeekBar?.stateDescription = goalSummary?.text
    }

    // ───────────────────────────────────────────────────────────── Look tab

    private fun configureThemeControls() {
        themeDarkButton.setOnClickListener { tap(it); applyThemeStyle(ThemeStyle.DARK) }
        themeLightButton.setOnClickListener { tap(it); applyThemeStyle(ThemeStyle.LIGHT) }
        themeDynamicButton.setOnClickListener { tap(it); applyThemeStyle(ThemeStyle.DYNAMIC) }

        themeOpacitySeekBar.max = 100
        themeOpacitySeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                themeOpacityValue.text = getString(R.string.theme_opacity_value, progress)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit

            override fun onStopTrackingTouch(bar: SeekBar) {
                tap(bar)
                WidgetPrefs.writeThemeOpacity(this@MainActivity, bar.progress)
                repaintAllWidgets()
            }
        })

        WidgetThemes.ACCENTS.forEachIndexed { index, color ->
            val swatch = layoutInflater.inflate(R.layout.row_accent_swatch, themeAccentRow, false)
            (swatch as ImageView).imageTintList = ColorStateList.valueOf(color)
            swatch.contentDescription = getString(
                R.string.theme_accent_desc, getString(WidgetThemes.ACCENT_NAMES[index])
            )
            swatch.setOnClickListener {
                tap(it)
                WidgetPrefs.writeThemeAccent(this, color)
                syncThemeFromPrefs()
                repaintAllWidgets()
            }
            themeAccentRow.addView(swatch)
        }

        syncThemeFromPrefs()
    }

    private fun applyThemeStyle(style: ThemeStyle) {
        WidgetPrefs.writeThemeStyle(this, style)
        syncThemeFromPrefs()
        repaintAllWidgets()
    }

    private fun syncThemeFromPrefs() {
        val opacity = WidgetPrefs.readThemeOpacity(this)
        themeOpacitySeekBar.progress = opacity
        themeOpacityValue.text = getString(R.string.theme_opacity_value, opacity)

        // The selected style reads as filled; the others stay outlined.
        val style = WidgetPrefs.readThemeStyle(this)
        listOf(
            themeDarkButton to ThemeStyle.DARK,
            themeLightButton to ThemeStyle.LIGHT,
            themeDynamicButton to ThemeStyle.DYNAMIC
        ).forEach { (button, buttonStyle) ->
            val selected = style == buttonStyle
            button.isSelected = selected
            button.setBackgroundResource(
                if (selected) R.drawable.bg_action_button else R.drawable.bg_action_button_secondary
            )
            button.setTextColor(getColor(if (selected) R.color.app_on_fill else R.color.app_text))
        }

        // The accent only applies to the fixed palettes; a wallpaper theme derives its own.
        themeAccentRow.alpha = if (style == ThemeStyle.DYNAMIC) 0.4f else 1f
        val accent = WidgetPrefs.readThemeAccent(this)
        themeAccentRow.children().forEachIndexed { index, swatch ->
            markSwatch(swatch, WidgetThemes.ACCENTS[index] == accent)
        }
    }

    /** The ring shows the choice; isSelected is what makes TalkBack say "selected". */
    private fun markSwatch(swatch: View, selected: Boolean) {
        swatch.isSelected = selected
        swatch.setBackgroundResource(
            if (selected) R.drawable.bg_swatch_ring else R.drawable.bg_swatch_outline
        )
    }

    // ─────────────────────────────────────────────────────────── System tab

    private fun configureSystemTab() {
        refreshButton.setOnClickListener {
            tap(it)
            SensorServiceController.sync(this)
            repaintAllWidgets()
            readSteps()
        }
        notificationPermissionButton.setOnClickListener { tap(it); requestNotificationPermission() }
    }

    /**
     * Asks for POST_NOTIFICATIONS, from the System tab or the Timer card.
     *
     * Once the user has refused for good, requestPermissions returns "denied" without showing
     * anything, and the button would look broken. Android reports that state only as "asked
     * before, and no rationale wanted", so the first ask is remembered and, after it, a
     * request the system would swallow opens the app's notification settings instead.
     */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val prefs = getPreferences(MODE_PRIVATE)
        if (prefs.getBoolean(PREF_NOTIFICATIONS_ASKED, false) &&
            !shouldShowRequestPermissionRationale(permission)
        ) {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
            return
        }
        prefs.edit().putBoolean(PREF_NOTIFICATIONS_ASKED, true).apply()
        requestPermissions(arrayOf(permission), REQUEST_NOTIFICATION_PERMISSION)
    }

    /** A theme change touches every widget, so this is the one place that repaints them all. */
    private fun repaintAllWidgets() {
        WidgetRenderCoordinator.updateAll(this)
        // Switching to or away from a drawn clock face starts or stops the minute tick.
        MinuteTicker.sync(this)
        updateStatus()
    }

    private fun updateStatus() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        val sensorManager = getSystemService(SensorManager::class.java)
        val ringState = AudioController.snapshot(this)
        val stepSnapshot = WidgetPrefs.currentSteps(this)
        val numberFormatter = NumberFormat.getIntegerInstance()

        val policyGranted = notificationManager.isNotificationPolicyAccessGranted
        val activityGranted = SensorServiceController.isActivityRecognitionGranted(this)
        val hasStepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        // POST_NOTIFICATIONS only exists from API 33. Below that there is nothing to ask for.
        val notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

        ringerStatus.text = when (ringState.mode) {
            RingerMode.SILENT -> getString(R.string.status_ringer_silent)
            RingerMode.VIBRATE -> getString(R.string.status_ringer_vibrate)
            RingerMode.NORMAL -> getString(R.string.status_ringer_ring, ringState.volume)
        }

        // One TextView of newline-separated lines rather than a view per line: the list
        // grows with every widget, and a view each is what pushed this screen past the
        // point where inflating it was free.
        statusBody.text = buildList {
            add(if (policyGranted) getString(R.string.status_policy_ready)
                else getString(R.string.status_policy_needed))
            add(if (notificationsGranted) getString(R.string.status_notifications_ready)
                else getString(R.string.status_notifications_needed))
            add(
                when {
                    !hasStepSensor -> getString(R.string.status_steps_missing_sensor)
                    !activityGranted -> getString(R.string.status_steps_permission_needed)
                    stepSnapshot.updatedAt == 0L -> getString(R.string.status_steps_waiting)
                    else -> getString(
                        R.string.status_steps_ready,
                        numberFormatter.format(stepSnapshot.todaySteps),
                        numberFormatter.format(stepSnapshot.goalSteps)
                    )
                }
            )
            add(if (SensorServiceController.shouldRun(this@MainActivity)) {
                getString(R.string.status_service_running)
            } else {
                getString(R.string.status_service_idle)
            })
        }.joinToString("\n")

        notificationPermissionButton.isEnabled = !notificationsGranted
        // The timer's "done" notification is silent without the permission, so the card asks
        // for it there too, and drops the ask once it is granted.
        timerNotificationButton?.visibility = if (notificationsGranted) View.GONE else View.VISIBLE
        timerAlertBody?.setText(
            if (notificationsGranted) R.string.settings_timer_alerts_on
            else R.string.settings_timer_alerts_needed
        )
        notificationPolicyButton?.isEnabled = !policyGranted
        activityPermissionButton?.isEnabled = hasStepSensor && !activityGranted

        refreshCards()
    }

    /** Keeps every card's subtitle, availability and live-sync label in step with reality. */
    private fun refreshCards() {
        val appWidgetManager = getSystemService(AppWidgetManager::class.java)
        cards.forEach { card ->
            val available = card.renderer.isAvailable(this)
            val pinned = card.renderer.widgetIds(this, appWidgetManager).size

            // A widget pinned before it became unavailable (or on a phone without the
            // hardware) is still on the home screen, so the count is kept either way.
            val lead = getString(
                if (available) card.renderer.descriptionRes else R.string.card_unavailable
            )
            card.subtitle.text = if (pinned > 0) {
                lead + "  ·  " + getString(R.string.card_pinned_one, pinned)
            } else {
                lead
            }
            card.add.isEnabled = available
            card.root.alpha = if (available) 1f else 0.45f

            val target = card.renderer.liveSyncTarget ?: return@forEach
            val on = WidgetPrefs.isLiveSyncEnabled(this, target)
            card.liveSyncButton?.setText(if (on) R.string.action_sync_off else R.string.action_sync_on)
            card.liveSyncBody?.setText(
                when {
                    on -> R.string.live_sync_on
                    target == WidgetPrefs.LiveSyncTarget.BATTERY -> R.string.live_sync_off_battery
                    else -> R.string.live_sync_off
                }
            )
        }
    }

    private fun requestPin(providerClass: Class<out AppWidgetProvider>) {
        val appWidgetManager = getSystemService(AppWidgetManager::class.java)
        val provider = ComponentName(this, providerClass)

        if (appWidgetManager.isRequestPinAppWidgetSupported) {
            appWidgetManager.requestPinAppWidget(provider, null, null)
            return
        }

        startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        Toast.makeText(this, R.string.pin_fallback_message, Toast.LENGTH_SHORT).show()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_ACTIVITY_PERMISSION ||
            requestCode == REQUEST_NOTIFICATION_PERMISSION
        ) {
            SensorServiceController.sync(this)
            WidgetRenderCoordinator.updateAll(this)
            updateStatus()
        }
    }

    private fun tap(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun LinearLayout.children(): List<View> = (0 until childCount).map { getChildAt(it) }

    private fun goalToProgress(goalSteps: Int): Int =
        ((goalSteps - GOAL_MIN) / GOAL_STEP).coerceIn(0, GOAL_MAX_PROGRESS)

    private fun progressToGoal(progress: Int): Int =
        GOAL_MIN + (progress.coerceIn(0, GOAL_MAX_PROGRESS) * GOAL_STEP)

    companion object {
        /** Shown on every face chip; picked for digits with distinct shapes. */
        private const val CLOCK_SAMPLE_TIME = "09:47"

        /** The same sample for the canvas faces, which also draw a day and date. */
        private val CLOCK_SAMPLE_DATE_TIME: java.time.LocalDateTime =
            java.time.LocalDateTime.of(2026, 3, 12, 9, 47)

        private const val REQUEST_ACTIVITY_PERMISSION = 2
        private const val REQUEST_NOTIFICATION_PERMISSION = 3
        private const val PREF_NOTIFICATIONS_ASKED = "notifications_asked"
        private const val GOAL_MIN = 3_000
        private const val GOAL_MAX = 20_000
        private const val GOAL_STEP = 500
        private const val GOAL_MAX_PROGRESS = (GOAL_MAX - GOAL_MIN) / GOAL_STEP
    }
}
