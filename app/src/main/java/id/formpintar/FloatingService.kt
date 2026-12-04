
package id.formpintar

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import org.json.JSONObject
import kotlin.math.abs
import kotlin.concurrent.thread

class FloatingService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams

    private var root: LinearLayout? = null
    private var menu: LinearLayout? = null
    private var panel: LinearLayout? = null
    private var chat: FloatingChat? = null
    private var status: TextView? = null

    private var expanded = false
    private var running = false
    private var analyzing = false

    private val handler = Handler(Looper.getMainLooper())
    private val channelId = "formpintar_service"
    private val notificationId = 1001

    private val prefs by lazy {
        getSharedPreferences("formpintar", MODE_PRIVATE)
    }

    private val purple = Color.rgb(139, 92, 246)
    private val darkPurple = Color.rgb(109, 40, 217)
    private val bg = Color.rgb(28, 25, 40)
    private val buttonBg = Color.rgb(45, 39, 61)
    private val white = Color.WHITE
    private val gray = Color.rgb(161, 161, 170)

    override fun onCreate() {
        super.onCreate()
        createNotification()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showFloating()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 9) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun createNotification() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                channelId,
                "Form Pintar",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }

        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val notification = builder
            .setContentTitle("Form Pintar aktif")
            .setContentText("Floating UI sedang berjalan")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()

        startForeground(notificationId, notification)
    }

    private fun showFloating() {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val column = LinearLayout(this).apply {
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

        column.addView(logo, LinearLayout.LayoutParams(dp(52), dp(52)))
        container.addView(column)

        root = container
        menu = column

        val type = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        params = WindowManager.LayoutParams(
            -2,
            -2,
            type,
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
                    startX = params.x
                    startY = params.y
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
                        params.x = startX + dx
                        params.y = startY + dy
                        update()
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleMenu()
                    true
                }

                else -> true
            }
        }

        try {
            wm.addView(container, params)
        } catch (_: Exception) {
            root = null
            stopSelf()
        }
    }

    private fun toggleMenu() {
        expanded = !expanded

        if (expanded) {
            showMenu()
        } else {
            closePanel()
            removeMenu()
        }

        update()
    }

    private fun showMenu() {
        val column = menu ?: return
        if (column.childCount > 1) return

        column.background = rounded(bg, 14)
        column.setPadding(dp(5), dp(5), dp(5), dp(5))

        listOf(
            "Setting",
            "AI Chat",
            "Calculator",
            "Translate",
            "Area",
            "Layanan"
        ).forEach { name ->

            val item = TextView(this).apply {
                text = name
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(white)
                background = rounded(buttonBg)
                setPadding(dp(7), dp(12), dp(7), dp(12))
                setOnClickListener { selectMenu(name) }
            }

            column.addView(
                item,
                LinearLayout.LayoutParams(dp(112), dp(42)).apply {
                    topMargin = dp(4)
                }
            )
        }
    }

    private fun removeMenu() {
        menu?.let {
            if (it.childCount > 1) {
                it.removeViews(1, it.childCount - 1)
            }

            it.background = null
            it.setPadding(0, 0, 0, 0)
        }
    }

    private fun selectMenu(name: String) {
        closePanel()
        createPanel(name)
    }

    private fun createPanel(name: String) {
        val container = root ?: return

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
            background = rounded(bg, 14)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = label(name, 16f).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        val close = label("×", 25f).apply {
            gravity = Gravity.CENTER
            background = rounded(buttonBg)
            setOnClickListener { closePanel() }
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

        content.addView(
            View(this).apply {
                setBackgroundColor(Color.rgb(75, 65, 95))
            },
            LinearLayout.LayoutParams(-1, dp(1))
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

        content.addView(
            ScrollView(this).apply {
                addView(body)
            },
            LinearLayout.LayoutParams(-1, dp(420))
        )

        val available = resources.displayMetrics.widthPixels - dp(150)
        val width = minOf(dp(250), available.coerceAtLeast(dp(120)))

        container.addView(
            content,
            LinearLayout.LayoutParams(width, -2).apply {
                leftMargin = dp(7)
            }
        )

        panel = content
        params.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        update()
    }

    private fun label(
        text: String,
        size: Float = 13f,
        color: Int = white
    ) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        setPadding(0, dp(8), 0, dp(8))
    }

    private fun addText(
        parent: LinearLayout,
        text: String,
        size: Float = 13f,
        color: Int = white
    ) {
        parent.addView(label(text, size, color))
    }

    private fun addButton(
        parent: LinearLayout,
        text: String,
        action: () -> Unit
    ) {
        val button = label(text).apply {
            gravity = Gravity.CENTER
            background = rounded(darkPurple)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(-1, dp(42)).apply {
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
                    val provider = listOf(
                        "openai",
                        "gemini",
                        "claude"
                    )[position]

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
        addButton(parent, "Buka AI Chat") {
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

        val result = label("Hasil: -", 15f)

        parent.addView(first)
        parent.addView(second)

        addButton(parent, "Hitung Penjumlahan") {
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

        listOf(
            "Jawab Otomatis" to "service_answer",
            "Lanjutkan Otomatis" to "service_next",
            "Baca Halaman Penuh" to "service_full_page",
            "Gulir Seperti Manusia" to "service_scroll",
            "Tutor Belajar" to "service_tutor"
        ).forEach { (name, key) ->
            addServiceSwitch(parent, name, key)
        }

        addText(parent, "Pilih AI", 13f, purple)
        addProviderSpinner(parent)

        addButton(parent, "Aktifkan Izin Baca Halaman") {
            startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }

        addButton(parent, "Periksa Hasil Pembacaan") {
            val data = FormAccessibilityService.latestPageData

            if (data.isBlank()) {
                toast("Belum ada halaman yang terbaca.")
            } else {
                val content = try {
                    JSONObject(data).optString("content", "")
                } catch (_: Exception) {
                    ""
                }

                showMessage(
                    "Hasil Pembacaan",
                    content.ifBlank {
                        "Tidak ada teks yang ditemukan."
                    }
                )
            }
        }

        addButton(parent, "Analisis Halaman dengan AI") {
            analyzePage()
        }

        status = label(
            if (running) {
                "Status: Sesi aktif"
            } else {
                "Status: Sesi berhenti"
            },
            12f,
            gray
        )

        parent.addView(status)

        addButton(parent, "START") {
            running = true
            status?.text = "Status: Sesi aktif"
            toast("Sesi Form Pintar diaktifkan.")
        }

        addButton(parent, "STOP") {
            running = false
            status?.text = "Status: Sesi berhenti"
            toast("Sesi Form Pintar dihentikan.")
        }

        addText(
            parent,
            "Catatan: START/STOP saat ini mengatur status sesi. " +
                "Pengisian jawaban otomatis belum diaktifkan.",
            10f,
            gray
        )
    }

    private fun addServiceSwitch(
        parent: LinearLayout,
        name: String,
        key: String
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
        }

        row.addView(
            label(name, 12f),
            LinearLayout.LayoutParams(0, dp(42), 1f)
        )

        row.addView(
            Switch(this).apply {
                isChecked = prefs.getBoolean(key, false)

                setOnCheckedChangeListener { _, checked ->
                    prefs.edit()
                        .putBoolean(key, checked)
                        .apply()
                }
            }
        )

        parent.addView(row)
    }

    private fun analyzePage() {
        if (analyzing) {
            toast("Analisis sedang berjalan.")
            return
        }

        if (!FormAccessibilityService.isGoogleFormDetected) {
            toast("Halaman Google Form belum terdeteksi.")
            return
        }

        val data = FormAccessibilityService.latestPageData

        if (data.isBlank()) {
            toast("Data halaman masih kosong.")
            return
        }

        analyzing = true
        toast("AI sedang menganalisis halaman...")

        thread {
            try {
                val result = AiAnswerEngine.analyze(
                    this@FloatingService,
                    data
                )

                handler.post {
                    analyzing = false

                    if (root != null) {
                        showAnalysisResult(result)
                    }
                }
            } catch (e: Exception) {
                handler.post {
                    analyzing = false

                    if (root != null) {
                        showMessage(
                            "Analisis Gagal",
                            e.message ?: "Terjadi kesalahan."
                        )
                    }
                }
            }
        }
    }

    private fun showAnalysisResult(result: JSONObject) {
        val answers = result.optJSONArray("answers")
        val notes = result.optString("notes", "")
        val output = StringBuilder()

        if (answers != null) {
            for (i in 0 until answers.length()) {
                val item = answers.optJSONObject(i) ?: continue

                output.append("Pertanyaan ${i + 1}\n")
                output.append(
                    item.optString("question", "Tidak terbaca")
                )

                output.append("\n\nJawaban:\n")
                output.append(
                    item.optString("answer", "Belum tersedia")
                )

                val control = item.optString("control", "")

                if (control.isNotBlank()) {
                    output.append("\n\nPilihan: $control")
                }

                val confidence = item.optString(
                    "confidence",
                    "low"
                )

                output.append(
                    "\nTingkat keyakinan AI: ${confidence.uppercase()}"
                )

                val reason = item.optString("reason", "")

                if (reason.isNotBlank()) {
                    output.append("\nAlasan: $reason")
                }

                output.append("\n\n--------------------\n\n")
            }
        }

        if (notes.isNotBlank()) {
            output.append("\nCatatan AI:\n")
            output.append(notes)
        }

        output.append(
            "\n\nPeriksa kembali jawaban sebelum menggunakannya."
        )

        showMessage(
            "Hasil Analisis AI",
            output.toString().ifBlank {
                "AI belum menemukan jawaban."
            }
        )
    }

    private fun showMessage(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun closePanel() {
        panel?.let {
            root?.removeView(it)
        }

        panel = null
        status = null

        if (::params.isInitialized) {
            params.flags =
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }

        update()
    }

    private fun update() {
        root?.let {
            it.requestLayout()

            try {
                wm.updateViewLayout(it, params)
            } catch (_: Exception) {
            }
        }
    }

    private fun openChat() {
        if (chat == null) {
            chat = FloatingChat(this)
        }

        try {
            chat?.show()
        } catch (_: Exception) {
            chat?.dismiss()
            chat = null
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
        chat?.dismiss()
        chat = null

        root?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }

        root = null
        menu = null
        panel = null
        status = null

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
