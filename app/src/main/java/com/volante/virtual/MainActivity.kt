package com.volante.virtual

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.method.DigitsKeyListener
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.roundToInt

// ===== Ajustes =====
private const val MAX_ANGLE = 90f      // graus de giro do celular = esterço total
private const val DEADZONE = 1.0f      // graus
private const val ALPHA = 0.20f        // low-pass: menor = mais suave, maior = mais rápido
private const val PERIOD_NS = 16_666_667L // 60 Hz

class ControlState {
    @Volatile var angle = 0f
    @Volatile var accel = 0f
    @Volatile var brake = 0f
    @Volatile var up = false
    @Volatile var down = false
    @Volatile var hand = false
    @Volatile var horn = false
}

class PanelView(
    ctx: Context,
    private val st: ControlState,
    private val onCalibrate: () -> Unit
) : View(ctx) {

    private val rAccel = RectF(); private val rBrake = RectF()
    private val rUp = RectF(); private val rDown = RectF()
    private val rHand = RectF(); private val rCal = RectF(); private val rHorn = RectF()
    private val tmp = RectF()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
    private var calDown = false
    private var lastDeg = Int.MIN_VALUE
    private var degText = ""
    private var cx = 0f; private var cy = 0f; private var wr = 0f

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val W = w.toFloat(); val H = h.toFloat()
        rDown.set(.04f * W, .05f * H, .22f * W, .34f * H)
        rBrake.set(.04f * W, .38f * H, .22f * W, .96f * H)
        rUp.set(.78f * W, .05f * H, .96f * W, .34f * H)
        rAccel.set(.78f * W, .38f * H, .96f * W, .96f * H)
        rHand.set(.26f * W, .78f * H, .40f * W, .95f * H)
        rCal.set(.42f * W, .78f * H, .58f * W, .95f * H)
        rHorn.set(.60f * W, .78f * H, .74f * W, .95f * H)
        cx = W / 2f; cy = .42f * H; wr = .15f * H
        t.textSize = H * 0.045f
        p.strokeWidth = H * 0.012f
    }

    // Multitouch: recalcula o estado de TODOS os dedos a cada evento
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val a = e.actionMasked
        var acc = 0f; var brk = 0f
        var up = false; var dn = false; var hand = false; var horn = false; var cal = false
        if (a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL) {
            val skip = if (a == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
            for (i in 0 until e.pointerCount) {
                if (i == skip) continue
                val x = e.getX(i); val y = e.getY(i)
                when {
                    rAccel.contains(x, y) -> acc = max(acc, ((rAccel.bottom - y) / rAccel.height()).coerceIn(0f, 1f))
                    rBrake.contains(x, y) -> brk = max(brk, ((rBrake.bottom - y) / rBrake.height()).coerceIn(0f, 1f))
                    rUp.contains(x, y) -> up = true
                    rDown.contains(x, y) -> dn = true
                    rHand.contains(x, y) -> hand = true
                    rHorn.contains(x, y) -> horn = true
                    rCal.contains(x, y) -> cal = true
                }
            }
        }
        st.accel = acc; st.brake = brk; st.up = up; st.down = dn; st.hand = hand; st.horn = horn
        if (cal && !calDown) onCalibrate()
        calDown = cal
        invalidate()
        return true
    }

    private fun btn(r: RectF, label: String, on: Boolean, color: Int) {
        p.style = Paint.Style.FILL
        p.color = if (on) color else 0xFF2A2F36.toInt()
        canvas?.drawRoundRect(r, 28f, 28f, p)
        canvas?.drawText(label, r.centerX(), r.centerY() + t.textSize / 3f, t)
    }

    private var canvas: Canvas? = null

    private fun pedal(r: RectF, label: String, v: Float, color: Int) {
        p.style = Paint.Style.FILL
        p.color = 0xFF2A2F36.toInt()
        canvas?.drawRoundRect(r, 28f, 28f, p)
        if (v > 0f) {
            tmp.set(r.left, r.bottom - r.height() * v, r.right, r.bottom)
            p.color = color
            canvas?.drawRoundRect(tmp, 28f, 28f, p)
        }
        canvas?.drawText(label, r.centerX(), r.top + t.textSize * 1.5f, t)
    }

    override fun onDraw(c: Canvas) {
        canvas = c
        c.drawColor(0xFF101418.toInt())

        pedal(rAccel, "ACELERA", st.accel, 0xFF2E9E4F.toInt())
        pedal(rBrake, "FREIO", st.brake, 0xFFC0392B.toInt())
        btn(rUp, "MARCHA +", st.up, 0xFF2D6CDF.toInt())
        btn(rDown, "MARCHA -", st.down, 0xFF2D6CDF.toInt())
        btn(rHand, "FREIO MÃO", st.hand, 0xFFE0A100.toInt())
        btn(rCal, "CALIBRAR", calDown, 0xFF7B4FD6.toInt())
        btn(rHorn, "BUZINA", st.horn, 0xFFE0A100.toInt())

        // volante
        val ang = st.angle
        p.style = Paint.Style.STROKE; p.color = Color.WHITE
        c.save()
        c.rotate(ang, cx, cy)
        c.drawCircle(cx, cy, wr, p)
        p.color = 0xFFE0A100.toInt()
        c.drawLine(cx, cy - wr, cx, cy - wr * 0.65f, p)   // marcador do topo
        p.color = Color.WHITE
        c.drawLine(cx - wr, cy, cx + wr, cy, p)
        c.restore()

        val deg = ang.roundToInt()
        if (deg != lastDeg) { lastDeg = deg; degText = "$deg°" }
        c.drawText(degText, cx, cy + wr + t.textSize * 1.6f, t)

        // barras acelerador (direita) e freio (esquerda)
        val by = height * .67f; val bh = height * .035f
        p.style = Paint.Style.FILL; p.color = 0xFF2A2F36.toInt()
        tmp.set(.26f * width, by, .48f * width, by + bh); c.drawRect(tmp, p)
        tmp.set(.52f * width, by, .74f * width, by + bh); c.drawRect(tmp, p)
        p.color = 0xFFC0392B.toInt()
        tmp.set(.48f * width - .22f * width * st.brake, by, .48f * width, by + bh); c.drawRect(tmp, p)
        p.color = 0xFF2E9E4F.toInt()
        tmp.set(.52f * width, by, .52f * width + .22f * width * st.accel, by + bh); c.drawRect(tmp, p)
    }
}

class MainActivity : Activity(), SensorEventListener {

    private val st = ControlState()
    private lateinit var sm: SensorManager
    private var accSensor: Sensor? = null
    private lateinit var panel: PanelView
    private lateinit var root: FrameLayout
    private lateinit var etIp: EditText
    private lateinit var etPort: EditText
    private lateinit var btnConn: Button
    private lateinit var btnMap: Button
    private var buttonMapping = arrayOf("RB", "LB", "Y", "B")
    private val mappingOptions = arrayOf("A", "B", "X", "Y", "LB", "RB", "LS", "RS")
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sendJob: Job? = null

    private var fx = 0f; private var fy = 0f; private var filterInit = false
    private var rawAngle = 0f; private var offset = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accSensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accSensor == null) Toast.makeText(this, "Sem acelerômetro!", Toast.LENGTH_LONG).show()

        val d = resources.displayMetrics.density
        val prefs = getSharedPreferences("volante", MODE_PRIVATE)
        buttonMapping = arrayOf(
            prefs.getString("map_up", "RB") ?: "RB",
            prefs.getString("map_down", "LB") ?: "LB",
            prefs.getString("map_hand", "Y") ?: "Y",
            prefs.getString("map_horn", "B") ?: "B"
        )

        root = FrameLayout(this).apply { isFocusableInTouchMode = true }
        panel = PanelView(this, st) { calibrate() }
        root.addView(panel, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        etIp = EditText(this).apply {
            hint = "IP do PC"; setText(prefs.getString("ip", "192.168.0.10"))
            setSingleLine(); textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT
            keyListener = DigitsKeyListener.getInstance("0123456789.")
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
        }
        etPort = EditText(this).apply {
            hint = "Porta"; setText(prefs.getInt("port", 5555).toString())
            setSingleLine(); textSize = 14f
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
        }
        btnConn = Button(this).apply {
            text = "Conectar"; textSize = 13f
            setOnClickListener { if (sendJob?.isActive == true) disconnect() else connect() }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0x99000000.toInt())
            addView(etIp, LinearLayout.LayoutParams((150 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(etPort, LinearLayout.LayoutParams((70 * d).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(btnConn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (44 * d).toInt()))
        }
        root.addView(row, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = (6 * d).toInt() })

        btnMap = Button(this).apply {
            text = "Mapear botões"; textSize = 12f
            setOnClickListener { showMappingDialog() }
        }
        root.addView(btnMap, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, (40 * d).toInt(),
            Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = (52 * d).toInt() })

        setContentView(root)
        immersive()
    }

    private fun showMappingDialog() {
        val labels = arrayOf("Marcha +", "Marcha -", "Freio de mão", "Buzina")
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 8, 24, 0)
        }
        val spinners = Array(4) { Spinner(this) }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, mappingOptions).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        for (i in spinners.indices) {
            layout.addView(TextView(this).apply {
                text = labels[i]
                textSize = 14f
                setPadding(0, 12, 0, 0)
            })
            spinners[i].adapter = adapter
            spinners[i].setSelection(mappingOptions.indexOf(buttonMapping[i]).coerceAtLeast(0))
            layout.addView(spinners[i])
        }

        AlertDialog.Builder(this)
            .setTitle("Mapear botões do controle")
            .setView(layout)
            .setPositiveButton("Salvar") { _, _ ->
                buttonMapping = Array(4) { spinners[it].selectedItem.toString() }
                getSharedPreferences("volante", MODE_PRIVATE).edit()
                    .putString("map_up", buttonMapping[0])
                    .putString("map_down", buttonMapping[1])
                    .putString("map_hand", buttonMapping[2])
                    .putString("map_horn", buttonMapping[3])
                    .apply()
                Toast.makeText(this, "Mapeamento salvo", Toast.LENGTH_SHORT).show()
                if (sendJob?.isActive == true) {
                    val ip = etIp.text.toString().trim()
                    val port = etPort.text.toString().toIntOrNull()
                    if (ip.isNotEmpty() && port != null) {
                        ioScope.launch {
                            try {
                                DatagramSocket().use { sock ->
                                    sendMapping(sock, InetAddress.getByName(ip), port, buttonMapping.copyOf())
                                }
                            } catch (_: Exception) { }
                        }
                    }
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun sendMapping(sock: DatagramSocket, addr: InetAddress, port: Int, mapping: Array<String>) {
        val payload = ("MAP|" + mapping.joinToString("|")).toByteArray(Charsets.US_ASCII)
        sock.send(DatagramPacket(payload, payload.size, addr, port))
    }

    // ===== Sensor =====
    override fun onResume() {
        super.onResume()
        accSensor?.let { sm.registerListener(this, it, 10_000) } // 100 Hz (sem permissão extra)
    }

    override fun onPause() {
        super.onPause()
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(ev: SensorEvent) {
        val ax = ev.values[0]; val ay = ev.values[1]
        if (!filterInit) { fx = ax; fy = ay; filterInit = true }
        else { fx += ALPHA * (ax - fx); fy += ALPHA * (ay - fy) } // low-pass nos eixos (sem problema de wrap)

        @Suppress("DEPRECATION")
        val rot = windowManager.defaultDisplay.rotation
        val a = if (rot == Surface.ROTATION_270) atan2(-fy, -fx) else atan2(fy, fx)
        rawAngle = Math.toDegrees(a.toDouble()).toFloat()
        publishAngle()
        panel.invalidate()
    }

    override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}

    private fun publishAngle() {
        var dg = rawAngle - offset
        if (dg > 180f) dg -= 360f else if (dg < -180f) dg += 360f
        if (abs(dg) < DEADZONE) dg = 0f
        st.angle = dg.coerceIn(-MAX_ANGLE, MAX_ANGLE)
    }

    private fun calibrate() { offset = rawAngle; publishAngle() }

    // ===== Rede =====
    private fun connect() {
        val ip = etIp.text.toString().trim()
        val port = etPort.text.toString().toIntOrNull()
        if (ip.isEmpty() || port == null || port !in 1..65535) {
            Toast.makeText(this, "IP/porta inválidos", Toast.LENGTH_SHORT).show(); return
        }
        getSharedPreferences("volante", MODE_PRIVATE).edit().putString("ip", ip).putInt("port", port).apply()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(root.windowToken, 0)
        root.requestFocus()
        btnConn.text = "Desconectar"
        sendJob = ioScope.launch { runSender(ip, port) }
    }

    private fun disconnect() {
        sendJob?.cancel(); sendJob = null
        btnConn.text = "Conectar"
    }

    private suspend fun runSender(ip: String, port: Int) {
        try {
            val addr = InetAddress.getByName(ip)
            DatagramSocket().use { sock ->
                sendMapping(sock, addr, port, buttonMapping.copyOf())
                val buf = ByteArray(64)
                val pkt = DatagramPacket(buf, buf.size, addr, port)
                var next = System.nanoTime()
                while (currentCoroutineContext().isActive) {
                    pkt.length = encode(buf)
                    try { sock.send(pkt) } catch (_: IOException) { /* rede caiu: tenta de novo */ }
                    next += PERIOD_NS
                    val wait = (next - System.nanoTime()) / 1_000_000L
                    if (wait > 0) delay(wait) else next = System.nanoTime()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runOnUiThread {
                Toast.makeText(this, "Erro: ${e.message}", Toast.LENGTH_LONG).show()
                btnConn.text = "Conectar"
            }
        }
    }

    // Formato: ANGULO|ACEL|FREIO|UP|DOWN|EXTRAS  (inteiros; angulo -1000..1000, pedais 0..1000)
    // EXTRAS: bit0 = freio de mão, bit1 = buzina/farol. O server aplica o mapeamento configurado.
    private fun encode(b: ByteArray): Int {
        var p = putInt(b, 0, (st.angle / MAX_ANGLE * 1000f).roundToInt()); b[p++] = '|'.code.toByte()
        p = putInt(b, p, (st.accel * 1000f).roundToInt()); b[p++] = '|'.code.toByte()
        p = putInt(b, p, (st.brake * 1000f).roundToInt()); b[p++] = '|'.code.toByte()
        p = putInt(b, p, if (st.up) 1 else 0); b[p++] = '|'.code.toByte()
        p = putInt(b, p, if (st.down) 1 else 0); b[p++] = '|'.code.toByte()
        p = putInt(b, p, (if (st.hand) 1 else 0) or (if (st.horn) 2 else 0))
        return p
    }

    private fun putInt(b: ByteArray, start: Int, value: Int): Int {
        var p = start; var v = value
        if (v < 0) { b[p++] = '-'.code.toByte(); v = -v }
        var div = 1
        while (v / div >= 10) div *= 10
        while (div > 0) { b[p++] = ('0'.code + (v / div) % 10).toByte(); div /= 10 }
        return p
    }

    // ===== Tela cheia =====
    private fun immersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    override fun onDestroy() {
        super.onDestroy()
        ioScope.cancel()
    }
}