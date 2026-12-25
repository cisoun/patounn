package app.patounn

import android.Manifest
import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
import android.os.CancellationSignal
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.location.LocationManagerCompat
import coil.compose.AsyncImage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Locale

data class Chat(val photo: String, val lieu: String, val date: Long, val nom: String = "")

private fun dossier(c: Context) = File(c.filesDir, "photos").apply { mkdirs() }
private fun index(c: Context) = android.util.AtomicFile(File(c.filesDir, "chats.json"))

fun charger(c: Context): List<Chat> {
    if (!index(c).baseFile.exists()) return emptyList()
    val a = JSONArray(String(index(c).readFully()))
    return List(a.length()) { i ->
        a.getJSONObject(i).let {
            Chat(it.getString("photo"), it.getString("lieu"), it.getLong("date"),
                it.optString("nom", "").trim())
        }
    }.sortedByDescending { it.date }
}

fun sauver(c: Context, chats: List<Chat>) {
    val a = JSONArray()
    chats.forEach {
        a.put(JSONObject().put("photo", it.photo).put("lieu", it.lieu)
            .put("date", it.date).put("nom", it.nom))
    }
    val f = index(c)
    val flux = f.startWrite()
    try {
        flux.write(a.toString().toByteArray())
        f.finishWrite(flux)
    } catch (e: Exception) {
        f.failWrite(flux)
        throw e
    }
}

fun formater(date: Long): String = DateFormat.format("dd.MM.yyyy HH:mm", date).toString()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val couleurs = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFFFFA45C))
            else lightColorScheme(primary = Color(0xFFB4530F))
            MaterialTheme(colorScheme = couleurs) { Surface(Modifier.fillMaxSize()) { App() } }
        }
    }
}

@Composable
fun App() {
    val contexte = LocalContext.current
    var chats by remember { mutableStateOf(charger(contexte)) }
    var ajout by rememberSaveable { mutableStateOf(false) }
    var photoEdition by rememberSaveable { mutableStateOf<String?>(null) }
    val chatInitial = chats.find { it.photo == photoEdition }
    if (ajout || photoEdition != null) {
        Ajout(chatInitial = chatInitial, onFermer = {
            ajout = false
            photoEdition = null
        }) { chat ->
            chats = if (chatInitial == null) {
                (chats + chat).sortedByDescending { it.date }
            } else {
                chats.map { if (it.photo == chatInitial.photo) chat else it }
                    .sortedByDescending { it.date }
            }
            sauver(contexte, chats)
            if (chatInitial != null && chatInitial.photo != chat.photo) {
                File(dossier(contexte), chatInitial.photo).delete()
            }
            ajout = false
            photoEdition = null
        }
    } else Grille(chats, onAjouter = { ajout = true }, onModifier = { photoEdition = it.photo })
}

@Composable
fun Grille(chats: List<Chat>, onAjouter: () -> Unit, onModifier: (Chat) -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
        Text("Patounn", style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 12.dp))
        if (chats.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Text("Aucun chat pour l’instant. Ajoutez le premier !")
        } else LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp), modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(chats, key = { it.photo }) { chat ->
                Column(Modifier.clickable { onModifier(chat) }) {
                    AsyncImage(File(dossier(LocalContext.current), chat.photo),
                        chat.nom.ifBlank { "Chat vu : ${chat.lieu}" },
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)),
                        contentScale = ContentScale.Crop)
                    if (chat.nom.isNotBlank()) Text(chat.nom, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium)
                    Text(chat.lieu, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(formater(chat.date), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Button(onAjouter, Modifier.fillMaxWidth().padding(vertical = 12.dp).height(56.dp)) {
            Text("Ajouter un chat")
        }
    }
}

@SuppressLint("MissingPermission")
private fun localiser(c: Context, resultat: (String?) -> Unit) {
    val lm = c.getSystemService(LocationManager::class.java)
    val precise = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val source = when {
        lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
        precise && lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
        else -> return resultat(null)
    }
    LocationManagerCompat.getCurrentLocation(lm, source, null as CancellationSignal?,
        ContextCompat.getMainExecutor(c)) { p ->
        resultat(p?.let { String.format(Locale.US, "%.5f, %.5f", it.latitude, it.longitude) })
    }
}

@Composable
fun Ajout(chatInitial: Chat? = null, onFermer: () -> Unit, onSauver: (Chat) -> Unit) {
    val c = LocalContext.current
    val photoInitiale = chatInitial?.photo.orEmpty()
    var photo by rememberSaveable(photoInitiale) { mutableStateOf(photoInitiale) }
    var essai by rememberSaveable { mutableStateOf("") }
    var nom by rememberSaveable(photoInitiale) { mutableStateOf(chatInitial?.nom.orEmpty()) }
    var lieu by rememberSaveable(photoInitiale) { mutableStateOf(chatInitial?.lieu.orEmpty()) }
    var date by rememberSaveable(photoInitiale) {
        mutableLongStateOf(chatInitial?.date ?: System.currentTimeMillis())
    }

    fun effacer(nom: String) {
        if (nom.isNotEmpty() && nom != photoInitiale) File(dossier(c), nom).delete()
    }
    fun annuler() { effacer(photo); onFermer() }
    fun message(t: String) = Toast.makeText(c, t, Toast.LENGTH_LONG).show()
    BackHandler { annuler() }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) { effacer(photo); photo = essai } else effacer(essai)
    }
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { reponses ->
        if (reponses.values.any { it }) localiser(c) {
            if (it != null) lieu = it else message("Position introuvable. Saisissez le lieu à la main.")
        } else message("Localisation refusée. Saisissez le lieu à la main.")
    }

    fun choisirDate() {
        val cal = Calendar.getInstance().apply { timeInMillis = date }
        DatePickerDialog(c, { _, a, m, j ->
            cal.set(a, m, j); date = cal.timeInMillis
        }, cal[Calendar.YEAR], cal[Calendar.MONTH], cal[Calendar.DAY_OF_MONTH]).show()
    }
    fun choisirHeure() {
        val cal = Calendar.getInstance().apply { timeInMillis = date }
        TimePickerDialog(c, { _, h, min ->
            cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, min); date = cal.timeInMillis
        }, cal[Calendar.HOUR_OF_DAY], cal[Calendar.MINUTE], true).show()
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (chatInitial == null) "Nouveau chat" else "Modifier le chat",
            style = MaterialTheme.typography.headlineMedium)
        if (photo.isNotEmpty()) AsyncImage(File(dossier(c), photo), "Photo du chat",
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)),
            contentScale = ContentScale.Crop)
        OutlinedButton({
            essai = "chat_${System.currentTimeMillis()}.jpg"
            val uri = FileProvider.getUriForFile(c, "app.patounn.files", File(dossier(c), essai))
            try { camera.launch(uri) } catch (e: android.content.ActivityNotFoundException) {
                message("Aucune application photo disponible.")
            }
        }, Modifier.fillMaxWidth()) { Text(if (photo.isEmpty()) "Prendre une photo" else "Reprendre la photo") }
        OutlinedTextField(nom, { nom = it }, Modifier.fillMaxWidth(),
            label = { Text("Nom (facultatif)") })
        OutlinedTextField(lieu, { lieu = it }, Modifier.fillMaxWidth(),
            label = { Text("Lieu (adresse ou coordonnées)") })
        TextButton({
            permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION))
        }) { Text("Utiliser ma position") }
        Text("Vu le ${formater(date)}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ choisirDate() }) { Text("Changer la date") }
            OutlinedButton({ choisirHeure() }) { Text("Changer l’heure") }
        }
        Button({ onSauver(Chat(photo, lieu.trim(), date, nom.trim())) }, Modifier.fillMaxWidth(),
            enabled = photo.isNotEmpty() && lieu.isNotBlank()) {
            Text(if (chatInitial == null) "Enregistrer le chat" else "Enregistrer les modifications")
        }
        TextButton({ annuler() }, Modifier.fillMaxWidth()) { Text("Annuler") }
    }
}
