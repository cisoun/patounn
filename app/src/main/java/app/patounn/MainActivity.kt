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

data class Cat(val photo: String, val location: String, val date: Long, val name: String = "")

private fun photosDirectory(context: Context) = File(context.filesDir, "photos").apply { mkdirs() }
private fun index(context: Context) = android.util.AtomicFile(File(context.filesDir, "cats.json"))
private fun legacyIndex(context: Context) = File(context.filesDir, "chats.json")

fun loadCats(context: Context): List<Cat> {
    val file = index(context)
    val source = if (file.baseFile.exists()) file else
        android.util.AtomicFile(legacyIndex(context))
    if (!source.baseFile.exists()) return emptyList()
    val array = JSONArray(String(source.readFully()))
    return List(array.length()) { i ->
        array.getJSONObject(i).let {
            Cat(
                it.optString("photo", ""),
                it.optString("location", it.optString("lieu", "")).trim(),
                it.optLong("date", 0L),
                it.optString("name", it.optString("nom", "")).trim()
            )
        }
    }.sortedByDescending { it.date }
}

fun saveCats(context: Context, cats: List<Cat>) {
    val array = JSONArray()
    cats.forEach {
        array.put(JSONObject().put("photo", it.photo).put("location", it.location)
            .put("date", it.date).put("name", it.name))
    }
    val file = index(context)
    val stream = file.startWrite()
    try {
        stream.write(array.toString().toByteArray())
        file.finishWrite(stream)
    } catch (e: Exception) {
        file.failWrite(stream)
        throw e
    }
}

fun formatDate(date: Long): String = DateFormat.format("dd.MM.yyyy HH:mm", date).toString()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFFFFA45C))
            else lightColorScheme(primary = Color(0xFFB4530F))
            MaterialTheme(colorScheme = colors) { Surface(Modifier.fillMaxSize()) { App() } }
        }
    }
}

@Composable
fun App() {
    val context = LocalContext.current
    var cats by remember { mutableStateOf(loadCats(context)) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val originalCat = cats.find { it.photo == editingPhoto }
    if (adding || editingPhoto != null) {
        AddCat(originalCat = originalCat, onClose = {
            adding = false
            editingPhoto = null
        }, onSave = { cat ->
            cats = if (originalCat == null) {
                (cats + cat).sortedByDescending { it.date }
            } else {
                cats.map { if (it.photo == originalCat.photo) cat else it }
                    .sortedByDescending { it.date }
            }
            saveCats(context, cats)
            if (originalCat != null && originalCat.photo != cat.photo) {
                File(photosDirectory(context), originalCat.photo).delete()
            }
            adding = false
            editingPhoto = null
        }, onRemove = { cat ->
            cats = cats.filter { it.photo != cat.photo }
            saveCats(context, cats)
            File(photosDirectory(context), cat.photo).delete()
            editingPhoto = null
        })
    } else Grid(cats, onAdd = { adding = true }, onEdit = { editingPhoto = it.photo })
}

@Composable
fun Grid(cats: List<Cat>, onAdd: () -> Unit, onEdit: (Cat) -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
        Text("Patounn", style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 12.dp))
        if (cats.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Text("Aucun chat pour l’instant. Ajoutez le premier !")
        } else LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp), modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(cats, key = { it.photo }) { cat ->
                Column(Modifier.clickable { onEdit(cat) }) {
                    AsyncImage(File(photosDirectory(LocalContext.current), cat.photo),
                        cat.name.ifBlank { "Chat rencontré" },
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)),
                        contentScale = ContentScale.Crop)
                    if (cat.name.isNotBlank()) Text(cat.name, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium)
                    if (cat.location.isNotBlank()) Text(cat.location, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    Text(formatDate(cat.date), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Button(onAdd, Modifier.fillMaxWidth().padding(vertical = 12.dp).height(56.dp)) {
            Text("Ajouter un chat")
        }
    }
}

@SuppressLint("MissingPermission")
private fun localize(context: Context, result: (String?) -> Unit) {
    val locationManager = context.getSystemService(LocationManager::class.java)
    val hasFineLocation = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val provider = when {
        locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ->
            LocationManager.NETWORK_PROVIDER
        hasFineLocation && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
            LocationManager.GPS_PROVIDER
        else -> return result(null)
    }
    LocationManagerCompat.getCurrentLocation(locationManager, provider, null as CancellationSignal?,
        ContextCompat.getMainExecutor(context)) { location ->
        result(location?.let {
            String.format(Locale.US, "%.5f, %.5f", it.latitude, it.longitude)
        })
    }
}

@Composable
fun AddCat(
    originalCat: Cat? = null,
    onClose: () -> Unit,
    onSave: (Cat) -> Unit,
    onRemove: (Cat) -> Unit = {}
) {
    val context = LocalContext.current
    val initialPhoto = originalCat?.photo.orEmpty()
    var photo by rememberSaveable(initialPhoto) { mutableStateOf(initialPhoto) }
    var attemptedPhoto by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable(initialPhoto) { mutableStateOf(originalCat?.name.orEmpty()) }
    var location by rememberSaveable(initialPhoto) { mutableStateOf(originalCat?.location.orEmpty()) }
    var date by rememberSaveable(initialPhoto) {
        mutableLongStateOf(originalCat?.date ?: System.currentTimeMillis())
    }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }

    fun deletePhoto(filename: String) {
        if (filename.isNotEmpty() && filename != initialPhoto) {
            File(photosDirectory(context), filename).delete()
        }
    }
    fun cancel() { deletePhoto(photo); onClose() }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    BackHandler { cancel() }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) { deletePhoto(photo); photo = attemptedPhoto } else deletePhoto(attemptedPhoto)
    }
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { responses ->
        if (responses.values.any { it }) localize(context) {
            if (it != null) location = it
            else message("Position introuvable. Saisissez le lieu à la main.")
        } else message("Localisation refusée. Saisissez le lieu à la main.")
    }

    fun chooseDate() {
        val calendar = Calendar.getInstance().apply { timeInMillis = date }
        DatePickerDialog(context, { _, year, month, day ->
            calendar.set(year, month, day); date = calendar.timeInMillis
        }, calendar[Calendar.YEAR], calendar[Calendar.MONTH], calendar[Calendar.DAY_OF_MONTH]).show()
    }
    fun chooseTime() {
        val calendar = Calendar.getInstance().apply { timeInMillis = date }
        TimePickerDialog(context, { _, hour, minute ->
            calendar.set(Calendar.HOUR_OF_DAY, hour)
            calendar.set(Calendar.MINUTE, minute)
            date = calendar.timeInMillis
        }, calendar[Calendar.HOUR_OF_DAY], calendar[Calendar.MINUTE], true).show()
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (originalCat == null) "Nouveau chat" else "Modifier le chat",
            style = MaterialTheme.typography.headlineMedium)
        if (photo.isNotEmpty()) AsyncImage(File(photosDirectory(context), photo), "Photo du chat",
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)),
            contentScale = ContentScale.Crop)
        OutlinedButton({
            attemptedPhoto = "cat_${System.currentTimeMillis()}.jpg"
            val uri = FileProvider.getUriForFile(context, "app.patounn.files",
                File(photosDirectory(context), attemptedPhoto))
            try { camera.launch(uri) } catch (e: android.content.ActivityNotFoundException) {
                message("Aucune application photo disponible.")
            }
        }, Modifier.fillMaxWidth()) {
            Text(if (photo.isEmpty()) "Prendre une photo" else "Reprendre la photo")
        }
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(),
            label = { Text("Nom (facultatif)") })
        OutlinedTextField(location, { location = it }, Modifier.fillMaxWidth(),
            label = { Text("Lieu (facultatif)") })
        TextButton({
            permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION))
        }) { Text("Utiliser ma position") }
        Text("Vu le ${formatDate(date)}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ chooseDate() }) { Text("Changer la date") }
            OutlinedButton({ chooseTime() }) { Text("Changer l’heure") }
        }
        Button({ onSave(Cat(photo, location.trim(), date, name.trim())) }, Modifier.fillMaxWidth(),
            enabled = photo.isNotEmpty()) {
            Text(if (originalCat == null) "Enregistrer le chat" else "Enregistrer les modifications")
        }
        if (originalCat != null) {
            TextButton({ confirmRemove = true }, Modifier.fillMaxWidth()) {
                Text("Supprimer le chat", color = MaterialTheme.colorScheme.error)
            }
        }
        TextButton({ cancel() }, Modifier.fillMaxWidth()) { Text("Annuler") }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Supprimer ce chat ?") },
            text = { Text("Cette action supprimera aussi sa photo.") },
            confirmButton = {
                TextButton({
                    confirmRemove = false
                    deletePhoto(photo)
                    onRemove(originalCat!!)
                }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton({ confirmRemove = false }) { Text("Annuler") }
            }
        )
    }
}
