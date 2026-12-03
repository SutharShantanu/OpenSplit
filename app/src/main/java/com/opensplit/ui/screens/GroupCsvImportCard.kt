package com.opensplit.ui.screens

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.opensplit.data.importing.GroupCsv
import com.opensplit.data.importing.GroupCsvImporter
import com.opensplit.di.AppContainer
import com.opensplit.ui.components.LocalSnackbarController
import com.opensplit.ui.components.SettingsGroupCard
import com.opensplit.ui.theme.OpenSplitIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ImportPreview(val csv: GroupCsv, val digest: String, val name: String)

@Composable
internal fun GroupCsvImportCard(container: AppContainer, onImported: (String) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarController.current
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            error = null
            try {
                preview = withContext(Dispatchers.IO) {
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }?.substringBeforeLast('.') ?: "Imported group"
                    val text = requireNotNull(resolver.openInputStream(uri)) { "Cannot read the selected file." }.bufferedReader(Charsets.UTF_8).use { reader ->
                        val buffer = CharArray(8192)
                        buildString {
                            while (true) {
                                val count = reader.read(buffer)
                                if (count < 0) break
                                require(length + count <= 2_000_000) { "Choose a CSV under 2 million characters." }
                                append(buffer, 0, count)
                            }
                        }
                    }
                    ImportPreview(GroupCsv.parse(text), GroupCsvImporter.fingerprint(text), name)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.localizedMessage ?: "Could not read CSV." }
            finally { busy = false }
        }
    }
    SettingsGroupCard(title = "Import a group", icon = OpenSplitIcons.Upload) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Create a group from a CSV with a balance column for each member. Expenses and payments keep their original dates.")
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) { Text("Choose CSV file") }
            if (busy && preview == null) LinearProgressIndicator()
            if (preview == null) error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    preview?.let { file ->
        var name by remember(file) { mutableStateOf(file.name) }
        var self by remember(file) { mutableIntStateOf(-1) }
        val emails = remember(file) { mutableStateMapOf<Int, String>() }
        val payments = remember(file) { file.csv.rows.count { it.payment } }
        val balances = remember(file) {
            file.csv.members.indices.map { index -> file.csv.rows.sumOf { it.net[index] } }
        }
        AlertDialog(
            onDismissRequest = { if (!busy) preview = null },
            title = { Text("Import group") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${file.csv.members.size} members · ${file.csv.rows.size - payments} expenses · $payments payments · ${file.csv.currency}")
                    OutlinedTextField(name, { name = it }, label = { Text("Group name") }, singleLine = true, enabled = !busy)
                    Text("Select your name. For each other member, enter their OpenSplit account email to share this group, or leave it blank to keep them as a named guest.")
                    file.csv.members.forEachIndexed { index, member ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            RadioButton(self == index, onClick = { self = index }, enabled = !busy)
                            Column {
                                Text(member)
                                val balance = balances[index]
                                val summary = when (balance.signum()) {
                                    1 -> "Is owed ${file.csv.currency} ${balance.toPlainString()}"
                                    -1 -> "Owes ${file.csv.currency} ${balance.abs().toPlainString()}"
                                    else -> "Settled up"
                                }
                                Text(summary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (index != self) OutlinedTextField(emails[index].orEmpty(), { emails[index] = it },
                            label = { Text("Account email (optional)") }, singleLine = true, enabled = !busy)
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (busy) LinearProgressIndicator()
                }
            },
            dismissButton = { TextButton(onClick = { preview = null; error = null }, enabled = !busy) { Text("Cancel") } },
            confirmButton = {
                Button(enabled = !busy && self >= 0 && name.isNotBlank(), onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val owner = requireNotNull(container.authRepository.currentUserId) { "Sign in to import a group." }
                            val id = GroupCsvImporter(container.firestore).import(file.csv, file.digest, owner, name, self, emails.toMap())
                            preview = null
                            snackbar.showMessage("Group ready")
                            onImported(id)
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = e.localizedMessage ?: "Import interrupted. Select this file again to resume." }
                        finally { busy = false }
                    }
                }) { Text("Import group") }
            }
        )
    }
}
