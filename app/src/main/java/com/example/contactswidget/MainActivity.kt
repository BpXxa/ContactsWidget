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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

object AppPrefs {
    private const val PREFS_NAME = "contacts_strip_prefs"
    private const val KEY_ALIGN_RIGHT = "align_right"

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

private fun extractPhoneContactFromUri(context: Context, phoneUri: Uri): Pair<String, String>? {
    return try {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        context.contentResolver.query(phoneUri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val name = if (nameIndex >= 0) cursor.getString(nameIndex) ?: "" else ""
                val phone = if (numberIndex >= 0) cursor.getString(numberIndex) ?: "" else ""
                if (name.isNotBlank() && phone.isNotBlank()) return Pair(name, phone)
            }
        }
        null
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
    var pendingContactPhone by remember { mutableStateOf("") }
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
                pendingContactPhone = extracted.second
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        targetGroupIdForContact = group.id
                                        editingContactId = contact.id
                                        pendingContactName = contact.name
                                        pendingContactPhone = contact.phone
                                        selectedChannels = contact.channels.toSet()
                                        showContactDialog = true
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = contact.name, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                                    val channelsText = if (contact.channels.isEmpty()) {
                                        "Только звонок"
                                    } else {
                                        "Звонок + " + contact.channels.joinToString(", ") { it.shortCode }
                                    }
                                    Text(
                                        text = "${contact.phone} • $channelsText",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        val updatedGroups = groups.map { g ->
                                            if (g.id == group.id) {
                                              g.copy(contacts = g.contacts.filterNot { it.id == contact.id })
                                          } else g
                                      }
                                      updateAndSave(updatedGroups)
                                  }
                              ) {
                                  Icon(
                                      Icons.Default.Delete,
                                      contentDescription = "Удалить контакт",
                                      modifier = Modifier.size(20.dp),
                                      tint = MaterialTheme.colorScheme.onSurfaceVariant
                                  )
                              }
                          }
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
              ) {
                  Text("Создать")
              }
          },
          dismissButton = {
              TextButton(onClick = { showAddGroupDialog = false }) {
                  Text("Отмена")
              }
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
              ) {
                  Text("Сохранить")
              }
          },
          dismissButton = {
              TextButton(onClick = { editingGroup = null }) {
                  Text("Отмена")
              }
          }
      )
  }

  if (showContactDialog) {
      val isEditing = editingContactId != null
      AlertDialog(
          onDismissRequest = { showContactDialog = false },
          title = { Text(if (isEditing) "Редактировать контакт" else "Настройка контакта") },
          text = {
              Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                  OutlinedTextField(
                      value = pendingContactName,
                      onValueChange = { pendingContactName = it },
                      label = { Text("Короткое имя на плашке") },
                      singleLine = true,
                      modifier = Modifier.fillMaxWidth()
                  )
                  OutlinedTextField(
                      value = pendingContactPhone,
                      onValueChange = { pendingContactPhone = it },
                      label = { Text("Телефон") },
                      singleLine = true,
                      modifier = Modifier.fillMaxWidth()
                  )
                  Text(
                      text = "Какие мессенджеры показывать:",
                      fontWeight = FontWeight.SemiBold,
                      fontSize = 14.sp
                  )
                  MessengerChannel.entries.forEach { channel ->
                      val isChecked = selectedChannels.contains(channel)
                      Row(
                          verticalAlignment = Alignment.CenterVertically,
                          modifier = Modifier.fillMaxWidth()
                      ) {
                          Checkbox(
                              checked = isChecked,
                              onCheckedChange = { checked ->
                                  selectedChannels = if (checked) {
                                      selectedChannels + channel
                                  } else {
                                      selectedChannels - channel
                                  }
                              }
                          )
                          Text(text = "${channel.label} (${channel.shortCode})")
                      }
                  }
              }
          },
          confirmButton = {
              TextButton(
                  onClick = {
                      val groupId = targetGroupIdForContact
                      if (groupId != null && pendingContactName.isNotBlank() && pendingContactPhone.isNotBlank()) {
                          val updated = groups.map { g ->
                              if (g.id != groupId) {
                                  g
                              } else if (isEditing) {
                                  g.copy(
                                      contacts = g.contacts.map { c ->
                                          if (c.id == editingContactId) {
                                              c.copy(
                                                  name = pendingContactName.trim(),
                                                  phone = pendingContactPhone.trim(),
                                                  channels = selectedChannels.toList()
                                              )
                                          } else c
                                      }
                                  )
                              } else {
                                  val newContact = ContactItem(
                                      id = UUID.randomUUID().toString(),
                                      name = pendingContactName.trim(),
                                      phone = pendingContactPhone.trim(),
                                      channels = selectedChannels.toList()
                                  )
                                  g.copy(contacts = g.contacts + newContact)
                              }
                          }
                          updateAndSave(updated)
                      }
                      showContactDialog = false
                  }
              ) {
                  Text(if (isEditing) "Сохранить" else "Добавить")
              }
          },
          dismissButton = {
              TextButton(onClick = { showContactDialog = false }) {
                  Text("Отмена")
              }
          }
      )
  }
}
