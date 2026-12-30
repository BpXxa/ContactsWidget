package com.example.contactswidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class MessengerChannel(val label: String, val shortCode: String) {
    TELEGRAM("Telegram", "TG"),
    MAX("MAX", "MAX"),
    RUSAL_PULSE("РусалПульс", "РП")
}

data class ContactItem(
    val id: String,
    val name: String,
    val phones: List<String>,
    val selectedPhoneIndex: Int = 0,
    val channels: List<MessengerChannel> = emptyList()
) {
    val activePhone: String
        get() = phones.getOrElse(selectedPhoneIndex) { phones.firstOrNull().orEmpty() }
}

data class ContactGroup(
    val id: String,
    val title: String,
    val contacts: List<ContactItem>
)

object ContactsRepository {
    private const val PREFS_NAME = "contacts_strip_data"
    private const val KEY_GROUPS_JSON = "groups_json"

    fun loadGroups(context: Context): List<ContactGroup> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_GROUPS_JSON, null)

        if (rawJson.isNullOrBlank()) {
            val defaults = getDefaultGroups()
            saveGroups(context, defaults)
            return defaults
        }

        return try {
            val jsonArray = JSONArray(rawJson)
            val result = mutableListOf<ContactGroup>()
            for (i in 0 until jsonArray.length()) {
                val groupObj = jsonArray.getJSONObject(i)
                val contactsArray = groupObj.getJSONArray("contacts")
                val contacts = mutableListOf<ContactItem>()

                for (j in 0 until contactsArray.length()) {
                    val cObj = contactsArray.getJSONObject(j)
                    val channelsArray = cObj.optJSONArray("channels")
                    val channels = mutableListOf<MessengerChannel>()
                    if (channelsArray != null) {
                        for (k in 0 until channelsArray.length()) {
                            val name = channelsArray.getString(k)
                            MessengerChannel.entries.find { it.name == name }?.let { channels.add(it) }
                        }
                    }

                    // Читаем список номеров (с поддержкой старого формата "phone")
                    val phones = mutableListOf<String>()
                    val phonesArray = cObj.optJSONArray("phones")
                    if (phonesArray != null) {
                        for (p in 0 until phonesArray.length()) {
                            val num = phonesArray.optString(p)
                            if (num.isNotBlank()) phones.add(num)
                        }
                    } else {
                        val legacyPhone = cObj.optString("phone", "")
                        if (legacyPhone.isNotBlank()) phones.add(legacyPhone)
                    }

                    val savedIndex = cObj.optInt("selectedPhoneIndex", 0)
                        .coerceIn(0, (phones.size - 1).coerceAtLeast(0))

                    contacts.add(
                        ContactItem(
                            id = cObj.optString("id", "$i-$j"),
                            name = cObj.getString("name"),
                            phones = phones.ifEmpty { listOf("") },
                            selectedPhoneIndex = savedIndex,
                            channels = channels
                        )
                    )
                }

                result.add(
                    ContactGroup(
                        id = groupObj.optString("id", "g-$i"),
                        title = groupObj.getString("title"),
                        contacts = contacts
                    )
                )
            }
            result.ifEmpty { getDefaultGroups() }
        } catch (e: Exception) {
            getDefaultGroups()
        }
    }

    fun saveGroups(context: Context, groups: List<ContactGroup>) {
        val jsonArray = JSONArray()
        groups.forEach { group ->
            val groupObj = JSONObject().apply {
                put("id", group.id)
                put("title", group.title)
                val contactsArray = JSONArray()
                group.contacts.forEach { contact ->
                    val cObj = JSONObject().apply {
                        put("id", contact.id)
                        put("name", contact.name)
                        put("selectedPhoneIndex", contact.selectedPhoneIndex)
                        val phonesArray = JSONArray()
                        contact.phones.forEach { phonesArray.put(it) }
                        put("phones", phonesArray)
                        val chArray = JSONArray()
                        contact.channels.forEach { chArray.put(it.name) }
                        put("channels", chArray)
                    }
                    contactsArray.put(cObj)
                }
                put("contacts", contactsArray)
            }
            jsonArray.put(groupObj)
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GROUPS_JSON, jsonArray.toString())
            .apply()
    }

    // Запоминаем последний выбранный или использованный номер контакта
    fun updateActivePhone(context: Context, groupId: String, contactId: String, newPhoneIndex: Int) {
        val currentGroups = loadGroups(context)
        val updated = currentGroups.map { group ->
            if (group.id != groupId) {
                group
            } else {
                group.copy(
                    contacts = group.contacts.map { contact ->
                        if (contact.id == contactId) {
                            val safeIndex = newPhoneIndex.coerceIn(0, (contact.phones.size - 1).coerceAtLeast(0))
                            contact.copy(selectedPhoneIndex = safeIndex)
                        } else contact
                    }
                )
            }
        }
        saveGroups(context, updated)
    }

    private fun getDefaultGroups(): List<ContactGroup> = listOf(
        ContactGroup(
            id = "family",
            title = "Семья",
            contacts = listOf(
                ContactItem("1", "Мама", listOf("+79001112233", "+74951112233"), 0, listOf(MessengerChannel.TELEGRAM, MessengerChannel.MAX)),
                ContactItem("2", "Брат", listOf("+79002223344"), 0, listOf(MessengerChannel.TELEGRAM))
            )
        ),
        ContactGroup(
            id = "work",
            title = "Работа",
            contacts = listOf(
                ContactItem("4", "Алексей (Мастер)", listOf("+79004445566", "+73912223344"), 0, listOf(MessengerChannel.RUSAL_PULSE, MessengerChannel.TELEGRAM))
            )
        )
    )
}
