package com.example.alarmaiot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

// Una zona protegida (por ejemplo "Puerta principal") guardada en Firebase
data class Zona(val id: String, val nombre: String, val ubicacion: String)

// ---------- CRUD DE ZONAS: crear, ver, editar y eliminar ----------
@Composable
fun ZonasScreen(uid: String) {
    // Cada usuario ve solo sus propias zonas: zonas/<uid>/...
    val ref = remember(uid) {
        FirebaseDatabase.getInstance().getReference("zonas").child(uid)
    }
    var zonas by remember { mutableStateOf(listOf<Zona>()) }
    var nombre by remember { mutableStateOf("") }
    var ubicacion by remember { mutableStateOf("") }
    var editando by remember { mutableStateOf<Zona?>(null) }
    var mensaje by remember { mutableStateOf("") }

    // READ: escucha en tiempo real
    DisposableEffect(ref) {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                zonas = snapshot.children.mapNotNull { hijo ->
                    val n = hijo.child("nombre").getValue(String::class.java)
                    val u = hijo.child("ubicacion").getValue(String::class.java) ?: ""
                    val k = hijo.key
                    if (n == null || k == null) null else Zona(k, n, u)
                }.sortedBy { it.nombre.lowercase() }
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        ref.addValueEventListener(listener)
        onDispose { ref.removeEventListener(listener) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Text("Zonas protegidas", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text("Crea, edita y elimina las zonas que vigila tu alarma.")
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = nombre,
            onValueChange = { nombre = it },
            label = { Text("Nombre (ej: Puerta principal)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = ubicacion,
            onValueChange = { ubicacion = it },
            label = { Text("Ubicación (ej: Entrada)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        // CREATE
        Button(
            onClick = {
                if (nombre.isBlank()) {
                    mensaje = "Escribe un nombre para la zona"
                } else {
                    val dato = mapOf(
                        "nombre" to nombre.trim(),
                        "ubicacion" to ubicacion.trim(),
                        "ts" to System.currentTimeMillis()
                    )
                    ref.push().setValue(dato)
                    nombre = ""
                    ubicacion = ""
                    mensaje = "Zona creada"
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Agregar zona") }

        if (mensaje.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(mensaje, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(Modifier.height(12.dp))

        if (zonas.isEmpty()) {
            Text("Aún no tienes zonas")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(zonas) { zona ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(zona.nombre, fontWeight = FontWeight.Bold)
                            Text(
                                if (zona.ubicacion.isEmpty()) "Sin ubicación" else zona.ubicacion,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(Modifier.height(8.dp))
                            Row {
                                // UPDATE (abre el diálogo)
                                OutlinedButton(onClick = { editando = zona }) { Text("Editar") }
                                Spacer(Modifier.width(8.dp))
                                // DELETE
                                OutlinedButton(onClick = {
                                    ref.child(zona.id).removeValue()
                                    mensaje = "Zona eliminada"
                                }) { Text("Eliminar") }
                            }
                        }
                    }
                }
            }
        }
    }

    val enEdicion = editando
    if (enEdicion != null) {
        EditarZonaDialog(
            zona = enEdicion,
            onCancelar = { editando = null },
            onGuardar = { n, u ->
                ref.child(enEdicion.id).updateChildren(
                    mapOf("nombre" to n, "ubicacion" to u)
                )
                editando = null
                mensaje = "Zona actualizada"
            }
        )
    }
}

@Composable
fun EditarZonaDialog(
    zona: Zona,
    onCancelar: () -> Unit,
    onGuardar: (String, String) -> Unit
) {
    var n by remember { mutableStateOf(zona.nombre) }
    var u by remember { mutableStateOf(zona.ubicacion) }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Editar zona") },
        text = {
            Column {
                OutlinedTextField(
                    value = n,
                    onValueChange = { n = it },
                    label = { Text("Nombre") },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = u,
                    onValueChange = { u = it },
                    label = { Text("Ubicación") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (n.isNotBlank()) onGuardar(n.trim(), u.trim())
            }) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onCancelar) { Text("Cancelar") }
        }
    )
}
