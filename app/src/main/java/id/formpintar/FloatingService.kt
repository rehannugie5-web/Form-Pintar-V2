
package id.formpintar

import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import org.json.JSONObject
import kotlin.math.abs

class FloatingService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var windowParams: WindowManager.LayoutParams

    private var floatingRoot: LinearLayout? = null
    private var menuColumn: LinearLayout? = null
    private var panel: LinearLayout? = null
    private var floatingChat: FloatingChat? = null
    private var serviceStatus: TextView? = null

    private var menuExpanded = false
    private var serviceRunning = false

    private val channelId = "formpintar_service"
    private val notificationId = 1001

    private val prefs by lazy {
        getSharedPreferences("formpintar", MODE_PRIVATE)
    }

    private val purple = Color.rgb(139, 92, 246)
    private val darkPurple = Color.rgb(109, 40, 217)
    private val backgroundColor = Color.rgb(28, 25, 40)
    private val buttonColor = Color.rgb(45, 39, 61)
    private val white = Color.WHITE
    private val gray = Color.rgb(161, 161, 170)

    override fun onCreate() {
        super.onCreate()

        createNotificationChannel()

        startForeground(
            notificationId,
            createNotification()
        )

        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        showFloatingUi()
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun rounded(
        color: Int,
        radius: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Form Pintar",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("Form Pintar aktif")
                .setContentText("Floating UI sedang berjalan")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Form Pintar aktif")
                .setContentText("Floating UI sedang berjalan")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setOngoing(true)
                .build()
        }
    }

    private fun showFloatingUi() {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            background = null
        }

        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.formpintar_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(5), dp(5), dp(5), dp(5))

            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(darkPurple)
                setStroke(dp(2), purple)
            }

            clipToOutline = true
        }

        menu.addView(
            logo,
            LinearLayout.LayoutParams(dp(52), dp(52))
        )

        root.addView(menu)

        floatingRoot = root
        menuColumn = menu

        val overlayType =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

        windowParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(180)
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        logo.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = windowParams.x
                    startY = windowParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()

                    if (abs(dx) > dp(5) || abs(dy) > dp(5)) {
                        moved = true
                    }

                    if (moved) {
                        windowParams.x = startX + dx
                        windowParams.y = startY + dy
                        updateFloatingUi()
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        toggleMenu()
                    }
                    true
                }

                else -> true
            }
        }

        try {
            wm.addView(root, windowParams)
        } catch (_: Exception) {
            floatingRoot = null
            stopSelf()
        }
    }

    private fun toggleMenu() {
        menuExpanded = !menuExpanded

        if (menuExpanded) {
            showMenuButtons()
        } else {
            closePanel()
            removeMenuButtons()
        }

        updateFloatingUi()
    }

    private fun showMenuButtons() {
        val menu = menuColumn ?: return

        if (menu.childCount > 1) return

        menu.background = rounded(backgroundColor, 14)
        menu.setPadding(dp(5), dp(5), dp(5), dp(5))

        val items = listOf(
            "Setting",
            "AI Chat",
            "Calculator",
            "Translate",
            "Area",
            "Layanan"
        )

        items.forEach { item ->
            val button = TextView(this).apply {
                text = item
                textSize = 12f
                setTextColor(white)
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(12), dp(7), dp(12))
                background = rounded(buttonColor, 9)

                setOnClickListener {
                    selectMenu(item)
                }
            }

            menu.addView(
                button,
                LinearLayout.LayoutParams(dp(112), dp(42)).apply {
                    topMargin = dp(4)
                }
            )
        }
    }

    private fun removeMenuButtons() {
        val menu = menuColumn ?: return

        if (menu.childCount > 1) {
            menu.removeViews(1, menu.childCount - 1)
        }

        menu.background = null
        menu.setPadding(0, 0, 0, 0)
    }

    private fun selectMenu(name: String) {
        closePanel()
        createPanel(name)
        updateFloatingUi()
    }

    private fun createPanel(name: String) {
        val root = floatingRoot ?: return

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
            background = rounded(backgroundColor, 14)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = name
            textSize = 16f
            setTextColor(white)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        val close = TextView(this).apply {
            text = "×"
            textSize = 25f
            setTextColor(white)
            gravity = Gravity.CENTER
            background = rounded(buttonColor, 8)

            setOnClickListener {
                closePanel()
                updateFloatingUi()
            }
        }

        header.addView(
            title,
            LinearLayout.LayoutParams(0, dp(38), 1f)
        )

        header.addView(
            close,
            LinearLayout.LayoutParams(dp(34), dp(34))
        )

        content.addView(header)

        val divider = View(this).apply {
            setBackgroundColor(Color.rgb(75, 65, 95))
        }

        content.addView(
            divider,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            )
        )

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        when (name) {
            "Setting" -> buildSetting(body)
            "AI Chat" -> buildChat(body)
            "Calculator" -> buildCalculator(body)
            "Translate" -> buildTranslate(body)
            "Area" -> buildArea(body)
            "Layanan" -> buildServices(body)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            addView(body)
        }

        content.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(420)
            )
        )

        val screenWidth = resources.displayMetrics.widthPixels
        val menuWidth = dp(125)
        val availableWidth = (screenWidth - menuWidth - dp(25))
            .coerceAtLeast(dp(120))
        val panelWidth = minOf(dp(250), availableWidth)

        root.addView(
            content,
            LinearLayout.LayoutParams(
                panelWidth,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dp(7)
            }
        )

        panel = content

        windowParams.flags =
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL

        updateFloatingUi()
    }

    private fun addText(
        parent: LinearLayout,
        text: String,
        size: Float = 13f,
        color: Int = white
    ) {
        val view = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            setPadding(0, dp(8), 0, dp(8))
        }

        parent.addView(view)
    }

    private fun addActionButton(
        parent: LinearLayout,
        text: String,
        action: () -> Unit
    ) {
        val button = TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(white)
            gravity = Gravity.CENTER
            background = rounded(darkPurple, 9)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42)
            ).apply {
                topMargin = dp(6)
            }
        )
    }

    private fun buildSetting(parent: LinearLayout) {
        addText(parent, "Pengaturan Form Pintar", 14f, purple)
        addText(parent, "Pilih penyedia AI:")
        addProviderSpinner(parent)

        addText(
            parent,
            "API Key dan model diatur melalui halaman utama aplikasi.",
            11f,
            gray
        )
    }

    private fun addProviderSpinner(parent: LinearLayout) {
        val spinner = Spinner(this)

        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("OpenAI", "Gemini", "Claude")
        )

        spinner.setSelection(
            when (prefs.getString("provider", "openai")) {
                "gemini" -> 1
                "claude" -> 2
                else -> 0
            }
        )

        spinner.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parentView: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    val provider = when (position) {
                        1 -> "gemini"
                        2 -> "claude"
                        else -> "openai"
                    }

                    prefs.edit()
                        .putString("provider", provider)
                        .apply()
                }

                override fun onNothingSelected(
                    parentView: AdapterView<*>?
                ) {}
            }

        parent.addView(spinner)
    }

    private fun buildChat(parent: LinearLayout) {
        addText(parent, "Asisten AI Form Pintar siap membantu.")

        addActionButton(parent, "Buka AI Chat") {
            openChat()
        }
    }

    private fun buildCalculator(parent: LinearLayout) {
        addText(parent, "Kalkulator sederhana", 14f, purple)

        val first = EditText(this).apply {
            hint = "Angka pertama"
            inputType = 8194
            setTextColor(white)
            setHintTextColor(gray)
        }

        val second = EditText(this).apply {
            hint = "Angka kedua"
            inputType = 8194
            setTextColor(white)
            setHintTextColor(gray)
        }

        val result = TextView(this).apply {
            text = "Hasil: -"
            textSize = 15f
            setTextColor(white)
        }

        parent.addView(first)
        parent.addView(second)

        addActionButton(parent, "Hitung Penjumlahan") {
            val a = first.text.toString().toDoubleOrNull()
            val b = second.text.toString().toDoubleOrNull()

            result.text = if (a != null && b != null) {
                "Hasil: ${a + b}"
            } else {
                "Masukkan angka yang valid."
            }
        }

        parent.addView(result)
    }

    private fun buildTranslate(parent: LinearLayout) {
        addText(parent, "Translate", 14f, purple)
        addText(
            parent,
            "Fitur penerjemah akan dihubungkan pada tahap berikutnya.",
            12f,
            gray
        )
    }

    private fun buildArea(parent: LinearLayout) {
        addText(parent, "Area", 14f, purple)
        addText(
            parent,
            "Pemilihan area layar memerlukan integrasi tambahan.",
            12f,
            gray
        )
    }

    private fun buildServices(parent: LinearLayout) {
        addText(
            parent,
            "Aktifkan layanan yang ingin digunakan.",
            12f,
            gray
        )

        addServiceSwitch(parent, "Jawab Otomatis", "service_answer")
        addServiceSwitch(parent, "Baca Halaman Penuh", "service_full_page")
        addServiceSwitch(parent, "Gulir Seperti Manusia", "service_scroll")
        addServiceSwitch(parent, "Tutor Belajar", "service_tutor")

        addText(parent, "Pilih AI", 13f, purple)
        addProviderSpinner(parent)

        addActionButton(parent, "Aktifkan Izin Baca Halaman") {
            val intent = Intent(
                Settings.ACTION_ACCESSIBILITY_SETTINGS
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            startActivity(intent)
        }

        addActionButton(parent, "Periksa Hasil Pembacaan") {
            val data = FormAccessibilityService.latestPageData

            if (data.isBlank()) {
                Toast.makeText(
                    this,
                    "Belum ada halaman yang terbaca.",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                try {
                    val content = JSONObject(data)
                        .optString("content", "")

                    AlertDialog.Builder(this)
                        .setTitle("Hasil Pembacaan")
                        .setMessage(
                            content.ifBlank {
                                "Tidak ada teks yang ditemukan."
                            }
                        )
                        .setPositiveButton("Tutup", null)
                        .show()

                } catch (_: Exception) {
                    Toast.makeText(
                        this,
                        "Gagal membaca hasil.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        serviceStatus = TextView(this).apply {
            text = if (serviceRunning) {
                "Status: Berjalan"
            } else {
                "Status: Berhenti"
            }
            textSize = 12f
            setTextColor(gray)
            setPadding(0, dp(8), 0, dp(4))
        }

        parent.addView(serviceStatus)

        addActionButton(parent, "START") {
            serviceRunning = true
            serviceStatus?.text = "Status: Berjalan"

            Toast.makeText(
                this,
                "Status layanan diaktifkan.",
                Toast.LENGTH_SHORT
            ).show()
        }

        addActionButton(parent, "STOP") {
            serviceRunning = false
            serviceStatus?.text = "Status: Berhenti"

            Toast.makeText(
                this,
                "Status layanan dihentikan.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun addServiceSwitch(
        parent: LinearLayout,
        label: String,
        key: String
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
        }

        val text = TextView(this).apply {
            this.text = label
            textSize = 12f
            setTextColor(white)
        }

        val toggle = Switch(this).apply {
            isChecked = prefs.getBoolean(key, false)

            setOnCheckedChangeListener { _, checked ->
                prefs.edit()
                    .putBoolean(key, checked)
                    .apply()
            }
        }

        row.addView(
            text,
            LinearLayout.LayoutParams(0, dp(42), 1f)
        )

        row.addView(toggle)
        parent.addView(row)
    }

    private fun closePanel() {
        val root = floatingRoot
        val currentPanel = panel

        if (root != null && currentPanel != null) {
            root.removeView(currentPanel)
        }

        panel = null
        serviceStatus = null

        if (::windowParams.isInitialized) {
            windowParams.flags =
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }

        updateFloatingUi()

        }

    private fun updateFloatingUi() {
        val root = floatingRoot ?: return

        root.requestLayout()

        try {
            wm.updateViewLayout(root, windowParams)
        } catch (_: Exception) {
        }
    }

    private fun openChat() {
        if (floatingChat == null) {
            floatingChat = FloatingChat(this)
        }

        try {
            floatingChat?.show()
        } catch (_: Exception) {
            floatingChat?.dismiss()
            floatingChat = null
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        floatingChat?.dismiss()
        floatingChat = null

        floatingRoot?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }

        floatingRoot = null
        menuColumn = null
        panel = null
        serviceStatus = null

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}

 
