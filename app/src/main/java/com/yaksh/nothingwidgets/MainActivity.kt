package com.yaksh.nothingwidgets

import android.Manifest
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.app.Activity
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.util.CalendarReader
import com.yaksh.nothingwidgets.util.LocationReader
import com.yaksh.nothingwidgets.util.RingerMode
import com.yaksh.nothingwidgets.util.ScreenTimeReader
import com.yaksh.nothingwidgets.util.TorchController
import com.yaksh.nothingwidgets.widget.BatteryWidgetProvider
import com.yaksh.nothingwidgets.widget.CalendarWidgetProvider
import com.yaksh.nothingwidgets.widget.DataUsageWidgetProvider
import com.yaksh.nothingwidgets.widget.DndWidgetProvider
import com.yaksh.nothingwidgets.widget.SpeedWidgetProvider
import com.yaksh.nothingwidgets.widget.ClockWidgetProvider
import com.yaksh.nothingwidgets.widget.CompassWidgetProvider
import com.yaksh.nothingwidgets.widget.RingerToggleWidgetProvider
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.ScreenTimeWidgetProvider
import com.yaksh.nothingwidgets.widget.StepsWidgetProvider
import com.yaksh.nothingwidgets.widget.StorageWidgetProvider
import com.yaksh.nothingwidgets.widget.WeatherWidgetProvider
import com.yaksh.nothingwidgets.widget.TorchWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetPresence
import com.yaksh.nothingwidgets.widget.WidgetRenderCoordinator
import java.text.NumberFormat

class MainActivity : Activity() {

    private lateinit var ringerStatus: TextView
    private lateinit var policyStatus: TextView
    private lateinit var liveSyncStatus: TextView
    private lateinit var notificationStatus: TextView
    private lateinit var locationStatus: TextView
    private lateinit var usageStatus: TextView
    private lateinit var calendarStatus: TextView
    private lateinit var stepsStatus: TextView
    private lateinit var compassStatus: TextView
    private lateinit var widgetStatus: TextView
    private lateinit var serviceStatus: TextView
    private lateinit var notificationPolicyButton: Button
    private lateinit var activityPermissionButton: Button
    private lateinit var notificationPermissionButton: Button
    private lateinit var liveSyncButton: Button
    private lateinit var pinRingerButton: Button
    private lateinit var pinStepsButton: Button
    private lateinit var pinCompassButton: Button
    private lateinit var pinClockButton: Button
    private lateinit var pinBatteryButton: Button
    private lateinit var pinTorchButton: Button
    private lateinit var pinStorageButton: Button
    private lateinit var pinWeatherButton: Button
    private lateinit var pinScreenTimeButton: Button
    private lateinit var usageAccessButton: Button
    private lateinit var calendarPermissionButton: Button
    private lateinit var pinCalendarButton: Button
    private lateinit var pinDataButton: Button
    private lateinit var pinDndButton: Button
    private lateinit var pinSpeedButton: Button
    private lateinit var locationPermissionButton: Button
    private lateinit var refreshButton: Button
    private lateinit var goalValue: TextView
    private lateinit var goalSummary: TextView
    private lateinit var goalSeekBar: SeekBar
    private lateinit var screenTimeBudgetValue: TextView
    private lateinit var screenTimeSeekBar: SeekBar
    private lateinit var dataCapValue: TextView
    private lateinit var dataCapSeekBar: SeekBar

    private var pendingStepGoal = WidgetPrefs.DEFAULT_STEP_GOAL
    private var pendingScreenTimeBudget = WidgetPrefs.DEFAULT_SCREEN_TIME_BUDGET_MINUTES
    private var pendingDataCapGb = WidgetPrefs.DEFAULT_DATA_CAP_GB

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applyWindowInsets()
        bindViews()
        configureGoalControls()
        configureScreenTimeControls()
        configureDataCapControls()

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

        notificationPermissionButton.setOnClickListener {
            tap(it)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQUEST_NOTIFICATION_PERMISSION
                )
            }
        }

        liveSyncButton.setOnClickListener {
            tap(it)
            val enabling = !WidgetPrefs.isLiveSyncEnabled(this)
            WidgetPrefs.setLiveSyncEnabled(this, enabling)
            // Starting or stopping the service is what actually turns sync on or off.
            SensorServiceController.sync(this)
            updateStatus()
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

        pinClockButton.setOnClickListener {
            tap(it)
            requestPin(ClockWidgetProvider::class.java)
        }

        pinBatteryButton.setOnClickListener {
            tap(it)
            requestPin(BatteryWidgetProvider::class.java)
        }

        pinTorchButton.setOnClickListener {
            tap(it)
            requestPin(TorchWidgetProvider::class.java)
        }

        pinStorageButton.setOnClickListener {
            tap(it)
            requestPin(StorageWidgetProvider::class.java)
        }

        pinWeatherButton.setOnClickListener {
            tap(it)
            requestPin(WeatherWidgetProvider::class.java)
        }

        locationPermissionButton.setOnClickListener {
            tap(it)
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION),
                REQUEST_LOCATION_PERMISSION
            )
        }

        pinScreenTimeButton.setOnClickListener {
            tap(it)
            requestPin(ScreenTimeWidgetProvider::class.java)
        }

        usageAccessButton.setOnClickListener {
            tap(it)
            // Usage access has no runtime dialog; the user grants it in Settings.
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }

        pinCalendarButton.setOnClickListener {
            tap(it)
            requestPin(CalendarWidgetProvider::class.java)
        }

        calendarPermissionButton.setOnClickListener {
            tap(it)
            requestPermissions(
                arrayOf(Manifest.permission.READ_CALENDAR),
                REQUEST_CALENDAR_PERMISSION
            )
        }

        pinDataButton.setOnClickListener {
            tap(it)
            requestPin(DataUsageWidgetProvider::class.java)
        }

        pinSpeedButton.setOnClickListener {
            tap(it)
            requestPin(SpeedWidgetProvider::class.java)
        }

        pinDndButton.setOnClickListener {
            tap(it)
            requestPin(DndWidgetProvider::class.java)
        }

        refreshButton.setOnClickListener {
            tap(it)
            WidgetRenderCoordinator.updateAll(this)
            SensorServiceController.sync(this)
            updateStatus()
        }
    }

    override fun onResume() {
        super.onResume()
        syncGoalFromPrefs()
        syncScreenTimeFromPrefs()
        syncDataCapFromPrefs()
        // Foreground is the only place a live position is available, so keep the cache the
        // weather widget falls back to warm while we are here.
        LocationReader.refreshCache(this)
        SensorServiceController.sync(this)
        WidgetRenderCoordinator.updateAll(this)
        updateStatus()
    }

    /**
     * targetSdk 36 makes edge-to-edge mandatory: the activity draws behind the status and
     * navigation bars whether it asks to or not, and `android:statusBarColor` no longer
     * applies. Without this the content sat under the clock and the gesture bar.
     *
     * Padding the scroll container (rather than letting content run under the bars) keeps a
     * dense settings screen readable, and the black window background fills the bar areas.
     */
    private fun applyWindowInsets() {
        val root = findViewById<View>(R.id.rootScroll)
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsets.CONSUMED
        }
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

        ringerStatus.text = when (ringState.mode) {
            RingerMode.SILENT -> getString(R.string.status_ringer_silent)
            RingerMode.VIBRATE -> getString(R.string.status_ringer_vibrate)
            RingerMode.NORMAL -> getString(R.string.status_ringer_ring, ringState.volume)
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
            allIds.clockIds.size,
            allIds.batteryIds.size,
            allIds.torchIds.size,
            allIds.storageIds.size,
            allIds.weatherIds.size,
            allIds.screenTimeIds.size,
            allIds.calendarIds.size,
            allIds.dataUsageIds.size,
            allIds.speedIds.size,
            allIds.dndIds.size
        )

        serviceStatus.text = if (SensorServiceController.shouldRun(this)) {
            getString(R.string.status_service_running)
        } else {
            getString(R.string.status_service_idle)
        }

        val liveSyncOn = WidgetPrefs.isLiveSyncEnabled(this)
        liveSyncStatus.text = if (liveSyncOn) {
            getString(R.string.status_live_sync_on)
        } else {
            getString(R.string.status_live_sync_off)
        }
        liveSyncButton.setText(
            if (liveSyncOn) R.string.action_live_sync_disable else R.string.action_live_sync_enable
        )

        // POST_NOTIFICATIONS only exists from API 33. Below that, notifications are on
        // by default and there is nothing to ask for.
        val calendarGranted = CalendarReader.hasPermission(this)
        calendarStatus.text = if (calendarGranted) {
            getString(R.string.status_calendar_ready)
        } else {
            getString(R.string.status_calendar_needed)
        }
        calendarPermissionButton.isEnabled = !calendarGranted

        val usageGranted = ScreenTimeReader.hasUsageAccess(this)
        usageStatus.text = if (usageGranted) {
            getString(R.string.status_usage_ready)
        } else {
            getString(R.string.status_usage_needed)
        }
        usageAccessButton.isEnabled = !usageGranted

        val locationGranted = LocationReader.hasPermission(this)
        locationStatus.text = if (locationGranted) {
            getString(R.string.status_location_ready)
        } else {
            getString(R.string.status_location_needed)
        }
        locationPermissionButton.isEnabled = !locationGranted

        val notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        notificationStatus.text = if (notificationsGranted) {
            getString(R.string.status_notifications_ready)
        } else {
            getString(R.string.status_notifications_needed)
        }

        notificationPermissionButton.isEnabled = !notificationsGranted
        notificationPolicyButton.isEnabled = !policyGranted
        activityPermissionButton.isEnabled = hasStepSensor && !activityGranted
        pinStepsButton.isEnabled = hasStepSensor
        pinCompassButton.isEnabled = hasCompassSensor
        pinTorchButton.isEnabled = TorchController.hasTorch(this)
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

    private fun configureDataCapControls() {
        dataCapSeekBar.max = DATA_CAP_MAX_PROGRESS
        dataCapSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                pendingDataCapGb = progressToDataCap(progress)
                dataCapValue.text = getString(R.string.data_cap_value, pendingDataCapGb)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                tap(seekBar)
                WidgetPrefs.writeDataCapGb(this@MainActivity, pendingDataCapGb)
                WidgetRenderCoordinator.updateProvider(
                    this@MainActivity, DataUsageWidgetProvider::class.java
                )
                updateStatus()
            }
        })
        syncDataCapFromPrefs()
    }

    private fun syncDataCapFromPrefs() {
        pendingDataCapGb = WidgetPrefs.readDataCapGb(this).coerceIn(DATA_CAP_MIN_GB, DATA_CAP_MAX_GB)
        dataCapSeekBar.progress = dataCapToProgress(pendingDataCapGb)
        dataCapValue.text = getString(R.string.data_cap_value, pendingDataCapGb)
    }

    private fun dataCapToProgress(gb: Int): Int =
        ((gb - DATA_CAP_MIN_GB) / DATA_CAP_STEP_GB).coerceIn(0, DATA_CAP_MAX_PROGRESS)

    private fun progressToDataCap(progress: Int): Int =
        DATA_CAP_MIN_GB + (progress.coerceIn(0, DATA_CAP_MAX_PROGRESS) * DATA_CAP_STEP_GB)

    private fun configureScreenTimeControls() {
        screenTimeSeekBar.max = SCREEN_TIME_MAX_PROGRESS
        screenTimeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                pendingScreenTimeBudget = progressToBudget(progress)
                updateScreenTimeUi(pendingScreenTimeBudget)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                tap(seekBar)
                WidgetPrefs.writeScreenTimeBudgetMinutes(this@MainActivity, pendingScreenTimeBudget)
                WidgetRenderCoordinator.updateProvider(
                    this@MainActivity, ScreenTimeWidgetProvider::class.java
                )
                updateStatus()
            }
        })
        syncScreenTimeFromPrefs()
    }

    private fun syncScreenTimeFromPrefs() {
        pendingScreenTimeBudget = WidgetPrefs.readScreenTimeBudgetMinutes(this)
            .coerceIn(SCREEN_TIME_MIN_MINUTES, SCREEN_TIME_MAX_MINUTES)
        screenTimeSeekBar.progress = budgetToProgress(pendingScreenTimeBudget)
        updateScreenTimeUi(pendingScreenTimeBudget)
    }

    private fun updateScreenTimeUi(minutes: Int) {
        val hours = minutes / 60
        val remainder = minutes % 60
        val formatted = if (remainder == 0) {
            getString(R.string.widget_screen_time_hours_only, hours)
        } else {
            getString(R.string.widget_screen_time_hours_minutes, hours, remainder)
        }
        screenTimeBudgetValue.text = formatted
    }

    private fun budgetToProgress(minutes: Int): Int =
        ((minutes - SCREEN_TIME_MIN_MINUTES) / SCREEN_TIME_STEP_MINUTES)
            .coerceIn(0, SCREEN_TIME_MAX_PROGRESS)

    private fun progressToBudget(progress: Int): Int =
        SCREEN_TIME_MIN_MINUTES + (progress.coerceIn(0, SCREEN_TIME_MAX_PROGRESS) * SCREEN_TIME_STEP_MINUTES)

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

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_ACTIVITY_PERMISSION ||
            requestCode == REQUEST_NOTIFICATION_PERMISSION ||
            requestCode == REQUEST_LOCATION_PERMISSION ||
            requestCode == REQUEST_CALENDAR_PERMISSION
        ) {
            SensorServiceController.sync(this)
            WidgetRenderCoordinator.updateAll(this)
            updateStatus()
        }
    }

    private fun bindViews() {
        ringerStatus = findViewById(R.id.ringerStatus)
        policyStatus = findViewById(R.id.policyStatus)
        liveSyncStatus = findViewById(R.id.liveSyncStatus)
        notificationStatus = findViewById(R.id.notificationStatus)
        locationStatus = findViewById(R.id.locationStatus)
        usageStatus = findViewById(R.id.usageStatus)
        calendarStatus = findViewById(R.id.calendarStatus)
        stepsStatus = findViewById(R.id.stepsStatus)
        compassStatus = findViewById(R.id.compassStatus)
        widgetStatus = findViewById(R.id.widgetStatus)
        serviceStatus = findViewById(R.id.serviceStatus)
        notificationPolicyButton = findViewById(R.id.notificationPolicyButton)
        activityPermissionButton = findViewById(R.id.activityPermissionButton)
        notificationPermissionButton = findViewById(R.id.notificationPermissionButton)
        liveSyncButton = findViewById(R.id.liveSyncButton)
        pinRingerButton = findViewById(R.id.pinRingerButton)
        pinStepsButton = findViewById(R.id.pinStepsButton)
        pinCompassButton = findViewById(R.id.pinCompassButton)
        pinClockButton = findViewById(R.id.pinClockButton)
        pinBatteryButton = findViewById(R.id.pinBatteryButton)
        pinTorchButton = findViewById(R.id.pinTorchButton)
        pinStorageButton = findViewById(R.id.pinStorageButton)
        pinWeatherButton = findViewById(R.id.pinWeatherButton)
        pinScreenTimeButton = findViewById(R.id.pinScreenTimeButton)
        usageAccessButton = findViewById(R.id.usageAccessButton)
        calendarPermissionButton = findViewById(R.id.calendarPermissionButton)
        pinCalendarButton = findViewById(R.id.pinCalendarButton)
        pinDataButton = findViewById(R.id.pinDataButton)
        pinDndButton = findViewById(R.id.pinDndButton)
        pinSpeedButton = findViewById(R.id.pinSpeedButton)
        locationPermissionButton = findViewById(R.id.locationPermissionButton)
        refreshButton = findViewById(R.id.refreshButton)
        goalValue = findViewById(R.id.goalValue)
        goalSummary = findViewById(R.id.goalSummary)
        goalSeekBar = findViewById(R.id.goalSeekBar)
        screenTimeBudgetValue = findViewById(R.id.screenTimeBudgetValue)
        screenTimeSeekBar = findViewById(R.id.screenTimeSeekBar)
        dataCapValue = findViewById(R.id.dataCapValue)
        dataCapSeekBar = findViewById(R.id.dataCapSeekBar)
    }

    private fun goalToProgress(goalSteps: Int): Int {
        return ((goalSteps - GOAL_MIN) / GOAL_STEP).coerceIn(0, GOAL_MAX_PROGRESS)
    }

    private fun progressToGoal(progress: Int): Int {
        return GOAL_MIN + (progress.coerceIn(0, GOAL_MAX_PROGRESS) * GOAL_STEP)
    }

    companion object {
        private const val REQUEST_ACTIVITY_PERMISSION = 2
        private const val REQUEST_NOTIFICATION_PERMISSION = 3
        private const val REQUEST_LOCATION_PERMISSION = 4
        private const val REQUEST_CALENDAR_PERMISSION = 5
        private const val GOAL_MIN = 3_000
        private const val GOAL_MAX = 20_000
        private const val GOAL_STEP = 500
        private const val GOAL_MAX_PROGRESS = (GOAL_MAX - GOAL_MIN) / GOAL_STEP
        private const val SCREEN_TIME_MIN_MINUTES = 60
        private const val SCREEN_TIME_MAX_MINUTES = 12 * 60
        private const val SCREEN_TIME_STEP_MINUTES = 15
        private const val SCREEN_TIME_MAX_PROGRESS =
            (SCREEN_TIME_MAX_MINUTES - SCREEN_TIME_MIN_MINUTES) / SCREEN_TIME_STEP_MINUTES
        private const val DATA_CAP_MIN_GB = 1
        private const val DATA_CAP_MAX_GB = 200
        private const val DATA_CAP_STEP_GB = 1
        private const val DATA_CAP_MAX_PROGRESS = (DATA_CAP_MAX_GB - DATA_CAP_MIN_GB) / DATA_CAP_STEP_GB
    }
}
