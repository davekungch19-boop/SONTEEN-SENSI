package com.sonteen.sensi

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    companion object {
        init {
            System.loadLibrary("son_guard")
        }
    }

    private external fun nativeVerifyIntegrity(context: Context): Boolean
    private external fun nativeGetAuthEndpoint(): String

    private lateinit var statusText: TextView
    private lateinit var keyInput: EditText
    private lateinit var verifyBtn: Button

    @SuppressLint("HardwareIds")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. ตรวจสอบลายเซ็น APK และ Anti-Debug ตั้งแต่เปิดแอป
        if (!nativeVerifyIntegrity(this)) {
            finishAffinity()
            return
        }

        val prefs = getSharedPreferences("sonteen_prefs", Context.MODE_PRIVATE)
        val savedKey = prefs.getString("auth_key", "") ?: ""

        // สร้าง UI โทนดำ-ม่วงนีออน (#0D0614 / #A000C8 / #BF55EC)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D0614"))
            setPadding(56, 56, 56, 56)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 56, 48, 56)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#160B24"))
                cornerRadius = 36f
                setStroke(3, Color.parseColor("#A000C8"))
            }
        }

        val logoView = ImageView(this).apply {
            setImageResource(R.drawable.ic_sonteen_logo)
            layoutParams = LinearLayout.LayoutParams(260, 260).apply {
                bottomMargin = 24
            }
        }

        val titleView = TextView(this).apply {
            text = "SONTEEN SENSI"
            textSize = 24f
            setTextColor(Color.parseColor("#E0A8FF"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val subtitleView = TextView(this).apply {
            text = "EXTERNAL ROOT PANEL • FF 1.132.1 (OB55)"
            textSize = 11f
            setTextColor(Color.parseColor("#9D65C9"))
            gravity = Gravity.CENTER
            setPadding(0, 6, 0, 36)
        }

        keyInput = EditText(this).apply {
            hint = "ENTER LICENSE KEY"
            setText(savedKey)
            setHintTextColor(Color.parseColor("#6E4A8E"))
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setPadding(36, 32, 36, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F071A"))
                cornerRadius = 20f
                setStroke(2, Color.parseColor("#6A008A"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 28 }
        }

        verifyBtn = Button(this).apply {
            text = "VERIFY & LAUNCH ROOT PANEL"
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#A000C8"))
                cornerRadius = 22f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                130
            ).apply { bottomMargin = 24 }
        }

        statusText = TextView(this).apply {
            text = "STATUS: WAITING FOR KEY"
            textSize = 12f
            setTextColor(Color.parseColor("#B589D6"))
            gravity = Gravity.CENTER
        }

        card.addView(logoView)
        card.addView(titleView)
        card.addView(subtitleView)
        card.addView(keyInput)
        card.addView(verifyBtn)
        card.addView(statusText)
        root.addView(card)
        setContentView(root)

        verifyBtn.setOnClickListener {
            val key = keyInput.text.toString().trim()
            if (key.isEmpty()) {
                statusText.setTextColor(Color.parseColor("#FF5277"))
                statusText.text = "PLEASE ENTER YOUR KEY"
                return@setOnClickListener
            }
            prefs.edit().putString("auth_key", key).apply()
            verifyKeyAndStart(key)
        }
    }

    @SuppressLint("HardwareIds")
    private fun verifyKeyAndStart(key: String) {
        verifyBtn.isEnabled = false
        statusText.setTextColor(Color.parseColor("#D580FF"))
        statusText.text = "VERIFYING KEY WITH SERVER..."

        val hwid = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "UNKNOWN_HWID"

        thread {
            try {
                val url = URL(nativeGetAuthEndpoint())
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                }

                val payload = JSONObject().apply {
                    put("key", key)
                    put("hwid", hwid)
                }

                OutputStreamWriter(conn.outputStream, "UTF-8").use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val responseStr = BufferedReader(InputStreamReader(stream)).use { it.readText() }
                val json = JSONObject(responseStr)

                val success = json.optBoolean("success", false)
                val message = json.optString("message", "Unknown response")
                val expiresAt = json.optString("expiresAt", "")

                runOnUiThread {
                    if (success) {
                        statusText.setTextColor(Color.parseColor("#69F0AE"))
                        statusText.text = "VERIFIED ($message)\nEXP: $expiresAt"
                        launchRootAndOverlay()
                    } else {
                        verifyBtn.isEnabled = true
                        statusText.setTextColor(Color.parseColor("#FF5277"))
                        statusText.text = "FAILED: $message"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    verifyBtn.isEnabled = true
                    statusText.setTextColor(Color.parseColor("#FF5277"))
                    statusText.text = "NETWORK ERROR: ${e.localizedMessage}"
                }
            }
        }
    }

    private fun launchRootAndOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            statusText.text = "GRANT OVERLAY PERMISSION FIRST"
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            verifyBtn.isEnabled = true
            return
        }

        statusText.text = "REQUESTING ROOT ACCESS..."
        thread {
            val daemonStarted = startRootDaemon()
            runOnUiThread {
                if (!daemonStarted) {
                    verifyBtn.isEnabled = true
                    statusText.setTextColor(Color.parseColor("#FF5277"))
                    statusText.text = "ROOT ACCESS DENIED (SU FAILED)"
                    return@runOnUiThread
                }

                val serviceIntent = Intent(this, FloatingSensiService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }
                moveTaskToBack(true)
            }
        }
    }

    private fun startRootDaemon(): Boolean {
        return try {
            // คัดลอก binary son_daemon จาก nativeLibraryDir ไปยัง /data/local/tmp เพื่อรันด้วยสิทธิ์ root
            val srcBin = File(applicationInfo.nativeLibraryDir, "libson_daemon.so")
            val dstPath = "/data/local/tmp/son_daemon"

            val cmds = arrayOf(
                "pkill -f son_daemon || true",
                "cp ${srcBin.absolutePath} $dstPath",
                "chmod 755 $dstPath",
                "nohup $dstPath >/dev/null 2>&1 &"
            )

            val process = Runtime.getRuntime().exec("su")
            val os = OutputStreamWriter(process.outputStream)
            for (cmd in cmds) {
                os.write("$cmd\n")
            }
            os.write("exit\n")
            os.flush()
            process.waitFor() == 0
        } catch (e: Exception) {
            false
        }
    }
}
