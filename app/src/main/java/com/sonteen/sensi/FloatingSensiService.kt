package com.sonteen.sensi

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import kotlin.concurrent.thread
import kotlin.math.abs

class FloatingSensiService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingIconView: ImageView
    private lateinit var menuContainer: LinearLayout
    private lateinit var iconParams: WindowManager.LayoutParams
    private lateinit var menuParams: WindowManager.LayoutParams

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        setupFloatingIcon()
        setupPurpleMenu()
    }

    private fun startForegroundNotification() {
        val channelId = "sonteen_sensi_overlay"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "SONTEEN SENSI Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("SONTEEN SENSI")
                .setContentText("Root External Panel Active")
                .setSmallIcon(R.drawable.ic_sonteen_logo)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("SONTEEN SENSI")
                .setSmallIcon(R.drawable.ic_sonteen_logo)
                .build()
        }
        startForeground(1337, notification)
    }

    private fun overlayLayoutType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFloatingIcon() {
        floatingIconView = ImageView(this).apply {
            setImageResource(R.drawable.ic_sonteen_logo)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#180929"))
                setStroke(4, Color.parseColor("#BF55EC"))
            }
            setPadding(8, 8, 8, 8)
        }

        iconParams = WindowManager.LayoutParams(
            145,
            145,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 220
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        floatingIconView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = iconParams.x
                    initialY = iconParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    iconParams.x = initialX + (event.rawX - initialTouchX).toInt()
                    iconParams.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(floatingIconView, iconParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = abs(event.rawX - initialTouchX)
                    val dy = abs(event.rawY - initialTouchY)
                    if (dx < 12f && dy < 12f) {
                        floatingIconView.visibility = View.GONE
                        menuContainer.visibility = View.VISIBLE
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(floatingIconView, iconParams)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupPurpleMenu() {
        menuContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(32, 28, 32, 28)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E612071F"))
                cornerRadius = 32f
                setStroke(4, Color.parseColor("#A000C8"))
            }
        }

        // Header Bar (ลากย้ายหน้าต่างได้ + ปุ่มย่อ)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 4, 8, 20)
        }

        val headerIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_sonteen_logo)
            layoutParams = LinearLayout.LayoutParams(76, 76).apply { rightMargin = 18 }
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleTv = TextView(this).apply {
            text = "SONTEEN SENSI"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#E5B3FF"))
        }

        val subTv = TextView(this).apply {
            text = "ROOT EXTERNAL • FF 1.132.1"
            textSize = 10f
            setTextColor(Color.parseColor("#9D65C9"))
        }

        val minimizeBtn = TextView(this).apply {
            text = "—"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#6A008A"))
                cornerRadius = 16f
            }
            layoutParams = LinearLayout.LayoutParams(72, 72)
            setOnClickListener {
                menuContainer.visibility = View.GONE
                floatingIconView.visibility = View.VISIBLE
            }
        }

        titleCol.addView(titleTv)
        titleCol.addView(subTv)
        header.addView(headerIcon)
        header.addView(titleCol)
        header.addView(minimizeBtn)
        menuContainer.addView(header)

        // เส้นคั่นสีม่วงนีออน
        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#6A008A"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                2
            ).apply { bottomMargin = 16 }
        }
        menuContainer.addView(divider)

        // รายการฟังก์ชันจาก Bools.h / Main.cpp (OB55)
        val scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                560
            )
        }

        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val features = listOf(
            "NO_RECOIL" to "No Recoil (Zero Scatter)",
            "FAST_RELOAD" to "Fast Reload Guns",
            "FAST_SWAP" to "Fast Weapon Swap",
            "SPEED_JOYSTICK" to "Speed Joystick (FoldWing)",
            "HIGH_FPS" to "Unlock 120/144 FPS",
            "RESET_GUEST" to "Reset Guest Bypass",
            "INDIA_LOGIN" to "India Server Login"
        )

        for ((cmdId, label) in features) {
            listLayout.addView(createFeatureSwitch(cmdId, label))
        }

        scrollView.addView(listLayout)
        menuContainer.addView(scrollView)

        // ปุ่มปิดโปรทั้งหมด
        val exitBtn = Button(this).apply {
            text = "UNLOAD & EXIT"
            textSize = 12f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#3B0A54"))
                cornerRadius = 18f
                setStroke(2, Color.parseColor("#BF55EC"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                96
            ).apply { topMargin = 18 }
            setOnClickListener {
                sendDaemonCommand("EXIT:0")
                stopSelf()
            }
        }
        menuContainer.addView(exitBtn)

        menuParams = WindowManager.LayoutParams(
            680,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        var dragX = 0
        var dragY = 0
        var touchX = 0f
        var touchY = 0f
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragX = menuParams.x
                    dragY = menuParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    menuParams.x = dragX + (event.rawX - touchX).toInt()
                    menuParams.y = dragY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(menuContainer, menuParams)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(menuContainer, menuParams)
    }

    private fun createFeatureSwitch(cmdId: String, labelText: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 18, 24, 18)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1D0D30"))
                cornerRadius = 18f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }

        val tv = TextView(this).apply {
            text = labelText
            textSize = 13f
            setTextColor(Color.parseColor("#F3E5FF"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val toggle = Switch(this).apply {
            setOnCheckedChangeListener { _, isChecked ->
                val state = if (isChecked) 1 else 0
                sendDaemonCommand("$cmdId:$state")
            }
        }

        row.addView(tv)
        row.addView(toggle)
        return row
    }

    private fun sendDaemonCommand(command: String) {
        thread {
            try {
                val socket = LocalSocket()
                socket.connect(LocalSocketAddress("sonteen_sensi_sock", LocalSocketAddress.Namespace.ABSTRACT))
                socket.outputStream.write((command + "\n").toByteArray(Charsets.UTF_8))
                socket.outputStream.flush()
                socket.close()
            } catch (_: Exception) {
                // Daemon กำลังรอเกมเปิดหรือยังไม่ได้รัน
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::floatingIconView.isInitialized) windowManager.removeView(floatingIconView)
        if (::menuContainer.isInitialized) windowManager.removeView(menuContainer)
    }
}
