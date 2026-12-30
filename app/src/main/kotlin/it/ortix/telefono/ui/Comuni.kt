package it.ortix.telefono.ui

import android.app.Activity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.fossify.commons.compose.theme.AppThemeSurface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Schermata(titolo: String, activity: Activity, contenuto: LazyListScope.() -> Unit) = AppThemeSurface {
    Scaffold(topBar = {
        TopAppBar(title = { Text(titolo) }, navigationIcon = {
            IconButton(onClick = { activity.finish() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") }
        })
    }) { bordi ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bordi.calculateBottomPadding() + 24.dp, top = bordi.calculateTopPadding()), content = contenuto)
    }
}

fun LazyListScope.titolo(testo: String) = item {
    Text(testo, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

fun LazyListScope.testo(testo: String) = item {
    Text(testo, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
}

fun LazyListScope.avviso(testo: String, azioni: @Composable RowScope.() -> Unit = {}) = item {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
        Column(Modifier.padding(16.dp)) { Text(testo); Row(content = azioni) }
    }
}

@Composable
fun Riga(titolo: String, sotto: String = "", tocca: (() -> Unit)? = null, destra: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().then(if (tocca != null) Modifier.clickable(onClick = tocca) else Modifier).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titolo, style = MaterialTheme.typography.bodyLarge)
            if (sotto.isNotBlank()) Text(sotto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        destra()
    }
}

/** Una scelta fra poche voci, in una finestra. */
@Composable
fun <T> Scelta(titolo: String, voci: List<Pair<T, String>>, attuale: T?, chiudi: () -> Unit, scelto: (T) -> Unit) = AlertDialog(
    onDismissRequest = chiudi, title = { Text(titolo) }, confirmButton = { TextButton(onClick = chiudi) { Text("Annulla") } },
    text = {
        Column {
            voci.forEach { (v, nome) ->
                Row(Modifier.fillMaxWidth().clickable { scelto(v); chiudi() }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = v == attuale, onClick = null); Text(nome, Modifier.padding(start = 12.dp))
                }
            }
        }
    })

@Composable
fun Conferma(titolo: String, testo: String, si: String, chiudi: () -> Unit, fai: () -> Unit) = AlertDialog(
    onDismissRequest = chiudi, title = { Text(titolo) }, text = { Text(testo, Modifier.verticalScroll(rememberScrollState())) },
    confirmButton = { TextButton(onClick = { fai(); chiudi() }) { Text(si) } }, dismissButton = { TextButton(onClick = chiudi) { Text("Annulla") } })

fun quando(ms: Long): String = java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.ITALY).format(java.util.Date(ms))
