package com.example.contactswidget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

object AppPrefs {
    private const val PREFS_NAME = "contacts_strip_prefs"
    private const val KEY_ALIGN_RIGHT = "align_right"
    private const val KEY_LAST_GROUP_ID = "last_group_id"

    fun isAlignedRight(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ALIGN_RIGHT, true)
    }

    fun setAlignedRight(context: Context, alignRight: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ALIGN_RIGHT, alignRight)
            .apply()
    }

    fun getLastGroupId(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_GROUP_ID, null)
    }

    fun setLastGroupId(context: Context, groupId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_GROUP_ID, groupId)
            .apply()
    }
}
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                SettingsScreen(onClose = { finish() })
            }
        }
    }
}

// Извлекаем имя, выбранный номер и все остальные номера контакта (если есть)
private fun extractPhoneContactFromUri(context: Context, phoneUri: Uri): Pair<String, List<String>>? {
    return try {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        var name = ""
        var pickedNumber = ""
        var contactId: String? = null

        context.contentResolver.query(phoneUri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                contactId = if (idIdx >= 0) cursor.getString(idIdx) else null
                name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "" else ""
                pickedNumber = if (numIdx >= 0) cursor.getString(numIdx) ?: "" else ""
            }
        }

        if (name.isBlank() || pickedNumber.isBlank()) return null

        val allNumbers = linkedSetOf(pickedNumber.trim())

        // Пробуем дочитать остальные номера этого же контакта
        if (contactId != null) {
            try {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                    arrayOf(contactId),
                    null
                )?.use { allCursor ->
                    val nIdx = allCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (allCursor.moveToNext()) {
                        val num = if (nIdx >= 0) allCursor.getString(nIdx)?.trim() ?: "" else ""
                        if (num.isNotBlank()) {
                            // Не добавляем дубль, если последние 10 цифр совпадают
                            val digits = num.filter { it.isDigit() }.takeLast(10)
                            val alreadyExists = allNumbers.any { it.filter { d -> d.isDigit() }.takeLast(10) == digits }
                            if (!alreadyExists) allNumbers.add(num)
                        }
                    }
                }
            } catch (_: SecurityException) {
                // Если система запретила чтение общей таблицы, оставляем выбранный номер
            }
        }

        Pair(name, allNumbers.toList())
    } catch (e: Exception) {
        null
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var alignRight by remember { mutableStateOf(AppPrefs.isAlignedRight(context)) }
    var groups by remember { mutableStateOf(ContactsRepository.loadGroups(context)) }

    var showAddGroupDialog by remember { mutableStateOf(false) }
    var newGroupTitle by remember { mutableStateOf("") }

    var editingGroup by remember { mutableStateOf<ContactGroup?>(null) }
    var editedGroupTitle by remember { mutableStateOf("") }

    var targetGroupIdForContact by remember { mutableStateOf<String?>(null) }
    var editingContactId by remember { mutableStateOf<String?>(null) }
    var pendingContactName by remember { mutableStateOf("") }
    var pendingContactPhones by remember { mutableStateOf(listOf("")) }
    var pendingSelectedPhoneIndex by remember { mutableIntStateOf(0) }
    var selectedChannels by remember { mutableStateOf(setOf(MessengerChannel.TELEGRAM)) }
    var showContactDialog by remember { mutableStateOf(false) }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null && targetGroupIdForContact != null) {
            val extracted = extractPhoneContactFromUri(context, uri)
            if (extracted != null) {
                editingContactId = null
                pendingContactName = extracted.first
                pendingContactPhones = extracted.second
                pendingSelectedPhoneIndex = 0
                selectedChannels = setOf(MessengerChannel.TELEGRAM)
                showContactDialog = true
            } else {
                Toast.makeText(context, "Не удалось прочитать номер контакта", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun updateAndSave(updated: List<ContactGroup>) {
        groups = updated
        ContactsRepository.saveGroups(context, updated)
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
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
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
                                        editingGroup = group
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
                                        updateAndSave(mutable)
                                    }
                                },
                                enabled = index > 0
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Вверх")
                            }

                            IconButton(
                                onClick = {
                                    if (index < groups.lastIndex) {
                                        val mutable = groups.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index + 1, item)
                                        updateAndSave(mutable)
                                    }
                                },
                                enabled = index < groups.lastIndex
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Вниз")
                            }

                            IconButton(
                                onClick = {
                                    updateAndSave(groups.filterNot { it.id == group.id })
                                }
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Удалить группу",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        group.contacts.forEach { contact ->
                            SettingsContactRow(
                                contact = contact,
                                onSelectPhone = { newIdx ->
                                    ContactsRepository.updateActivePhone(context, group.id, contact.id, newIdx)
                                    groups = ContactsRepository.loadGroups(context)
                                },
                                onEditClick = {
                                    targetGroupIdForContact = group.id
                                    editingContactId = contact.id
                                    pendingContactName = contact.name
                                    pendingContactPhones = contact.phones
                                    pendingSelectedPhoneIndex = contact.selectedPhoneIndex
                                    selectedChannels = contact.channels.toSet()
                                    showContactDialog = true
                                },
                                onDeleteClick = {
                                    val updatedGroups = groups.map { g ->
                                        if (g.id == group.id) {
                                            g.copy(contacts = g.contacts.filterNot { it.id == contact.id })
                                        } else g
                                    }
                                    updateAndSave(updatedGroups)
                                }
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                targetGroupIdForContact = group.id
                                val pickIntent = Intent(
                                    Intent.ACTION_PICK,
                                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                                    )
                                    contactPickerLauncher.launch(pickIntent)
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
                                updateAndSave(groups + newGroup)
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

        if (editingGroup != null) {
            AlertDialog(
                onDismissRequest = { editingGroup = null },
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
                            val target = editingGroup
                            if (target != null && editedGroupTitle.isNotBlank()) {
                                val updated = groups.map { g ->
                                    if (g.id == target.id) g.copy(title = editedGroupTitle.trim()) else g
                                }
                                updateAndSave(updated)
                            }
                            editingGroup = null
                        }
                    ) { Text("Сохранить") }
                },
                dismissButton = {
                    TextButton(onClick = { editingGroup = null }) { Text("Отмена") }
                }
            )
        }

        if (showContactDialog) {
            val isEditing = editingContactId != null
            AlertDialog(
                onDismissRequest = { showContactDialog = false },
                title = { Text(if (isEditing) "Редактировать контакт" else "Настройка контакта") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = pendingContactName,
                            onValueChange = { pendingContactName = it },
                            label = { Text("Короткое имя на плашке") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("Номера телефонов:", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

                        pendingContactPhones.forEachIndexed { idx, phoneValue ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                RadioButton(
                                    selected = idx == pendingSelectedPhoneIndex,
                                    onClick = { pendingSelectedPhoneIndex = idx }
                                )
                                OutlinedTextField(
                                    value = phoneValue,
                                    onValueChange = { newText ->
                                        pendingContactPhones = pendingContactPhones.toMutableList().also { it[idx] = newText }
                                    },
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
                                        }
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Удалить номер", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        TextButton(
                            onClick = { pendingContactPhones = pendingContactPhones + "" }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Добавить ещё номер")
                        }

                        Text("Мессенджеры:", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        MessengerChannel.entries.forEach { channel ->
                            val isChecked = selectedChannels.contains(channel)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedChannels = if (checked) selectedChannels + channel else selectedChannels - channel
                                    }
                                )
                                Text("${channel.label} (${channel.shortCode})")
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val groupId = targetGroupIdForContact
                            val cleanPhones = pendingContactPhones.map { it.trim() }.filter { it.isNotBlank() }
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
                                                        selectedPhoneIndex = safeIndex,
                                                        channels = selectedChannels.toList()
                                                    )
                                                } else c
                                            }
                                        )
                                    } else {
                                        val newContact = ContactItem(
                                            id = UUID.randomUUID().toString(),
                                            name = pendingContactName.trim(),
                                            phones = cleanPhones,
                                            selectedPhoneIndex = safeIndex,
                                            channels = selectedChannels.toList()
                                        )
                                        g.copy(contacts = g.contacts + newContact)
                                    }
                                }
                                updateAndSave(updated)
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
} // <--- 1. ЭТОЙ СКОБКОЙ ЗАКРЫВАЕМ SettingsScreen ПЕРЕД SettingsContactRow

@Composable
private fun SettingsContactRow(
    contact: ContactItem,
        onSelectPhone: (Int) -> Unit,
        onEditClick: () -> Unit,
        onDeleteClick: () -> Unit
    ) {
        var phoneMenuExpanded by remember { mutableStateOf(false) }
        val hasMultiplePhones = contact.phones.size > 1

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEditClick)
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = contact.name, fontWeight = FontWeight.Medium, fontSize = 15.sp)

                Row(verticalAlignment = Alignment.CenterVertically) {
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
                                text = contact.activePhone,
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
                                contact.phones.forEachIndexed { idx, phone ->
                                    val isCurrent = idx == contact.selectedPhoneIndex
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = phone,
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

                    val channelsText = if (contact.channels.isEmpty()) {
                        "Только звонок"
                    } else {
                        "Звонок + " + contact.channels.joinToString(", ") { it.shortCode }
                    }
                    Text(
                        text = " • $channelsText",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(onClick = onDeleteClick) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Удалить контакт",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
} // <--- 2. ЭТО ЗАКРЫВАЕТ SettingsContactRow (конец файла)
