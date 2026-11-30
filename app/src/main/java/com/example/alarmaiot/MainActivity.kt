package com.example.alarmaiot

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.alarmaiot.ui.theme.AlarmaIoTTheme
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Un evento enviado por un sensor y guardado en Firebase
data class Evento(val tipo: String, val dispositivo: String, val ts: Long)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Almacenamiento temporal: si no hay internet, Firebase guarda las escrituras
        // en el teléfono y las sincroniza solas cuando vuelve la conexión.
        try {
            FirebaseDatabase.getInstance().setPersistenceEnabled(true)
        } catch (e: Exception) {
            // ya estaba activado
        }

        setContent {
            AlarmaIoTTheme {
                AlarmaApp()
            }
        }
    }
}

// En Android 12 o superior hay que pedir el permiso BLUETOOTH_CONNECT
fun tienePermisoBluetooth(contexto: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(
            contexto,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
}

// ---------- RAÍZ: decide entre login y app principal ----------
@Composable
fun AlarmaApp() {
    val auth = remember { FirebaseAuth.getInstance() }
    // Si ya había una sesión iniciada, Firebase la recuerda
    var correoActual by remember { mutableStateOf(auth.currentUser?.email) }

    val correo = correoActual
    if (correo == null) {
        LoginScreen(auth = auth, onLoginOk = { correoActual = it })
    } else {
        PrincipalScreen(
            correo = correo,
            onCerrarSesion = {
                auth.signOut()
                correoActual = null
            }
        )
    }
}

// ---------- LOGIN Y REGISTRO CON FIREBASE AUTHENTICATION ----------
@Composable
fun LoginScreen(auth: FirebaseAuth, onLoginOk: (String) -> Unit) {
    var correo by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var cargando by remember { mutableStateOf(false) }
    var modoRegistro by remember { mutableStateOf(false) }

    Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Alarma IoT", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text(if (modoRegistro) "Crea tu cuenta" else "Inicia sesión para continuar")
            Spacer(Modifier.height(24.dp))

            OutlinedTextField(
                value = correo,
                onValueChange = { correo = it },
                label = { Text("Correo") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = clave,
                onValueChange = { clave = it },
                label = { Text("Contraseña") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            if (error.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(error, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(24.dp))
            Button(
                enabled = !cargando,
                onClick = {
                    if (correo.isBlank() || clave.isBlank()) {
                        error = "Completa el correo y la contraseña"
                    } else if (modoRegistro && clave.length < 6) {
                        error = "La contraseña debe tener al menos 6 caracteres"
                    } else {
                        cargando = true
                        error = ""
                        val tarea = if (modoRegistro) {
                            auth.createUserWithEmailAndPassword(correo.trim(), clave)
                        } else {
                            auth.signInWithEmailAndPassword(correo.trim(), clave)
                        }
                        tarea.addOnCompleteListener { resultado ->
                            cargando = false
                            if (resultado.isSuccessful) {
                                onLoginOk(auth.currentUser?.email ?: correo.trim())
                            } else {
                                error = if (modoRegistro) {
                                    "No se pudo crear la cuenta. Revisa el correo o si ya existe."
                                } else {
                                    "No se pudo ingresar. Revisa tus datos y la conexión."
                                }
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (cargando) "Espera..."
                    else if (modoRegistro) "Crear cuenta"
                    else "Ingresar"
                )
            }

            Spacer(Modifier.height(8.dp))
            TextButton(onClick = {
                modoRegistro = !modoRegistro
                error = ""
            }) {
                Text(
                    if (modoRegistro) "¿Ya tienes cuenta? Inicia sesión"
                    else "¿No tienes cuenta? Regístrate"
                )
            }
        }
    }
}

// ---------- PANTALLA PRINCIPAL: 4 destinos + Bluetooth + datos en tiempo real ----------
@Composable
fun PrincipalScreen(correo: String, onCerrarSesion: () -> Unit) {
    val db = remember { FirebaseDatabase.getInstance() }
    val contexto = LocalContext.current
    val uid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    val bt = remember { AlarmaBluetooth(contexto.applicationContext) }

    var armada by remember { mutableStateOf(false) }
    var eventos by remember { mutableStateOf(listOf<Evento>()) }
    var pestana by remember { mutableIntStateOf(0) }
    var enLinea by remember { mutableStateOf(true) }

    // Permiso de Bluetooth: se pide al entrar y luego se inicia la conexión
    var permisoBt by remember { mutableStateOf(tienePermisoBluetooth(contexto)) }
    val pedirPermiso = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido -> permisoBt = concedido }

    LaunchedEffect(permisoBt) {
        if (permisoBt) {
            bt.iniciar()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            pedirPermiso.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }
    DisposableEffect(Unit) {
        onDispose { bt.detener() }
    }

    // Escucha en tiempo real: estado de la alarma, eventos y conexión con Firebase
    DisposableEffect(Unit) {
        val armadaRef = db.getReference("estado/armada")
        val eventosQuery = db.getReference("eventos").limitToLast(50)
        val conexionRef = db.getReference(".info/connected")

        val armadaListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                armada = snapshot.getValue(Boolean::class.java) ?: false
            }

            override fun onCancelled(error: DatabaseError) {}
        }

        val eventosListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                eventos = snapshot.children.mapNotNull { hijo ->
                    val tipo = hijo.child("tipo").getValue(String::class.java)
                    val dispositivo =
                        hijo.child("dispositivo").getValue(String::class.java) ?: "?"
                    val ts = hijo.child("ts").getValue(Long::class.java) ?: 0L
                    if (tipo == null) null else Evento(tipo, dispositivo, ts)
                }.sortedByDescending { it.ts }
            }

            override fun onCancelled(error: DatabaseError) {}
        }

        val conexionListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                enLinea = snapshot.getValue(Boolean::class.java) ?: false
            }

            override fun onCancelled(error: DatabaseError) {}
        }

        armadaRef.addValueEventListener(armadaListener)
        eventosQuery.addValueEventListener(eventosListener)
        conexionRef.addValueEventListener(conexionListener)

        onDispose {
            armadaRef.removeEventListener(armadaListener)
            eventosQuery.removeEventListener(eventosListener)
            conexionRef.removeEventListener(conexionListener)
        }
    }

    // Guarda un evento en la base de datos
    val registrar: (String, String) -> Unit = { tipo, origen ->
        val dato = mapOf(
            "tipo" to tipo,
            "dispositivo" to origen,
            "usuario" to correo,
            "ts" to System.currentTimeMillis()
        )
        db.getReference("eventos").push().setValue(dato)
    }
    val enviarEvento: (String) -> Unit = { tipo -> registrar(tipo, Build.MODEL) }

    // Arma o desarma: se guarda en Firebase y se manda el comando al ESP32 por Bluetooth
    val cambiarArmada: (Boolean) -> Unit = { valor ->
        db.getReference("estado/armada").setValue(valor)
        bt.enviar(if (valor) "ARM" else "DISARM")
    }

    // Lo que llega del ESP32 se sube a Firebase en tiempo real
    SideEffect {
        bt.onEvento = { tipo -> registrar(tipo, "ESP32 AlarmaIoT") }
        bt.onLectura = { luz, umbral, armadaHw, sirena ->
            val dato = mapOf(
                "luz" to luz,
                "umbral" to umbral,
                "armada" to armadaHw,
                "sirena" to sirena,
                "usuario" to correo,
                "ts" to System.currentTimeMillis()
            )
            db.getReference("sensores/actual").setValue(dato)
            db.getReference("sensores/lecturas").push().setValue(dato)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = pestana == 0,
                    onClick = { pestana = 0 },
                    icon = { Text("🎛") },
                    label = { Text("Activador") }
                )
                NavigationBarItem(
                    selected = pestana == 1,
                    onClick = { pestana = 1 },
                    icon = { Text("📋") },
                    label = { Text("Monitoreo") }
                )
                NavigationBarItem(
                    selected = pestana == 2,
                    onClick = { pestana = 2 },
                    icon = { Text("📍") },
                    label = { Text("Zonas") }
                )
                NavigationBarItem(
                    selected = pestana == 3,
                    onClick = { pestana = 3 },
                    icon = { Text("🔒") },
                    label = { Text("Cuenta") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (pestana) {
                0 -> ActivadorScreen(bt, armada, cambiarArmada, enviarEvento)
                1 -> MonitoreoScreen(bt, armada, eventos, enLinea)
                2 -> ZonasScreen(uid)
                else -> CuentaScreen(correo, onCerrarSesion)
            }
        }
    }
}

// ---------- ACTIVADOR: arma/desarma la alarma real y prueba la sirena ----------
@Composable
fun ActivadorScreen(
    bt: AlarmaBluetooth,
    armada: Boolean,
    onArmadaChange: (Boolean) -> Unit,
    onSensor: (String) -> Unit
) {
    var mensaje by remember { mutableStateOf("") }

    val simular: (String) -> Unit = { tipo ->
        if (armada) {
            onSensor(tipo)
            mensaje = "Evento enviado: $tipo"
        } else {
            mensaje = "Primero arma la alarma"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Activador", style = MaterialTheme.typography.headlineMedium)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Conexión con la alarma (Bluetooth)", style = MaterialTheme.typography.titleMedium)
                Text(bt.estado)
                if (bt.ultimoMensaje.isNotEmpty()) {
                    Text(bt.ultimoMensaje, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (armada) "Alarma ARMADA" else "Alarma DESARMADA",
                    style = MaterialTheme.typography.titleMedium
                )
                Switch(checked = armada, onCheckedChange = onArmadaChange)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                enabled = bt.conectado,
                onClick = { bt.enviar("TEST") },
                modifier = Modifier.weight(1f)
            ) { Text("Probar sirena") }

            OutlinedButton(
                enabled = bt.conectado,
                onClick = { bt.enviar("RESET") },
                modifier = Modifier.weight(1f)
            ) { Text("Silenciar") }
        }

        Text("Simular sensores (solo pruebas)", style = MaterialTheme.typography.titleMedium)

        Button(
            onClick = { simular("Puerta abierta") },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Puerta abierta") }

        Button(
            onClick = { simular("Movimiento detectado") },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Movimiento detectado") }

        if (mensaje.isNotEmpty()) {
            Text(mensaje, color = MaterialTheme.colorScheme.primary)
        }
    }
}

// ---------- MONITOREO: datos reales del sensor y eventos en tiempo real ----------
@Composable
fun MonitoreoScreen(
    bt: AlarmaBluetooth,
    armada: Boolean,
    eventos: List<Evento>,
    enLinea: Boolean
) {
    val formato = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Text("Monitoreo", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Bluetooth: ${bt.estado}")
                Text("Luz del sensor: ${bt.luz}  (umbral ${bt.umbral})")
                Text(
                    "Alarma (ESP32): " + if (bt.armadaHw) "ARMADA" else "desarmada",
                    fontWeight = FontWeight.Bold
                )
                Text("Sirena: " + if (bt.sirenaHw) "SONANDO" else "apagada")
                Text(
                    "Firebase: " + if (enLinea) "en línea"
                    else "sin conexión (los datos quedan en cola local)"
                )
                Text("Intentos de reconexión: ${bt.reintentos}")
                Text(
                    if (armada) "Estado compartido: ARMADA" else "Estado compartido: DESARMADA",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        if (eventos.isEmpty()) {
            Text("Sin eventos todavía")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(eventos) { evento ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "ALERTA: ${evento.tipo}",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${formato.format(Date(evento.ts))} - desde ${evento.dispositivo}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------- CUENTA Y SEGURIDAD ----------
@Composable
fun CuentaScreen(correo: String, onCerrarSesion: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Cuenta", style = MaterialTheme.typography.headlineMedium)
        Text("Sesión iniciada como:")
        Text(correo, fontWeight = FontWeight.Bold)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Medidas de seguridad", style = MaterialTheme.typography.titleMedium)
                Text("• Las contraseñas las gestiona Firebase Authentication; la app no las guarda.")
                Text("• La comunicación con Firebase va cifrada (HTTPS/TLS).")
                Text("• Reglas de la base de datos: solo usuarios autenticados pueden leer y escribir; cada usuario solo ve sus zonas.")
                Text("• El Bluetooth solo se conecta a un dispositivo previamente emparejado.")
                Text("• Permiso de Bluetooth solicitado en tiempo de ejecución.")
                Text("• La sirena funciona aunque el teléfono se desconecte (plan de contingencia).")
                Text("• Si se pierde internet, los datos quedan en cola local y se sincronizan al volver.")
            }
        }

        OutlinedButton(
            onClick = onCerrarSesion,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Cerrar sesión") }
    }
}
