package com.example.contactswidget

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.UUID

object AppPrefs {
    private const val PREFS_NAME = "contacts_strip_prefs"
    private const val KEY_ALIGN_RIGHT = "align_right"
    private const val KEY_LAST_GROUP_ID = "last_group_id"

    private var cachedAlignRight: Boolean? = null
    private var cachedLastGroupId: String? = null
    private var prefsLoaded = false
    private var isDirty = false

    private fun ensureLoaded(context: Context) {
        if (prefsLoaded) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        cachedAlignRight = prefs.getBoolean(KEY_ALIGN_RIGHT, true)
        cachedLastGroupId = prefs.getString(KEY_LAST_GROUP_ID, null)
        prefsLoaded = true
    }

    fun isAlignedRight(context: Context): Boolean {
        ensureLoaded(context)
        return cachedAlignRight ?: true
    }

    fun setAlignedRight(context: Context, alignRight: Boolean) {
        ensureLoaded(context)
        if (cachedAlignRight != alignRight) {
            cachedAlignRight = alignRight
            isDirty = true
        }
    }

    fun getLastGroupId(context: Context): String? {
        ensureLoaded(context)
        return cachedLastGroupId
    }

    fun setLastGroupId(context: Context, groupId: String) {
        ensureLoaded(context)
        if (cachedLastGroupId != groupId) {
            cachedLastGroupId = groupId
            isDirty = true
        }
    }

    fun flushToDisk(context: Context) {
        if (!isDirty) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ALIGN_RIGHT, cachedAlignRight ?: true)
            .putString(KEY_LAST_GROUP_ID, cachedLastGroupId)
            .apply()
        isDirty = false
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val isDark = isSystemInDarkTheme()
            val colorScheme = if (isDark) {
                darkColorScheme(
                    surface = Color(0xFF121212),
                    onSurface = Color.White,
                    surfaceVariant = Color(0xFF222222),
                    onSurfaceVariant = Color(0xFFE0E0E0)
                )
            } else {
                lightColorScheme()
            }
            MaterialTheme(colorScheme = colorScheme) {
                SettingsScreen(onClose = { finish() })
            }
        }
    }

    override fun onStop() {
        super.onStop()
        ContactsRepository.flushToDisk(this)
        AppPrefs.flushToDisk(this)
    }
}

private fun extractAllPhonesFromContactUri(context: Context, contactUri: Uri): Pair<String, List<PhoneEntry>>? {
    return try {
        var contactId: String? = null
        var name = ""

        context.contentResolver.query(
            contactUri,
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                contactId = if (idIdx >= 0) cursor.getString(idIdx) else null
                name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "" else ""
            }
        }

        if (contactId == null || name.isBlank()) return null

        val entries = mutableListOf<PhoneEntry>()
        val seenDigits = mutableSetOf<String>()

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL
            ),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId),
            null
        )?.use { allCursor ->
            val nIdx = allCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val tIdx = allCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
            val lIdx = allCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)

            while (allCursor.moveToNext()) {
                val num = if (nIdx >= 0) allCursor.getString(nIdx)?.trim() ?: "" else ""
                if (num.isNotBlank()) {
                    val digits = num.filter { it.isDigit() }.takeLast(10)
                    val alreadyExists = digits.isNotEmpty() && seenDigits.contains(digits)
                    if (!alreadyExists) {
                        if (digits.isNotEmpty()) seenDigits.add(digits)
                        val type = if (tIdx >= 0) allCursor.getInt(tIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                        val customLabel = if (lIdx >= 0) allCursor.getString(lIdx) else null
                        val label = when (type) {
                            ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> "Моб."
                            ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "Раб."
                            ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "Дом."
                            ContactsContract.CommonDataKinds.Phone.TYPE_MAIN -> "Осн."
                            ContactsContract.CommonDataKinds.Phone.TYPE_CUSTOM -> customLabel.orEmpty()
                            else -> ""
                        }
                        entries.add(PhoneEntry(number = num, label = label))
                    }
                }
            }
        }

        if (entries.isEmpty()) return null
        Pair(name, entries)
    } catch (_: Exception) {
        null
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var alignRight by rememberSaveable { mutableStateOf(AppPrefs.isAlignedRight(context)) }
    var groups by remember { mutableStateOf(ContactsRepository.getGroups(context)) }

    var showAddGroupDialog by rememberSaveable { mutableStateOf(false) }
    var newGroupTitle by rememberSaveable { mutableStateOf("") }

    var editingGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    var editedGroupTitle by rememberSaveable { mutableStateOf("") }

    var targetGroupIdForContact by rememberSaveable { mutableStateOf<String?>(null) }
    var editingContactId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingContactName by rememberSaveable { mutableStateOf("") }
    var pendingContactPhones by rememberSaveable(
        stateSaver = listSaver(
            save = { list -> list.map { "${it.label}|${it.number}" } },
            restore = { saved ->
                saved.map { raw ->
                    val parts = raw.split("|", limit = 2)
                    PhoneEntry(
                        label = parts.getOrElse(0) { "" },
                        number = parts.getOrElse(1) { "" }
                    )
                }
            }
        )
    ) {
        mutableStateOf(listOf(PhoneEntry("", "")))
    }
    var pendingSelectedPhoneIndex by rememberSaveable { mutableIntStateOf(0) }
    var showContactDialog by rememberSaveable { mutableStateOf(false) }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri != null && targetGroupIdForContact != null) {
            val extracted = extractAllPhonesFromContactUri(context, uri)
            if (extracted != null) {
                editingContactId = null
                pendingContactName = extracted.first
                pendingContactPhones = extracted.second
                pendingSelectedPhoneIndex = 0
                showContactDialog = true
            } else {
                Toast.makeText(context, "У контакта нет номеров телефона", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactPickerLauncher.launch(null)
        } else {
            Toast.makeText(context, "Разрешите доступ к контактам, чтобы загрузить все номера", Toast.LENGTH_LONG).show()
        }
    }

    fun updateInMemory(updated: List<ContactGroup>) {
        groups = updated
        ContactsRepository.updateGroupsInMemory(updated)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Настройки полоски", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = onClose) {
                        Text("Готово", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    newGroupTitle = ""
                    showAddGroupDialog = true
                },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Новая группа") }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Расположение полоски", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(
                                text = if (alignRight) "У правого края экрана" else "У левого края экрана",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = alignRight,
                            onCheckedChange = { isRight ->
                                alignRight = isRight
                                AppPrefs.setAlignedRight(context, isRight)
                            }
                        )
                    }
                }
            }

            itemsIndexed(groups, key = { _, group -> group.id }) { index, group ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = group.title,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        editingGroupId = group.id
                                        editedGroupTitle = group.title
                                    }
                                    .padding(vertical = 4.dp)
                            )

                            IconButton(
                                onClick = {
                                    if (index > 0) {
                                        val mutable = groups.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index - 1, item)
                                        updateInMemory(mutable)
                                    }
                                },
                                enabled = index > 0
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Группу вверх")
                            }

                            IconButton(
                                onClick = {
                                    if (index < groups.lastIndex) {
                                        val mutable = groups.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index + 1, item)
                                        updateInMemory(mutable)
                                    }
                                },
                                enabled = index < groups.lastIndex
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Группу вниз")
                            }

                            IconButton(
                                onClick = {
                                    updateInMemory(groups.filterNot { it.id == group.id })
                                }
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Удалить группу",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        group.contacts.forEachIndexed { cIdx, contact ->
                            SettingsContactRow(
                                contact = contact,
                                canMoveUp = cIdx > 0,
                                canMoveDown = cIdx < group.contacts.lastIndex,
                                onMoveUp = {
                                    val mutableContacts = group.contacts.toMutableList()
                                    val moved = mutableContacts.removeAt(cIdx)
                                    mutableContacts.add(cIdx - 1, moved)
                                    updateInMemory(groups.map { g ->
                                        if (g.id == group.id) g.copy(contacts = mutableContacts) else g
                                    })
                                },
                                onMoveDown = {
                                    val mutableContacts = group.contacts.toMutableList()
                                    val moved = mutableContacts.removeAt(cIdx)
                                    mutableContacts.add(cIdx + 1, moved)
                                    updateInMemory(groups.map { g ->
                                        if (g.id == group.id) g.copy(contacts = mutableContacts) else g
                                    })
                                },
                                onSelectPhone = { newIdx ->
                                    groups = ContactsRepository.updateActivePhoneInMemory(group.id, contact.id, newIdx)
                                },
                                onEditClick = {
                                    targetGroupIdForContact = group.id
                                    editingContactId = contact.id
                                    pendingContactName = contact.name
                                    pendingContactPhones = contact.phones
                                    pendingSelectedPhoneIndex = contact.selectedPhoneIndex
                                    showContactDialog = true
                                },
                                onDeleteClick = {
                                    val updatedGroups = groups.map { g ->
                                        if (g.id == group.id) {
                                            g.copy(contacts = g.contacts.filterNot { it.id == contact.id })
                                        } else g
                                    }
                                    updateInMemory(updatedGroups)
                                }
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                targetGroupIdForContact = group.id
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_CONTACTS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    contactPickerLauncher.launch(null)
                                } else {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Добавить контакт из книги")
                        }
                    }
                }
            }
        }
        if (showAddGroupDialog) {
            AlertDialog(
                onDismissRequest = { showAddGroupDialog = false },
                title = { Text("Новая группа") },
                text = {
                    OutlinedTextField(
                        value = newGroupTitle,
                        onValueChange = { newGroupTitle = it },
                        label = { Text("Название (например: Цех, Семья)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (newGroupTitle.isNotBlank()) {
                                val newGroup = ContactGroup(
                                    id = UUID.randomUUID().toString(),
                                    title = newGroupTitle.trim(),
                                    contacts = emptyList()
                                )
                                updateInMemory(groups + newGroup)
                                showAddGroupDialog = false
                            }
                        }
                    ) { Text("Создать") }
                },
                dismissButton = {
                    TextButton(onClick = { showAddGroupDialog = false }) { Text("Отмена") }
                }
            )
        }

        if (editingGroupId != null) {
            AlertDialog(
                onDismissRequest = { editingGroupId = null },
                title = { Text("Переименовать группу") },
                text = {
                    OutlinedTextField(
                        value = editedGroupTitle,
                        onValueChange = { editedGroupTitle = it },
                        label = { Text("Новое название") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val targetId = editingGroupId
                            if (targetId != null && editedGroupTitle.isNotBlank()) {
                                val updated = groups.map { g ->
                                    if (g.id == targetId) g.copy(title = editedGroupTitle.trim()) else g
                                }
                                updateInMemory(updated)
                            }
                            editingGroupId = null
                        }
                    ) { Text("Сохранить") }
                },
                dismissButton = {
                    TextButton(onClick = { editingGroupId = null }) { Text("Отмена") }
                }
            )
        }
        if (showContactDialog) {
            val isEditing = editingContactId != null
            AlertDialog(
                onDismissRequest = { showContactDialog = false },
                title = { Text(if (isEditing) "Редактировать контакт" else "Настройка контакта") },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = pendingContactName,
                            onValueChange = { pendingContactName = it },
                            label = { Text("Имя на плашке") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            text = "Номера телефонов (выберите основной):",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )

                        pendingContactPhones.forEachIndexed { idx, entry ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    RadioButton(
                                        selected = idx == pendingSelectedPhoneIndex,
                                        onClick = { pendingSelectedPhoneIndex = idx },
                                        modifier = Modifier.size(32.dp)
                                    )
                                    OutlinedTextField(
                                        value = entry.label,
                                        onValueChange = { newLabel ->
                                            pendingContactPhones = pendingContactPhones.toMutableList().also {
                                                it[idx] = entry.copy(label = newLabel)
                                            }
                                        },
                                        label = { Text("Метка (Моб./Раб.)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (pendingContactPhones.size > 1) {
                                        IconButton(
                                            onClick = {
                                                val updatedList = pendingContactPhones.toMutableList().also { it.removeAt(idx) }
                                                pendingContactPhones = updatedList
                                                if (pendingSelectedPhoneIndex >= updatedList.size) {
                                                    pendingSelectedPhoneIndex = (updatedList.size - 1).coerceAtLeast(0)
                                                }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Удалить номер",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = entry.number,
                                    onValueChange = { newNum ->
                                        pendingContactPhones = pendingContactPhones.toMutableList().also {
                                            it[idx] = entry.copy(number = newNum)
                                        }
                                    },
                                    label = { Text("Номер телефона") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { pendingContactPhones = pendingContactPhones + PhoneEntry("", "") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Добавить ещё номер")
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val groupId = targetGroupIdForContact
                            val cleanPhones = pendingContactPhones
                                .map { it.copy(number = it.number.trim(), label = it.label.trim()) }
                                .filter { it.number.isNotBlank() }
                            if (groupId != null && pendingContactName.isNotBlank() && cleanPhones.isNotEmpty()) {
                                val safeIndex = pendingSelectedPhoneIndex.coerceIn(0, cleanPhones.lastIndex)
                                val updated = groups.map { g ->
                                    if (g.id != groupId) {
                                        g
                                    } else if (isEditing) {
                                        g.copy(
                                            contacts = g.contacts.map { c ->
                                                if (c.id == editingContactId) {
                                                    c.copy(
                                                        name = pendingContactName.trim(),
                                                        phones = cleanPhones,
                                                        selectedPhoneIndex = safeIndex
                                                    )
                                                } else c
                                            }
                                        )
                                    } else {
                                        val newContact = ContactItem(
                                            id = UUID.randomUUID().toString(),
                                            name = pendingContactName.trim(),
                                            phones = cleanPhones,
                                            selectedPhoneIndex = safeIndex
                                        )
                                        g.copy(contacts = g.contacts + newContact)
                                    }
                                }
                                updateInMemory(updated)
                            }
                            showContactDialog = false
                        }
                    ) { Text(if (isEditing) "Сохранить" else "Добавить") }
                },
                dismissButton = {
                    TextButton(onClick = { showContactDialog = false }) { Text("Отмена") }
                }
            )
        }
    }
}
@Composable
private fun SettingsContactRow(
    contact: ContactItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSelectPhone: (Int) -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var phoneMenuExpanded by remember { mutableStateOf(false) }
    val hasMultiplePhones = contact.phones.size > 1
    val activeEntry = contact.phones.getOrElse(contact.selectedPhoneIndex) { contact.phones.firstOrNull() }
    val formattedActive = activeEntry?.let { entry ->
        val numStr = formatPhoneNumber(entry.number)
        if (entry.label.isNotBlank()) "${entry.label} $numStr" else numStr
    }.orEmpty()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEditClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = contact.name, fontWeight = FontWeight.Medium, fontSize = 15.sp)

            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (hasMultiplePhones) {
                                Modifier.clickable { phoneMenuExpanded = true }
                            } else Modifier
                        )
                        .padding(vertical = 2.dp)
                ) {
                    Text(
                        text = formattedActive,
                        fontSize = 12.sp,
                        color = if (hasMultiplePhones) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (hasMultiplePhones) FontWeight.SemiBold else FontWeight.Normal
                    )
                    if (hasMultiplePhones) {
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Выбрать номер",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (hasMultiplePhones) {
                    DropdownMenu(
                        expanded = phoneMenuExpanded,
                        onDismissRequest = { phoneMenuExpanded = false }
                    ) {
                        contact.phones.forEachIndexed { idx, entry ->
                            val isCurrent = idx == contact.selectedPhoneIndex
                            val displayText = if (entry.label.isNotBlank()) {
                                "${entry.label} ${formatPhoneNumber(entry.number)}"
                            } else {
                                formatPhoneNumber(entry.number)
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = displayText,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    onSelectPhone(idx)
                                    phoneMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }

        IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Контакт вверх", modifier = Modifier.size(20.dp))
        }

        IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Контакт вниз", modifier = Modifier.size(20.dp))
        }

        IconButton(onClick = onDeleteClick, modifier = Modifier.size(34.dp)) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "Удалить контакт",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
