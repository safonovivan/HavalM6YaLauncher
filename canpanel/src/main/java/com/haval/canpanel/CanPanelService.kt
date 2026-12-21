package com.haval.canpanel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

class CanPanelService : Service() {

    companion object {
        const val ACTION_CAN_DATA = "com.haval.candata"
        const val ACTION_TRACK = "com.haval.nowplaying"
        const val ACTION_SHOW = "com.haval.canpanel.SHOW"
        const val ACTION_HIDE = "com.haval.canpanel.HIDE"
        const val ACTION_REFRESH = "com.haval.canpanel.REFRESH"
        const val CHANNEL_ID = "canpanel"
        private const val NOTIF_ID = 41
        private const val MINUTE_MS = 60_000L
        const val ACTION_NAV_STATE = "com.haval.navstate"
    }

    private lateinit var windowManager: WindowManager
    private var root: LinearLayout? = null
    private var added = false

    private lateinit var tvSpeed: TextView
    private lateinit var tvGear: TextView
    private var tvClock: TextView? = null
    private lateinit var tvCoolant: TextView
    private lateinit var tvAtp: TextView
    private lateinit var tvOutside: TextView
    private lateinit var tvVolt: TextView
    private lateinit var tvTrack: TextView

    private var trackText = ""
    private var lastSpeed = "—"
    private var lastGear = "—"
    private var lastCoolant = "ДВС —"
    private var lastAtp = "—"
    private var lastOutside = "Улица —"
    private var lastVolt = "—"

    private var expanded = false
    private var headerView: LinearLayout? = null
    private var card: LinearLayout? = null
    private var coverView: android.widget.ImageView? = null
    private var cardTitle: TextView? = null
    private var cardSub: TextView? = null
    private var coverUrl = ""
    private var sourceIsRadio = true
    private var playingNow = false
    private var likedNow = false
    private var chips: LinearLayout? = null
    private var seg: LinearLayout? = null
    private var play: android.widget.ImageView? = null
    private var likeBtn: android.widget.ImageView? = null
    private val coverCache = android.util.LruCache<String, android.graphics.Bitmap>(4 * 1024 * 1024)
    private val coverExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    private val dataReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_NAV_STATE -> {
                    applyNav(intent.getBooleanExtra("nav", false))
                }
                ACTION_CAN_DATA -> {
                    val speed = intent.getIntExtra("speed", -1)
                    val coolant = intent.getIntExtra("coolant", -1)
                    val transmission = intent.getIntExtra("transmission", Int.MIN_VALUE)
                    val outside = intent.getIntExtra("outside", Int.MIN_VALUE)
                    val volt = intent.getFloatExtra("volt", Float.NaN)
                    val manual = intent.getBooleanExtra("manual", false)
                    PanelPrefs.setManual(this@CanPanelService, manual)
                    lastSpeed = if (speed < 0) "—" else speed.toString()
                    val gearValue = intent.getStringExtra("gear").orEmpty()
                    lastGear = if (gearValue.isNotBlank()) gearValue else gearLabel(if (transmission == Int.MIN_VALUE) -1 else transmission)
                    lastCoolant = if (coolant < 0) "—" else coolant.toString()
                    lastAtp = if (transmission == Int.MIN_VALUE) "—" else transmission.toString()
                    lastOutside = if (outside == Int.MIN_VALUE) "—" else outside.toString()
                    lastVolt = if (volt.isNaN()) "—" else String.format(Locale.US, "%.1f", volt)
                    if (added) {
                        tvSpeed.text = lastSpeed
                        tvGear.text = lastGear
                        tvCoolant.text = lastCoolant
                        tvAtp.text = lastAtp
                        tvOutside.text = lastOutside
                        tvVolt.text = lastVolt
                    }
                }
                ACTION_TRACK -> {
                    val title = intent.getStringExtra("title").orEmpty()
                    val artist = intent.getStringExtra("artist").orEmpty()
                    coverUrl = intent.getStringExtra("cover").orEmpty()
                    sourceIsRadio = intent.getIntExtra("source", 1) == 1
                    playingNow = intent.getBooleanExtra("playing", false)
                    likedNow = intent.getBooleanExtra("liked", false)
                    trackText = when {
                        title.isNotBlank() && artist.isNotBlank() -> "$artist — $title"
                        title.isNotBlank() -> title
                        else -> ""
                    }
                    if (added) {
                        tvTrack.text = trackText
                        updateCard()
                    }
                }
                ACTION_REFRESH -> rebuildPanel()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        PanelLog.init(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(NOTIF_ID, buildNotification())
        PanelLog.d("service start")
        PanelAccessService.ensureAccessibility(this)
        registerReceiver(
            dataReceiver,
            IntentFilter().apply {
                addAction(ACTION_CAN_DATA)
                addAction(ACTION_TRACK)
                addAction(ACTION_REFRESH)
                addAction(ACTION_NAV_STATE)
            },
            null,
            handler
        )
        requestCanState()
    }

    private fun applyNav(visible: Boolean) {
        PanelLog.d("navstate visible=" + visible + " added=" + added)
        if (visible && !added) {
            addPanel()
        } else if (!visible && added) {
            removePanel()
        }
    }

    private fun requestCanState() {
        try {
            sendBroadcast(Intent("com.haval.control").apply {
                setPackage("com.haval.yamlauncher")
                putExtra("cmd", "state_request")
            })
        } catch (t: Throwable) {
        }
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private val clockFormat = SimpleDateFormat("HH:mm", Locale.US)

    private val clockTask = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
        }
    }

    private fun updateClock() {
        tvClock?.text = clockFormat.format(Date())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> removePanel()
            ACTION_SHOW -> if (!added) addPanel()
            ACTION_REFRESH -> rebuildPanel()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(dataReceiver) } catch (_: Exception) {}
        removePanel()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "CAN панель", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("CAN панель")
            .setContentText("Панель поверх навигатора")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setOngoing(true)
            .build()
    }

    private fun rebuildPanel() {
        if (!added) return
        removePanel()
        addPanel()
    }

    private fun expandedWidth(panelWidth: Int): Int {
        val screen = resources.displayMetrics.widthPixels
        return maxOf(panelWidth, minOf(dp(760), screen))
    }

    private fun activeItems(): List<String> = listOf(
        PanelPrefs.ITEM_CLOCK, PanelPrefs.ITEM_GEAR, PanelPrefs.ITEM_SPEED, PanelPrefs.ITEM_COOLANT,
        PanelPrefs.ITEM_ATP, PanelPrefs.ITEM_OUTSIDE, PanelPrefs.ITEM_VOLT
    ).filter { itemVisible(it) }

    private fun itemVisible(item: String): Boolean = when (item) {
        PanelPrefs.ITEM_CLOCK -> PanelPrefs.clockOn(this)
        PanelPrefs.ITEM_ATP -> PanelPrefs.itemOn(this, item) && !PanelPrefs.manual(this)
        else -> PanelPrefs.itemOn(this, item)
    }

    private fun atpEnabled(): Boolean = itemVisible(PanelPrefs.ITEM_ATP)

    private fun panelWidthFor(): Int {
        val screenWidth = resources.displayMetrics.widthPixels
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_TRACK)) return screenWidth
        var w = dp(48)
        if (PanelPrefs.clockOn(this)) w += clockWidth()
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_GEAR)) w += dp(56)
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_SPEED)) w += dp(150)
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_COOLANT)) w += dp(180)
        if (atpEnabled()) w += dp(195)
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_OUTSIDE)) w += dp(200)
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_VOLT)) w += dp(170)
        val divs = activeItems().count() - 1
        if (divs > 0) w += divs * dp(38)
        return w.coerceAtMost(screenWidth)
    }

    private fun addPanel() {
        if (added) return
        if (root != null) {
            PanelLog.d("panel add stale attached=" + (root?.isAttachedToWindow == true))
            removePanel()
        }

        val alphaPercent = PanelPrefs.alpha(this) / 100f
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), 0, dp(24), 0)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = floatArrayOf(
                    0f, 0f, 0f, 0f,
                    dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat()
                )
                setColor(0xEE161A20.toInt())
                setStroke(dp(1), 0x33FFFFFF)
            }
        }
        fillContent(header)
        headerView = header
        header.setOnClickListener { toggleExpanded() }

        val panelWidth = panelWidthFor()
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        container.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 80))

        val built = buildCard()
        built.visibility = View.GONE
        card = built
        val cardWidth = minOf(dp(760), resources.displayMetrics.widthPixels)
        container.addView(built, LinearLayout.LayoutParams(cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(4)
        })

        root = container
        val screenWidth = resources.displayMetrics.widthPixels
        try {
            windowManager.addView(
                container,
                WindowManager.LayoutParams(
                    panelWidth, 80,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = ((screenWidth - panelWidth) / 2).coerceAtLeast(0)
                    y = 0
                }
            )
            container.alpha = alphaPercent
            added = true
            PanelLog.d("panel added w=" + panelWidth)
            requestState()
        } catch (t: Throwable) {
            PanelLog.d("addPanel failed: " + t.message)
            android.util.Log.w("CanPanel", "addPanel failed: " + t.message)
        }
    }

    private fun fillContent(panel: LinearLayout) {
        panel.removeAllViews()

        tvClock = null
        if (PanelPrefs.clockOn(this)) {
            tvClock = metric(30f, 0xFFF3F5F8.toInt()).apply { gravity = Gravity.CENTER }
        }
        tvSpeed = metric(36f, 0xFFF3F5F8.toInt())
        tvGear = metric(36f, 0xFFF3F5F8.toInt())
        tvCoolant = metric(28f, 0xFFF3F5F8.toInt()).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        tvAtp = metric(28f, 0xFFF3F5F8.toInt()).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        tvOutside = metric(28f, 0xFFF3F5F8.toInt()).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        tvVolt = metric(28f, 0xFFF3F5F8.toInt()).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        tvTrack = metric(26f, 0xFFF3F5F8.toInt()).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        tvTrack.text = trackText
        tvSpeed.text = lastSpeed
        tvGear.text = lastGear
        tvCoolant.text = lastCoolant
        tvAtp.text = lastAtp
        tvOutside.text = lastOutside
        tvVolt.text = lastVolt

        var first = true
        fun addBlock(view: View, weight: Float, blockWidth: Int?) {
            if (!first) panel.addView(divider())
            first = false
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            cell.addView(view, view.layoutParams ?: LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            panel.addView(cell, LinearLayout.LayoutParams(
                blockWidth ?: 0,
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (blockWidth == null) weight else 0f
            ))
        }

        if (PanelPrefs.clockOn(this)) {
            tvClock?.let { addBlock(clockView(it), 1f, clockWidth()) }
        }
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_GEAR)) {
            addBlock(tvGear, 1f, dp(56))
        }
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_SPEED)) {
            addBlock(speedBlock(), 1f, dp(150))
        }
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_COOLANT)) {
            addBlock(tempBlock("ДВС", tvCoolant), 1f, dp(180))
        }
        if (atpEnabled()) {
            addBlock(tempBlock("АКПП", tvAtp), 1f, dp(195))
        }
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_OUTSIDE)) {
            addBlock(tempBlock("Улица", tvOutside), 1f, dp(200))
        }
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_VOLT)) {
            addBlock(unitBlock("АКБ", tvVolt, " В", "00.0"), 1f, dp(170))
        }
        if (PanelPrefs.itemOn(this, PanelPrefs.ITEM_TRACK)) addBlock(tvTrack, 2f, null)

        handler.removeCallbacks(clockTask)
        if (tvClock != null) {
            updateClock()
            handler.postDelayed(clockTask, MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
        }
    }

    private fun clockWidth(): Int = dp(if (PanelPrefs.backOnClock(this)) 150 else 110)

    private fun clockView(time: TextView): View {
        if (!PanelPrefs.backOnClock(this)) return time
        val arrow = TextView(this).apply {
            text = "<<"
            setTextColor(0xFFF3F5F8.toInt())
            textSize = 34f
            typeface = Fonts.of(this@CanPanelService, 700)
            gravity = Gravity.CENTER
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { onClockBack() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(arrow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(8) })
            addView(time, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun onClockBack() {
        if (PanelAccessService.back()) return
        Toast.makeText(this, "Включите службу доступности «CAN панель»", Toast.LENGTH_SHORT).show()
        try {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
            ))
        } catch (_: Exception) {
        }
    }

    private fun buildCard(): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(0xF2161A20.toInt())
                setStroke(dp(1), 0x33FFFFFF)
            }
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        coverView = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0x1FFFFFFF)
            }
            clipToOutline = true
        }
        top.addView(coverView, LinearLayout.LayoutParams(dp(84), dp(84)))

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(14), 0)
        }
        cardTitle = TextView(this).apply {
            setTextColor(0xFFF3F5F8.toInt())
            textSize = 24f
            typeface = Fonts.of(this@CanPanelService, 600)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        cardSub = TextView(this).apply {
            setTextColor(0xFF8A93A1.toInt())
            textSize = 18f
            typeface = Fonts.of(this@CanPanelService, 400)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        info.addView(cardTitle)
        info.addView(cardSub)
        top.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        seg = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0x1FFFFFFF)
            }
            setOnClickListener { toggleSource() }
        }
        top.addView(seg, LinearLayout.LayoutParams(dp(132), dp(84)))
        card.addView(top)

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bottom.addView(chips, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        play = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_play)
            setColorFilter(0xFF12161C.toInt())
            setPadding(dp(21), dp(21), dp(21), dp(21))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFFFB300.toInt())
            }
            setOnClickListener { send("play_pause") }
        }
        bottom.addView(play, LinearLayout.LayoutParams(dp(84), dp(84)).apply { leftMargin = dp(15) })

        likeBtn = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_favorite_outline)
            setColorFilter(0xFFF3F5F8.toInt())
            setPadding(dp(21), dp(21), dp(21), dp(21))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x1FFFFFFF)
            }
            setOnClickListener { send("like") }
        }
        bottom.addView(likeBtn, LinearLayout.LayoutParams(dp(84), dp(84)).apply { leftMargin = dp(12) })

        card.addView(bottom)
        return card
    }

    private fun toggleSource() {
        send(if (sourceIsRadio) "source_music" else "source_radio")
    }

    private fun updateCard() {
        if (card == null) return
        cardTitle?.text = trackText
        cardSub?.text = if (sourceIsRadio) "Эфирное радио" else "Яндекс Музыка"
        play?.setImageResource(if (playingNow) R.drawable.ic_pause else R.drawable.ic_play)
        play?.setColorFilter(0xFF12161C.toInt())
        likeBtn?.setImageResource(if (likedNow) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline)
        likeBtn?.setColorFilter(if (likedNow) 0xFFFFB300.toInt() else 0xFFF3F5F8.toInt())
        rebuildChips()
        rebuildSeg()
        loadCover(coverUrl)
    }

    private fun rebuildChips() {
        val row = chips ?: return
        row.removeAllViews()
        val items = if (sourceIsRadio) {
            listOf("radio_stations" to R.drawable.ic_radio, "radio_favorites" to R.drawable.ic_favorite_filled)
        } else {
            listOf(
                "music_wave" to R.drawable.ic_yam_wave,
                "music_liked" to R.drawable.ic_favorite_filled,
                "music_playlist" to R.drawable.ic_playlist
            )
        }
        items.forEach { (cmd, icon) ->
            row.addView(
                iconButton(icon, cmd),
                LinearLayout.LayoutParams(dp(84), dp(84)).apply { rightMargin = dp(15) }
            )
        }
    }

    private fun iconButton(icon: Int, cmd: String): android.widget.ImageView = android.widget.ImageView(this).apply {
        setImageResource(icon)
        setColorFilter(0xFFF3F5F8.toInt())
        setPadding(dp(21), dp(21), dp(21), dp(21))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(0x1FFFFFFF)
        }
        setOnClickListener { send(cmd) }
    }

    private fun chip(caption: String, cmd: String): TextView = TextView(this).apply {
        text = caption
        gravity = Gravity.CENTER
        textSize = 12f
        setTextColor(if (cmd == "like" && likedNow) 0xFFFFB300.toInt() else 0xFFE7EAF0.toInt())
        typeface = Fonts.of(this@CanPanelService, 500)
        setPadding(dp(8), 0, dp(8), 0)
        background = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(0x14FFFFFF)
        }
        setOnClickListener { send(cmd) }
    }

    private fun rebuildSeg() {
        val row = seg ?: return
        row.removeAllViews()
        row.addView(segItem("Музыка", !sourceIsRadio), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        row.addView(segItem("Радио", sourceIsRadio), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        for (i in 0 until row.childCount) row.getChildAt(i).isClickable = false
    }

    private fun segItem(caption: String, active: Boolean): TextView = TextView(this).apply {
        text = caption
        gravity = Gravity.CENTER
        textSize = 18f
        typeface = Fonts.of(this@CanPanelService, if (active) 700 else 500)
        setTextColor(if (active) 0xFF12161C.toInt() else 0xFFB8C0CC.toInt())
        if (active) {
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0xFFFFB300.toInt())
            }
        }
    }

    private fun segItem(caption: String, active: Boolean, action: () -> Unit): TextView = TextView(this).apply {
        text = caption
        gravity = Gravity.CENTER
        textSize = 12f
        typeface = Fonts.of(this@CanPanelService, if (active) 700 else 500)
        setTextColor(if (active) 0xFF12161C.toInt() else 0xFFB8C0CC.toInt())
        setPadding(dp(12), dp(6), dp(12), dp(6))
        if (active) {
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0xFFFFB300.toInt())
            }
        }
        setOnClickListener { action() }
    }

    private fun toggleExpanded() {
        expanded = !expanded
        card?.visibility = if (expanded) View.VISIBLE else View.GONE
        val p = root ?: return
        val panelWidth = panelWidthFor()
        val windowWidth = if (expanded) expandedWidth(panelWidth) else panelWidth
        try {
            windowManager.updateViewLayout(
                p,
                WindowManager.LayoutParams(
                    windowWidth,
                    if (expanded) ViewGroup.LayoutParams.WRAP_CONTENT else 80,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = ((resources.displayMetrics.widthPixels - windowWidth) / 2).coerceAtLeast(0)
                    y = 0
                }
            )
        } catch (_: Exception) {
        }
        if (expanded) {
            updateCard()
            scheduleAutoHide()
        } else {
            handler.removeCallbacks(hideRunnable)
        }
    }

    private fun send(cmd: String) {
        if (expanded) scheduleAutoHide()
        try {
            sendBroadcast(Intent("com.haval.control").setPackage("com.haval.yamlauncher").putExtra("cmd", cmd))
        } catch (_: Exception) {
        }
    }

    private fun loadCover(url: String) {
        val view = coverView ?: return
        if (url.isBlank()) {
            view.setImageDrawable(null)
            return
        }
        val cached = coverCache.get(url)
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }
        coverExecutor.execute {
            val bmp = try {
                val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
            } catch (t: Throwable) {
                null
            }
            if (bmp != null) coverCache.put(url, bmp)
            handler.post { if (coverUrl == url) coverView?.setImageBitmap(bmp) }
        }
    }

    private val hideRunnable = Runnable {
        if (expanded) {
            expanded = false
            card?.visibility = View.GONE
            val p = root ?: return@Runnable
            try {
                windowManager.updateViewLayout(
                    p,
                    WindowManager.LayoutParams(
                        panelWidthFor(), 80,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = Gravity.TOP or Gravity.START
                        x = ((resources.displayMetrics.widthPixels - panelWidthFor()) / 2).coerceAtLeast(0)
                        y = 0
                    }
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun scheduleAutoHide() {
        handler.removeCallbacks(hideRunnable)
        val seconds = PanelPrefs.autoHide(this).coerceIn(5, 10)
        handler.postDelayed(hideRunnable, seconds * 1000L)
    }

    private fun requestState() {
        try {
            sendBroadcast(Intent("com.haval.control").setPackage("com.haval.yamlauncher").putExtra("cmd", "state_request"))
        } catch (_: Exception) {
        }
    }
    private fun removePanel() {
        handler.removeCallbacks(clockTask)
        val p = root
        if (p == null) {
            added = false
            return
        }
        val attached = p.isAttachedToWindow
        if (added || attached) {
            try {
                windowManager.removeView(p)
                PanelLog.d("panel removed ok added=" + added + " attached=" + attached)
            } catch (t: Throwable) {
                PanelLog.d("panel remove failed: " + t.message)
            }
        } else {
            PanelLog.d("panel removed skip added=false attached=false")
        }
        added = false
        root = null
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(0x33FFFFFF)
        layoutParams = LinearLayout.LayoutParams(dp(1), dp(40)).apply {
            leftMargin = dp(18)
            rightMargin = dp(18)
        }
    }

    private fun metric(sp: Float, color: Int): TextView = TextView(this).apply {
        setTextColor(color)
        textSize = sp
        typeface = Fonts.of(this@CanPanelService, 700)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun valueView(sp: Float): TextView = TextView(this).apply {
        setTextColor(0xFFF3F5F8.toInt())
        textSize = sp
        typeface = Fonts.of(this@CanPanelService, 700)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        minWidth = dp(3) * 1
    }

    private fun speedBlock(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvSpeed = metric(28f, 0xFFF3F5F8.toInt()).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            text = lastSpeed
        }
        box.addView(tvSpeed, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        box.addView(label(" км/ч", 28f))
        return box
    }

    private fun tempBlock(name: String, tv: TextView): View = unitBlock(name, tv, " °C", "-00")

    private fun unitBlock(name: String, tv: TextView, unit: String, sample: String): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        box.addView(label("$name ", 28f))
        box.addView(tv, LinearLayout.LayoutParams(ceil(tv.paint.measureText(sample)).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(label(unit, 28f).apply { isSingleLine = true })
        return box
    }

    private fun label(text: String, sp: Float): TextView = TextView(this).apply {
        this.text = text
        setTextColor(0xFF8A93A1.toInt())
        textSize = sp
        typeface = Fonts.of(this@CanPanelService, 500)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun unit(text: String, sp: Float): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(0xFF8A93A1.toInt())
            textSize = sp
            setPadding(dp(8), 0, 0, 0)
            typeface = Fonts.of(this@CanPanelService, 500)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun gearLabel(v: Int): String = when (v) {
        -1 -> "—"
        in 1..6 -> v.toString()
        else -> "P"
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
