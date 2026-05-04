package com.yaksh.nothingwidgets

import android.Manifest
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.widget.CompassWidgetProvider
import com.yaksh.nothingwidgets.widget.FidgetSpinnerWidgetProvider
import com.yaksh.nothingwidgets.widget.RingerToggleWidgetProvider
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.StepsWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetPresence
import com.yaksh.nothingwidgets.widget.WidgetRenderCoordinator
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * PATCH 2 FIX (arch): Migrated from [android.app.Activity] → [AppCompatActivity].
 *
 * Benefits:
 *  - Backported Material theming and `ViewCompat` helpers.
 *  - `onBackPressedDispatcher` (modern back-press handling — avoids deprecation on API 33+).
 *  - Edge-to-edge support via `WindowCompat`.
 *  - Required for any future Jetpack / Compose adoption.
 *
 * Requires adding `androidx.appcompat:appcompat` to dependencies in build.gradle.kts:
 *   implementation("androidx.appcompat:appcompat:1.7.0")
 *
 * PATCH 2 FIX (ux): `updateStatus()` now reflects the silent ringer mode introduced in
 * Patch 1's AudioController fix.
 *
 * PATCH 2 FIX (perf): `updateStatus()` now calls `WidgetPresence.allIds()` once (one
 * AppWidgetManager binder call) instead of three separate calls.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var mainScroll: ScrollView
    private lateinit var stepsHistorySection: View
    private lateinit var ringerStatus: TextView
    private lateinit var policyStatus: TextView
    private lateinit var stepsStatus: TextView
    private lateinit var compassStatus: TextView
    private lateinit var widgetStatus: TextView
    private lateinit var serviceStatus: TextView
    private lateinit var notificationPolicyButton: Button
    private lateinit var activityPermissionButton: Button
    private lateinit var pinRingerButton: Button
    private lateinit var pinStepsButton: Button
    private lateinit var pinCompassButton: Button
    private lateinit var pinFidgetButton: Button
    private lateinit var refreshButton: Button
    private lateinit var goalValue: TextView
    private lateinit var goalSummary: TextView
    private lateinit var goalSeekBar: SeekBar
    private lateinit var historySummary: TextView
    private lateinit var historyAverage: TextView
    private lateinit var historyBest: TextView
    private lateinit var stepsHistoryRows: LinearLayout

    private var pendingStepGoal = WidgetPrefs.DEFAULT_STEP_GOAL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bindViews()
        configureGoalControls()

        notificationPolicyButton.setOnClickListener {
            tap(it)
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }

        activityPermissionButton.setOnClickListener {
            tap(it)
            requestPermissions(
                arrayOf(Manifest.permission.ACTIVITY_RECOGNITION),
                REQUEST_ACTIVITY_PERMISSION
            )
        }

        pinRingerButton.setOnClickListener {
            tap(it)
            requestPin(RingerToggleWidgetProvider::class.java)
        }

        pinStepsButton.setOnClickListener {
            tap(it)
            requestPin(StepsWidgetProvider::class.java)
        }

        pinCompassButton.setOnClickListener {
            tap(it)
            requestPin(CompassWidgetProvider::class.java)
        }

        pinFidgetButton.setOnClickListener {
            tap(it)
            requestPin(FidgetSpinnerWidgetProvider::class.java)
        }

        refreshButton.setOnClickListener {
            tap(it)
            WidgetRenderCoordinator.updateAll(this)
            SensorServiceController.sync(this)
            updateStatus()
        }

        handleOpenIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        syncGoalFromPrefs()
        SensorServiceController.sync(this)
        WidgetRenderCoordinator.updateAll(this)
        updateStatus()
    }

    private fun updateStatus() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        val sensorManager = getSystemService(SensorManager::class.java)
        val ringState = AudioController.snapshot(this)
        val stepSnapshot = WidgetPrefs.currentSteps(this)
        val compassSnapshot = WidgetPrefs.currentCompass(this)

        val policyGranted = notificationManager.isNotificationPolicyAccessGranted
        val activityGranted = SensorServiceController.isActivityRecognitionGranted(this)
        val hasStepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        val hasCompassSensor = SensorServiceController.hasCompassSupport(this)
        val numberFormatter = NumberFormat.getIntegerInstance()

        // FIX (ux): Status now reflects silent mode introduced in Patch 1.
        ringerStatus.text = when {
            ringState.isSilent  -> getString(R.string.status_ringer_silent)
            ringState.isVibrate -> getString(R.string.status_ringer_vibrate)
            else                -> getString(R.string.status_ringer_ring, ringState.volume)
        }

        policyStatus.text = if (policyGranted) {
            getString(R.string.status_policy_ready)
        } else {
            getString(R.string.status_policy_needed)
        }

        stepsStatus.text = when {
            !hasStepSensor -> getString(R.string.status_steps_missing_sensor)
            !activityGranted -> getString(R.string.status_steps_permission_needed)
            stepSnapshot.updatedAt == 0L -> getString(R.string.status_steps_waiting)
            else -> getString(
                R.string.status_steps_ready,
                numberFormatter.format(stepSnapshot.todaySteps),
                numberFormatter.format(stepSnapshot.goalSteps)
            )
        }

        compassStatus.text = when {
            !hasCompassSensor -> getString(R.string.status_compass_missing_sensor)
            compassSnapshot.updatedAt == 0L -> getString(R.string.status_compass_waiting)
            else -> getString(
                R.string.status_compass_ready,
                compassSnapshot.degrees,
                compassSnapshot.cardinal
            )
        }

        // FIX (perf): Single AppWidgetManager binder call via allIds() instead of three.
        val allIds = WidgetPresence.allIds(this)
        widgetStatus.text = getString(
            R.string.status_widgets_live,
            allIds.ringerIds.size,
            allIds.stepsIds.size,
            allIds.compassIds.size,
            allIds.fidgetIds.size
        )

        serviceStatus.text = if (SensorServiceController.shouldRun(this)) {
            getString(R.string.status_service_running)
        } else {
            getString(R.string.status_service_idle)
        }

        notificationPolicyButton.isEnabled = !policyGranted
        activityPermissionButton.isEnabled = hasStepSensor && !activityGranted
        pinStepsButton.isEnabled = hasStepSensor
        pinCompassButton.isEnabled = hasCompassSensor
        updateStepHistory()
    }

    private fun requestPin(providerClass: Class<out AppWidgetProvider>) {
        val appWidgetManager = getSystemService(AppWidgetManager::class.java)
        val provider = ComponentName(this, providerClass)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            appWidgetManager.isRequestPinAppWidgetSupported
        ) {
            appWidgetManager.requestPinAppWidget(provider, null, null)
            return
        }

        startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        Toast.makeText(this, R.string.pin_fallback_message, Toast.LENGTH_SHORT).show()
    }

    private fun tap(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun configureGoalControls() {
        goalSeekBar.max = GOAL_MAX_PROGRESS
        goalSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                pendingStepGoal = progressToGoal(progress)
                updateGoalUi(pendingStepGoal)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                tap(seekBar)
                persistGoal()
            }
        })
        syncGoalFromPrefs()
    }

    private fun syncGoalFromPrefs() {
        pendingStepGoal = WidgetPrefs.readStepGoal(this).coerceIn(GOAL_MIN, GOAL_MAX)
        goalSeekBar.progress = goalToProgress(pendingStepGoal)
        updateGoalUi(pendingStepGoal)
    }

    private fun updateGoalUi(goalSteps: Int) {
        val formatted = NumberFormat.getIntegerInstance().format(goalSteps)
        goalValue.text = formatted
        goalSummary.text = getString(R.string.goal_summary, formatted)
    }

    private fun persistGoal() {
        WidgetPrefs.writeStepGoal(this, pendingStepGoal)
        WidgetRenderCoordinator.updateProvider(this, StepsWidgetProvider::class.java)
        updateStatus()
    }

    private fun updateStepHistory() {
        val history = WidgetPrefs.readStepHistory(this)
        val numberFormatter = NumberFormat.getIntegerInstance()
        val totalSteps = history.sumOf { it.steps }
        val averageSteps = if (history.isEmpty()) 0 else totalSteps / history.size
        val bestDay = history.maxByOrNull { it.steps }

        historySummary.text = getString(
            R.string.history_summary,
            numberFormatter.format(totalSteps)
        )
        historyAverage.text = getString(
            R.string.history_average,
            numberFormatter.format(averageSteps)
        )
        historyBest.text = getString(
            R.string.history_best,
            bestDay?.let { formatHistoryDate(it.dateKey) } ?: formatHistoryDate(LocalDate.now().toString()),
            numberFormatter.format(bestDay?.steps ?: 0)
        )

        stepsHistoryRows.removeAllViews()
        history.forEach { record ->
            val row = LinearLayout(this).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 7, 0, 7)
            }
            val dateView = TextView(this).apply {
                text = formatHistoryDate(record.dateKey)
                setTextColor(getColor(R.color.text_secondary))
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val stepsView = TextView(this).apply {
                text = numberFormatter.format(record.steps)
                setTextColor(getColor(R.color.text_primary))
                textSize = 14f
                gravity = android.view.Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(dateView)
            row.addView(stepsView)
            stepsHistoryRows.addView(row)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_ACTIVITY_PERMISSION) {
            SensorServiceController.sync(this)
            WidgetRenderCoordinator.updateAll(this)
            updateStatus()
        }
    }

    private fun bindViews() {
        mainScroll = findViewById(R.id.mainScroll)
        stepsHistorySection = findViewById(R.id.stepsHistorySection)
        ringerStatus = findViewById(R.id.ringerStatus)
        policyStatus = findViewById(R.id.policyStatus)
        stepsStatus = findViewById(R.id.stepsStatus)
        compassStatus = findViewById(R.id.compassStatus)
        widgetStatus = findViewById(R.id.widgetStatus)
        serviceStatus = findViewById(R.id.serviceStatus)
        notificationPolicyButton = findViewById(R.id.notificationPolicyButton)
        activityPermissionButton = findViewById(R.id.activityPermissionButton)
        pinRingerButton = findViewById(R.id.pinRingerButton)
        pinStepsButton = findViewById(R.id.pinStepsButton)
        pinCompassButton = findViewById(R.id.pinCompassButton)
        pinFidgetButton = findViewById(R.id.pinFidgetButton)
        refreshButton = findViewById(R.id.refreshButton)
        goalValue = findViewById(R.id.goalValue)
        goalSummary = findViewById(R.id.goalSummary)
        goalSeekBar = findViewById(R.id.goalSeekBar)
        historySummary = findViewById(R.id.historySummary)
        historyAverage = findViewById(R.id.historyAverage)
        historyBest = findViewById(R.id.historyBest)
        stepsHistoryRows = findViewById(R.id.stepsHistoryRows)
    }

    private fun handleOpenIntent(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_OPEN_SECTION) == SECTION_STEPS_HISTORY ||
            intent?.action == ACTION_OPEN_STEPS_HISTORY
        ) {
            mainScroll.post {
                mainScroll.smoothScrollTo(0, stepsHistorySection.top)
            }
        }
    }

    private fun formatHistoryDate(dateKey: String): String {
        val date = runCatching { LocalDate.parse(dateKey) }.getOrElse { return dateKey }
        val today = LocalDate.now()
        return when (date) {
            today -> getString(R.string.history_today)
            today.minusDays(1) -> getString(R.string.history_yesterday)
            else -> date.format(HISTORY_DATE_FORMATTER)
        }
    }

    private fun goalToProgress(goalSteps: Int): Int {
        return ((goalSteps - GOAL_MIN) / GOAL_STEP).coerceIn(0, GOAL_MAX_PROGRESS)
    }

    private fun progressToGoal(progress: Int): Int {
        return GOAL_MIN + (progress.coerceIn(0, GOAL_MAX_PROGRESS) * GOAL_STEP)
    }

    companion object {
        const val ACTION_OPEN_STEPS_HISTORY = "com.yaksh.nothingwidgets.action.OPEN_STEPS_HISTORY"
        const val EXTRA_OPEN_SECTION = "com.yaksh.nothingwidgets.extra.OPEN_SECTION"
        const val SECTION_STEPS_HISTORY = "steps_history"
        private const val REQUEST_ACTIVITY_PERMISSION = 2
        private const val GOAL_MIN = 3_000
        private const val GOAL_MAX = 20_000
        private const val GOAL_STEP = 500
        private const val GOAL_MAX_PROGRESS = (GOAL_MAX - GOAL_MIN) / GOAL_STEP
        private val HISTORY_DATE_FORMATTER = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    }
}
