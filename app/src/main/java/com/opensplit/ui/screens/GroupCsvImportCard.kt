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
import com.opensplit.data.importing.GroupCsvDestination
import com.opensplit.data.importing.GroupCsvImporter
import com.opensplit.di.AppContainer
import com.opensplit.domain.model.Group
import com.opensplit.ui.components.InlineBusy
import com.opensplit.ui.components.LocalSnackbarController
import com.opensplit.ui.components.SettingsGroupCard
import com.opensplit.ui.theme.OpenSplitIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ImportPreview(val csv: GroupCsv, val digest: String, val name: String)
private data class ImportMemberOption(val uid: String, val name: String, val email: String = "")

private const val CURRENT_USER_CHOICE = "__csv_import_current_user__"
private const val GUEST_MEMBER_CHOICE = "__csv_import_guest__"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupCsvImportCard(container: AppContainer, onImported: (String) -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarController.current
    val ownerId = container.authRepository.currentUserId.orEmpty()
    val groupsFlow = remember(ownerId) {
        if (ownerId.isBlank()) flowOf(emptyList()) else container.groupRepository.getGroupsForUser(ownerId)
    }
    val groups by groupsFlow.collectAsState(initial = emptyList())
    var knownMembers by remember(ownerId) { mutableStateOf<List<ImportMemberOption>>(emptyList()) }
    var loadingMembers by remember(ownerId) { mutableStateOf(true) }
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    var readingFile by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(ownerId, groups) {
        loadingMembers = true
        val memberIds = (groups.flatMap { it.memberIds } + ownerId).filter(String::isNotBlank).distinct()
        knownMembers = coroutineScope {
            memberIds.map { uid ->
                async(Dispatchers.IO) {
                    val user = container.userRepository.getUser(uid)
                    ImportMemberOption(
                        uid,
                        user?.displayName?.ifBlank { null } ?: "Member (${uid.takeLast(6)})",
                        user?.email.orEmpty()
                    )
                }
            }.awaitAll()
        }
        loadingMembers = false
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            readingFile = true
            error = null
            try {
                preview = withContext(Dispatchers.IO) {
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }?.substringBeforeLast('.') ?: "Imported group"
                    val text = requireNotNull(resolver.openInputStream(uri)) { "Cannot read the selected file." }
                        .bufferedReader(Charsets.UTF_8).use { reader ->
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.localizedMessage ?: "Could not read CSV."
            } finally {
                readingFile = false
            }
        }
    }

    SettingsGroupCard(title = "Import a group", icon = OpenSplitIcons.Upload) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Import a CSV as a new group or add its transaction history to an existing group.")
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !readingFile && !importing) {
                Text("Choose CSV file")
            }
            if (readingFile) {
                InlineBusy("Reading CSV…")
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
            if (preview == null) error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }

    preview?.let { file ->
        var groupName by remember(file) { mutableStateOf(file.name) }
        var importAsNewGroup by remember(file) { mutableStateOf(true) }
        var selectedGroupId by remember(file) { mutableStateOf("") }
        val assignments = remember(file) { mutableStateMapOf<Int, String>() }
        val payments = remember(file) { file.csv.rows.count { it.payment } }
        val balances = remember(file) {
            file.csv.members.indices.map { index -> file.csv.rows.sumOf { it.net[index] } }
        }
        val availableGroups = remember(groups, file) {
            groups.filter { !it.isDirect && it.currency.equals(file.csv.currency, ignoreCase = true) }
        }
        val selectedGroup = availableGroups.firstOrNull { it.id == selectedGroupId }

        LaunchedEffect(availableGroups) {
            if (availableGroups.none { it.id == selectedGroupId }) {
                selectedGroupId = availableGroups.firstOrNull()?.id.orEmpty()
                assignments.clear()
            }
        }

        AlertDialog(
            onDismissRequest = { if (!importing) preview = null },
            title = { Text("Import group") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("${file.csv.members.size} members · ${file.csv.rows.size - payments} expenses · $payments payments · ${file.csv.currency}")
                    if (importing) {
                        InlineBusy("Importing ${file.csv.rows.size} transactions…")
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = importAsNewGroup,
                            onClick = {
                                if (!importAsNewGroup) assignments.clear()
                                importAsNewGroup = true
                            },
                            label = { Text("New group") },
                            enabled = !importing
                        )
                        FilterChip(
                            selected = !importAsNewGroup,
                            onClick = {
                                if (importAsNewGroup) assignments.clear()
                                importAsNewGroup = false
                            },
                            label = { Text("Existing group") },
                            enabled = !importing
                        )
                    }

                    if (importAsNewGroup) {
                        OutlinedTextField(
                            value = groupName,
                            onValueChange = { groupName = it },
                            label = { Text("New group name") },
                            singleLine = true,
                            enabled = !importing
                        )
                        Text(
                            "Choose who each CSV name belongs to. Select “You” once; choose a known member or keep someone as a named guest. Guests are not OpenSplit accounts.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        var groupMenuExpanded by remember(file) { mutableStateOf(false) }
                        ExposedDropdownMenuBox(
                            expanded = groupMenuExpanded,
                            onExpandedChange = { groupMenuExpanded = it && !importing }
                        ) {
                            OutlinedTextField(
                                value = selectedGroup?.name.orEmpty(),
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Add history to") },
                                placeholder = { Text("Choose an existing group") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = groupMenuExpanded) },
                                modifier = Modifier.fillMaxWidth()
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                                enabled = !importing && availableGroups.isNotEmpty()
                            )
                            ExposedDropdownMenu(
                                expanded = groupMenuExpanded,
                                onDismissRequest = { groupMenuExpanded = false }
                            ) {
                                availableGroups.forEach { group ->
                                    DropdownMenuItem(
                                        text = { Text(group.name) },
                                        onClick = {
                                            selectedGroupId = group.id
                                            assignments.clear()
                                            groupMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        if (availableGroups.isEmpty()) {
                            Text(
                                "No existing ${file.csv.currency} groups are available.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            Text(
                                "Only existing members can be selected. Importing will not add members to this group.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    if (loadingMembers) {
                        InlineBusy("Loading available members…")
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    }
                    file.csv.members.forEachIndexed { index, member ->
                        val balance = balances[index]
                        val balanceText = when (balance.signum()) {
                            1 -> "Is owed ${file.csv.currency} ${balance.toPlainString()}"
                            -1 -> "Owes ${file.csv.currency} ${balance.abs().toPlainString()}"
                            else -> "Settled up"
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(member, style = MaterialTheme.typography.titleSmall)
                            Text(balanceText, style = MaterialTheme.typography.bodySmall)
                            MemberMappingDropdown(
                                index = index,
                                importAsNewGroup = importAsNewGroup,
                                selectedGroup = selectedGroup,
                                currentUserId = ownerId,
                                knownMembers = knownMembers,
                                selectedValue = assignments[index],
                                assignments = assignments,
                                enabled = !importing && !loadingMembers &&
                                    (importAsNewGroup || selectedGroup != null)
                            )
                        }
                    }

                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            dismissButton = {
                TextButton(onClick = { preview = null; error = null }, enabled = !importing) { Text("Cancel") }
            },
            confirmButton = {
                val completeMapping = file.csv.members.indices.all { assignments[it] != null }
                val hasYou = assignments.values.count { it == CURRENT_USER_CHOICE } == 1
                val hasUniqueAccounts = assignments.values
                    .filter { it != GUEST_MEMBER_CHOICE }
                    .distinct().size == assignments.values.count { it != GUEST_MEMBER_CHOICE }
                val canImport = !importing && !loadingMembers && ownerId.isNotBlank() &&
                    completeMapping && hasUniqueAccounts &&
                    (if (importAsNewGroup) groupName.isNotBlank() && hasYou else selectedGroup != null)
                Button(enabled = canImport, onClick = {
                    if (importing) return@Button
                    importing = true
                    error = null
                    scope.launch {
                        try {
                            val resolved = file.csv.members.indices.map { index ->
                                when (val choice = assignments[index]) {
                                    CURRENT_USER_CHOICE -> ownerId
                                    GUEST_MEMBER_CHOICE -> null
                                    else -> choice
                                }
                            }
                            val destination = if (importAsNewGroup) {
                                GroupCsvDestination.NewGroup(groupName)
                            } else {
                                GroupCsvDestination.ExistingGroup(requireNotNull(selectedGroup).id)
                            }
                            val id = GroupCsvImporter(container.firestore)
                                .import(file.csv, file.digest, ownerId, destination, resolved)
                            preview = null
                            snackbar.showMessage(if (importAsNewGroup) "Group ready" else "History imported")
                            onImported(id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.localizedMessage ?: "Import interrupted. Select this file again to resume."
                        } finally {
                            importing = false
                        }
                    }
                }) { Text(if (importAsNewGroup) "Create group" else "Import history") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemberMappingDropdown(
    index: Int,
    importAsNewGroup: Boolean,
    selectedGroup: Group?,
    currentUserId: String,
    knownMembers: List<ImportMemberOption>,
    selectedValue: String?,
    assignments: MutableMap<Int, String>,
    enabled: Boolean
) {
    var expanded by remember(index, importAsNewGroup, selectedGroup?.id) { mutableStateOf(false) }
    val options = if (importAsNewGroup) {
        buildList {
            add(ImportMemberOption(CURRENT_USER_CHOICE, "You", knownMembers.firstOrNull { it.uid == currentUserId }?.email.orEmpty()))
            addAll(knownMembers.filterNot { it.uid == currentUserId })
            add(ImportMemberOption(GUEST_MEMBER_CHOICE, "Keep as named guest"))
        }
    } else {
        selectedGroup?.memberIds.orEmpty().map { uid ->
            val name = knownMembers.firstOrNull { it.uid == uid }?.name ?: "Unknown member"
            val member = knownMembers.firstOrNull { it.uid == uid }
            ImportMemberOption(uid, if (uid == currentUserId) "$name (you)" else name, member?.email.orEmpty())
        }
    }
    val selectedOption = options.firstOrNull { it.uid == selectedValue }
    val currentLabel = selectedOption?.let { option ->
        if (option.email.isBlank()) option.name else "${option.name} · ${option.email}"
    }.orEmpty()
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it && enabled }
    ) {
        OutlinedTextField(
            value = currentLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text("Match to an OpenSplit member") },
            placeholder = { Text("Choose a member") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            enabled = enabled
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                val duplicate = option.uid != GUEST_MEMBER_CHOICE &&
                    assignments.any { (otherIndex, value) -> otherIndex != index && value == option.uid }
                DropdownMenuItem(
                    text = { Text(if (option.email.isBlank()) option.name else "${option.name} · ${option.email}") },
                    enabled = enabled && !duplicate,
                    onClick = {
                        assignments[index] = option.uid
                        expanded = false
                    }
                )
            }
        }
    }
}
