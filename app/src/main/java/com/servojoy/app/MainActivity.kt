package com.servojoy.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.UUID

/*
  ServoJoy v1.0 - App Android para o firmware servo_joystick_ble v1.3
  Protocolo:
   - Comando (app -> ESP32), 5 bytes: [x int8][y int8][bloqueio 0/1][vel 1..3][amp 1..3]
   - Status  (ESP32 -> app), 7 bytes: [angFT int16][angED int16][vel][amp][bloqueio]
*/
@SuppressLint("MissingPermission", "SetTextI18n", "UseSwitchCompatOrMaterialCode")
class MainActivity : Activity() {

    private companion object {
        val SVC: UUID = UUID.fromString("4fafc201-1fb5-459e-8fcc-c5c9c331914b")
        val CMD: UUID = UUID.fromString("beb5483e-36e1-4688-b7f5-ea07361b26a8")
        val STA: UUID = UUID.fromString("1c95d5e3-d8f7-413a-bf3d-7a2e5d7be87e")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val REQ_PERM = 1
        const val REQ_BT = 2

        val C_BG = 0xFF111418.toInt()
        val C_CARD = 0xFF1C2128.toInt()
        val C_TXT = 0xFFE6EDF3.toInt()
        val C_MUT = 0xFF8B949E.toInt()
        val C_ACC = 0xFF2F81F7.toInt()
        val C_OK = 0xFF3FB950.toInt()
        val C_WARN = 0xFFF85149.toInt()
        val C_BTN = 0xFF2D333B.toInt()

        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    }

    private val main = Handler(Looper.getMainLooper())
    private var adapter: BluetoothAdapter? = null

    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var chCmd: BluetoothGattCharacteristic? = null
    @Volatile private var pronto = false
    @Volatile private var ocupado = false
    private var ocupadoDesde = 0L
    private var sujo = true
    private var ultimoEnvio = 0L
    private var scanCb: ScanCallback? = null

    // estado enviado ao ESP32
    private var jx = 0
    private var jy = 0
    private var bloq = false
    private var vel = 2
    private var amp = 2

    // telas
    private lateinit var tvEstado: TextView
    private lateinit var dot: View
    private lateinit var btnCon: Button
    private lateinit var tvFT: TextView
    private lateinit var tvED: TextView
    private lateinit var joy: JoystickView
    private val btVel = arrayOfNulls<Button>(3)
    private val btAmp = arrayOfNulls<Button>(3)

    // ===================== Ciclo de vida =====================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = C_BG
        window.navigationBarColor = C_BG
        adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        setContentView(criarTela())
        atualizarSeg()
        setEstado("Desconectado", conectado = false)
        main.post(laco)
    }

    override fun onPause() {
        super.onPause()
        if (::joy.isInitialized) joy.resetar()   // solta o joystick ao sair do app
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        pararScan()
        desconectar()
        super.onDestroy()
    }

    // ===================== Tela =====================
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun fundo(cor: Int, raio: Int) = GradientDrawable().apply {
        setColor(cor)
        cornerRadius = dp(raio).toFloat()
    }

    private fun texto(t: String, sp: Float, cor: Int, negrito: Boolean = false) = TextView(this).apply {
        text = t
        textSize = sp
        setTextColor(cor)
        if (negrito) setTypeface(typeface, Typeface.BOLD)
    }

    private fun botao(t: String, acao: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        textSize = 15f
        setTextColor(C_TXT)
        background = fundo(C_BTN, 10)
        stateListAnimator = null
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(16), dp(10), dp(16), dp(10))
        setOnClickListener { acao() }
    }

    private fun linha(rotulo: String, direita: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(54)
        addView(texto(rotulo, 15f, C_TXT), LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(direita)
    }

    private fun segmento(alvo: Array<Button?>, aoEscolher: (Int) -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        for (i in 1..3) {
            val b = botao(i.toString()) { aoEscolher(i) }
            b.setPadding(0, 0, 0, 0)
            alvo[i - 1] = b
            addView(b, LinearLayout.LayoutParams(dp(52), dp(44)).apply { leftMargin = dp(6) })
        }
    }

    private fun criarTela(): View {
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C_BG)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        // ---- Cabeçalho ----
        val cab = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val colTitulo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        colTitulo.addView(texto("Servo Joystick", 20f, C_TXT, negrito = true))
        val linhaEst = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        dot = View(this)
        linhaEst.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(6) })
        tvEstado = texto("Desconectado", 13f, C_MUT)
        linhaEst.addView(tvEstado)
        colTitulo.addView(linhaEst)
        cab.addView(colTitulo, LinearLayout.LayoutParams(0, WRAP, 1f))
        btnCon = botao("Conectar") { aoTocarConectar() }
        cab.addView(btnCon)
        raiz.addView(cab)

        // ---- Joystick ----
        val cardJoy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fundo(C_CARD, 14)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        joy = JoystickView(this).apply {
            aoMover = { x, y ->
                if (x != jx || y != jy) {
                    jx = x
                    jy = y
                    marcar()
                }
            }
        }
        cardJoy.addView(joy, LinearLayout.LayoutParams(MATCH, 0, 1f))
        val tel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        tvFT = texto("Frente/Trás: --", 14f, C_MUT)
        tvED = texto("Esq/Dir: --", 14f, C_MUT)
        tel.addView(tvFT, LinearLayout.LayoutParams(0, WRAP, 1f))
        tel.addView(tvED, LinearLayout.LayoutParams(0, WRAP, 1f))
        tvFT.gravity = Gravity.CENTER
        tvED.gravity = Gravity.CENTER
        cardJoy.addView(tel, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        raiz.addView(cardJoy, LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = dp(12) })

        // ---- Controles ----
        val cardCtrl = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fundo(C_CARD, 14)
            setPadding(dp(14), dp(4), dp(14), dp(4))
        }
        val sw = Switch(this).apply {
            setOnCheckedChangeListener { _, marcado ->
                bloq = marcado
                marcar()
            }
        }
        cardCtrl.addView(linha("Bloquear botões físicos", sw))
        cardCtrl.addView(linha("Velocidade", segmento(btVel) { vel = it; atualizarSeg(); marcar() }))
        cardCtrl.addView(linha("Amplitude", segmento(btAmp) { amp = it; atualizarSeg(); marcar() }))
        raiz.addView(cardCtrl, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) })

        return raiz
    }

    private fun atualizarSeg() {
        for (i in 0..2) {
            btVel[i]?.background = fundo(if (i + 1 == vel) C_ACC else C_BTN, 10)
            btAmp[i]?.background = fundo(if (i + 1 == amp) C_ACC else C_BTN, 10)
        }
    }

    private fun setEstado(txt: String, conectado: Boolean, emAndamento: Boolean = false) {
        tvEstado.text = txt
        dot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (conectado) C_OK else if (emAndamento) C_ACC else C_WARN)
        }
        btnCon.text = if (conectado) "Desconectar" else if (emAndamento) "Cancelar" else "Conectar"
        btnCon.background = fundo(if (conectado || emAndamento) C_WARN else C_ACC, 10)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    // ===================== Conexão =====================
    private fun aoTocarConectar() {
        if (gatt != null) {
            desconectar()
            return
        }
        iniciarConexao()
    }

    private fun permissoesNecessarias(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun temPermissoes(): Boolean =
        permissoesNecessarias().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun iniciarConexao() {
        val ad = adapter
        if (ad == null) {
            toast("Este celular não tem Bluetooth.")
            return
        }
        if (!temPermissoes()) {
            requestPermissions(permissoesNecessarias(), REQ_PERM)
            return
        }
        if (!ad.isEnabled) {
            startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_BT)
            return
        }
        escanear()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_PERM) return
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            iniciarConexao()
        } else {
            toast("Sem a permissão de Bluetooth o app não consegue encontrar o ESP32.")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_BT && adapter?.isEnabled == true) escanear()
    }

    private fun escanear() {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            toast("Ligue o Bluetooth e tente de novo.")
            return
        }
        val encontrados = LinkedHashMap<String, BluetoothDevice>()
        val nomes = ArrayList<String>()
        val lista = ArrayAdapter(this, android.R.layout.simple_list_item_1, nomes)

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device
                if (encontrados.containsKey(d.address)) return
                encontrados[d.address] = d
                val nome = result.scanRecord?.deviceName ?: d.name ?: "ServoJoy"
                nomes.add("$nome   (${d.address})")
                lista.notifyDataSetChanged()
            }

            override fun onScanFailed(errorCode: Int) {
                pararScan()
                toast("Falha ao procurar dispositivos (erro $errorCode).")
            }
        }
        scanCb = cb

        val dialogo = AlertDialog.Builder(this)
            .setTitle("Procurando… toque no ServoJoy")
            .setAdapter(lista) { _, i ->
                pararScan()
                conectar(encontrados.values.elementAt(i))
            }
            .setNegativeButton("Cancelar") { _, _ -> pararScan() }
            .setOnCancelListener { pararScan() }
            .show()

        val filtro = ScanFilter.Builder().setServiceUuid(ParcelUuid(SVC)).build()
        val cfg = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(listOf(filtro), cfg, cb)
        setEstado("Procurando…", conectado = false, emAndamento = true)

        main.postDelayed({
            if (scanCb === cb) {
                pararScan()
                if (encontrados.isEmpty()) {
                    dialogo.dismiss()
                    toast("ServoJoy não encontrado. Confira se o ESP32 está ligado e perto do celular.")
                } else {
                    dialogo.setTitle("Toque no ServoJoy")
                }
            }
        }, 10000)
    }

    private fun pararScan() {
        val cb = scanCb ?: return
        scanCb = null
        try {
            adapter?.bluetoothLeScanner?.stopScan(cb)
        } catch (e: Exception) {
            // Bluetooth pode ter sido desligado no meio da busca
        }
        if (gatt == null) setEstado("Desconectado", conectado = false)
    }

    private fun conectar(d: BluetoothDevice) {
        setEstado("Conectando…", conectado = false, emAndamento = true)
        pronto = false
        ocupado = false
        val g = d.connectGatt(this, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        gatt = g
        main.postDelayed({
            if (gatt === g && !pronto) {
                desconectar("Falha ao conectar")
                toast("Não foi possível conectar. Confira se o ESP32 está com o firmware v1.3.")
            }
        }, 12000)
    }

    private fun desconectar(msg: String = "Desconectado") {
        val g = gatt
        gatt = null
        chCmd = null
        pronto = false
        ocupado = false
        try {
            g?.disconnect()
            g?.close()
        } catch (e: Exception) {
            // ignora
        }
        if (::tvEstado.isInitialized) {
            setEstado(msg, conectado = false)
            tvFT.text = "Frente/Trás: --"
            tvED.text = "Esq/Dir: --"
        }
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g !== gatt) return
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)  // menor atraso
                main.post { setEstado("Preparando…", conectado = false, emAndamento = true) }
                main.postDelayed({ if (g === gatt) g.discoverServices() }, 300)
            } else {
                main.post {
                    if (g === gatt) desconectar(if (pronto) "Conexão perdida" else "Falha ao conectar")
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== gatt) return
            val s = g.getService(SVC)
            val cmd = s?.getCharacteristic(CMD)
            val sta = s?.getCharacteristic(STA)
            if (cmd == null || sta == null) {
                main.post {
                    toast("Este dispositivo não é o ServoJoy.")
                    desconectar()
                }
                return
            }
            chCmd = cmd
            g.setCharacteristicNotification(sta, true)
            val desc = sta.getDescriptor(CCCD) ?: return
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                ativarNotificacaoAntigo(g, desc)
            }
        }

        // Android 13 ou mais novo
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            c: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (c.uuid == STA) tratarStatus(value)
        }

        // Android 12 ou mais antigo
        @Deprecated("Usado só em Android 12 ou mais antigo")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= 33) return
            @Suppress("DEPRECATION")
            val v = c.value ?: return
            if (c.uuid == STA) tratarStatus(v)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            ocupado = false
            main.post { if (sujo && pronto && !ocupado) enviar() }
        }
    }

    private fun tratarStatus(v: ByteArray) {
        if (v.size < 7) return
        val ft = ((v[0].toInt() and 0xFF) or (v[1].toInt() shl 8)).toShort().toInt()
        val ed = ((v[2].toInt() and 0xFF) or (v[3].toInt() shl 8)).toShort().toInt()
        val nv = v[4].toInt()
        val na = v[5].toInt()
        main.post {
            if (gatt == null) return@post
            tvFT.text = "Frente/Trás: $ft°"
            tvED.text = "Esq/Dir: $ed°"
            if (!pronto) {
                // primeira resposta: adota os níveis atuais do ESP32
                if (nv in 1..3) vel = nv
                if (na in 1..3) amp = na
                atualizarSeg()
                pronto = true
                setEstado("Conectado", conectado = true)
                marcar()
            }
        }
    }

    // ===================== Envio =====================
    private fun marcar() {
        sujo = true
        if (pronto && !ocupado) enviar()
    }

    private val laco = object : Runnable {
        override fun run() {
            val agora = SystemClock.uptimeMillis()
            if (ocupado && agora - ocupadoDesde > 100) ocupado = false
            // envia mudanças na hora e um "estou vivo" a cada 200 ms
            if (pronto && !ocupado && (sujo || agora - ultimoEnvio > 200)) enviar()
            main.postDelayed(this, 20)
        }
    }

    private fun enviar() {
        val g = gatt ?: return
        val c = chCmd ?: return
        val pkt = byteArrayOf(
            jx.toByte(), jy.toByte(), (if (bloq) 1 else 0).toByte(), vel.toByte(), amp.toByte()
        )
        sujo = false
        ultimoEnvio = SystemClock.uptimeMillis()
        ocupadoDesde = ultimoEnvio
        ocupado = true
        val ok = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, pkt, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) ==
                BluetoothStatusCodes.SUCCESS
        } else {
            enviarAntigo(g, c, pkt)
        }
        if (!ok) {
            ocupado = false
            sujo = true
        }
    }

    @Suppress("DEPRECATION")
    private fun ativarNotificacaoAntigo(g: BluetoothGatt, desc: BluetoothGattDescriptor) {
        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        g.writeDescriptor(desc)
    }

    @Suppress("DEPRECATION")
    private fun enviarAntigo(g: BluetoothGatt, c: BluetoothGattCharacteristic, pkt: ByteArray): Boolean {
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        c.value = pkt
        return g.writeCharacteristic(c)
    }
}
