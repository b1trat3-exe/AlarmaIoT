package com.example.alarmaiot

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Conexión Bluetooth serial (SPP) con el ESP32 "AlarmaIoT".
 *
 * - Se conecta sola al dispositivo emparejado.
 * - Si se pierde la conexión, reintenta automáticamente cada 3 segundos.
 * - Interpreta las líneas que manda el ESP32:
 *     ST:<armada>:<sirena>:<luz>:<umbral>   estado periódico
 *     EVT:LASER_CORTADO:<ms>                se cortó el haz
 *     ACK:<comando>                         confirmación de un comando
 *     CAL:<base>:<umbral>                   calibración
 * - Envía comandos terminados en salto de línea: ARM, DISARM, TEST, RESET, STATUS.
 */
class AlarmaBluetooth(context: Context) {

    companion object {
        const val NOMBRE_DISPOSITIVO = "AlarmaIoT"
        val UUID_SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val ESPERA_REINTENTO_MS = 3000L
    }

    // ----- Estado visible para la interfaz -----
    var estado by mutableStateOf("Desconectado")
        private set
    var conectado by mutableStateOf(false)
        private set
    var luz by mutableIntStateOf(0)
        private set
    var umbral by mutableIntStateOf(0)
        private set
    var armadaHw by mutableStateOf(false)
        private set
    var sirenaHw by mutableStateOf(false)
        private set
    var ultimoMensaje by mutableStateOf("")
        private set
    var reintentos by mutableIntStateOf(0)
        private set

    // ----- Avisos hacia el resto de la app -----
    var onEvento: ((String) -> Unit)? = null
    var onLectura: ((Int, Int, Boolean, Boolean) -> Unit)? = null

    private val adaptador: BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter
    private val principal = Handler(Looper.getMainLooper())
    private val envio = Executors.newSingleThreadExecutor()

    @Volatile
    private var activo = false

    @Volatile
    private var socket: BluetoothSocket? = null
    private var hilo: Thread? = null

    fun iniciar() {
        if (activo) return
        activo = true
        val h = Thread { bucle() }
        h.isDaemon = true
        h.start()
        hilo = h
    }

    fun detener() {
        activo = false
        cerrarSocket()
        hilo?.interrupt()
        hilo = null
        publicar {
            conectado = false
            estado = "Desconectado"
        }
    }

    /** Manda un comando al ESP32. Devuelve false si no hay conexión. */
    fun enviar(comando: String): Boolean {
        val s = socket
        if (s == null || !conectado) {
            ultimoMensaje = "Sin conexión con la alarma"
            return false
        }
        envio.execute {
            try {
                s.outputStream.write((comando + "\n").toByteArray())
                s.outputStream.flush()
            } catch (e: IOException) {
                publicar { ultimoMensaje = "Error al enviar $comando" }
            }
        }
        return true
    }

    // ----- Hilo de conexión con reconexión automática -----
    @SuppressLint("MissingPermission")
    private fun bucle() {
        while (activo) {
            try {
                val bt = adaptador
                if (bt == null || !bt.isEnabled) {
                    publicar { estado = "Bluetooth apagado" }
                } else {
                    val dispositivo = bt.bondedDevices.firstOrNull { it.name == NOMBRE_DISPOSITIVO }
                    if (dispositivo == null) {
                        publicar { estado = "Empareja $NOMBRE_DISPOSITIVO en los ajustes de Bluetooth" }
                    } else {
                        publicar { estado = "Conectando..." }
                        conectarYLeer(dispositivo)
                    }
                }
            } catch (e: InterruptedException) {
                return
            } catch (e: Exception) {
                // Cualquier fallo de conexión: se cierra y se reintenta
                cerrarSocket()
            }

            if (activo) {
                publicar {
                    conectado = false
                    if (estado != "Bluetooth apagado" && !estado.startsWith("Empareja")) {
                        estado = "Reconectando..."
                    }
                    reintentos += 1
                }
                try {
                    Thread.sleep(ESPERA_REINTENTO_MS)
                } catch (e: InterruptedException) {
                    return
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun conectarYLeer(dispositivo: BluetoothDevice) {
        val s = dispositivo.createRfcommSocketToServiceRecord(UUID_SPP)
        socket = s
        s.connect()
        publicar {
            conectado = true
            estado = "Conectado a $NOMBRE_DISPOSITIVO"
        }
        val lector = s.inputStream.bufferedReader()
        while (activo) {
            val linea = lector.readLine() ?: break
            procesar(linea.trim())
        }
        cerrarSocket()
    }

    private fun procesar(linea: String) {
        if (linea.isEmpty()) return
        val p = linea.split(":")
        when (p[0]) {
            "ST" -> {
                if (p.size >= 5) {
                    val armada = p[1] == "1"
                    val sirena = p[2] == "1"
                    val l = p[3].toIntOrNull() ?: 0
                    val u = p[4].toIntOrNull() ?: 0
                    publicar {
                        armadaHw = armada
                        sirenaHw = sirena
                        luz = l
                        umbral = u
                        onLectura?.invoke(l, u, armada, sirena)
                    }
                }
            }
            "EVT" -> {
                if (p.size >= 2 && p[1] == "LASER_CORTADO") {
                    publicar {
                        ultimoMensaje = "¡Láser cortado!"
                        onEvento?.invoke("Láser cortado")
                    }
                }
            }
            "ACK" -> {
                val cmd = if (p.size >= 2) p[1] else ""
                publicar { ultimoMensaje = "La alarma confirmó: $cmd" }
            }
            "CAL" -> {
                publicar { ultimoMensaje = "Sensor calibrado" }
            }
            "ERR" -> {
                publicar { ultimoMensaje = "La alarma no entendió el comando" }
            }
        }
    }

    private fun cerrarSocket() {
        try {
            socket?.close()
        } catch (e: IOException) {
            // nada que hacer
        }
        socket = null
    }

    private fun publicar(accion: () -> Unit) {
        principal.post { accion() }
    }
}
