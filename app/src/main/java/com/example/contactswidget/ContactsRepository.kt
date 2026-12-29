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
    val phone: String,
    val channels: List<MessengerChannel> = emptyList()
)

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
                    contacts.add(
                        ContactItem(
                            id = cObj.optString("id", "$i-$j"),
                            name = cObj.getString("name"),
                            phone = cObj.getString("phone"),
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
                        put("phone", contact.phone)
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

    private fun getDefaultGroups(): List<ContactGroup> = listOf(
        ContactGroup(
            id = "family",
            title = "Семья",
            contacts = listOf(
                ContactItem("1", "Мама", "+79001112233", listOf(MessengerChannel.TELEGRAM, MessengerChannel.MAX)),
                ContactItem("2", "Брат", "+79002223344", listOf(MessengerChannel.TELEGRAM)),
                ContactItem("3", "Жена", "+79003334455", listOf(MessengerChannel.TELEGRAM, MessengerChannel.MAX))
            )
        ),
        ContactGroup(
            id = "work",
            title = "Работа",
            contacts = listOf(
                ContactItem("4", "Алексей (Мастер)", "+79004445566", listOf(MessengerChannel.RUSAL_PULSE, MessengerChannel.TELEGRAM)),
                ContactItem("5", "Елена Кадры", "+79005556677", listOf(MessengerChannel.RUSAL_PULSE)),
                ContactItem("6", "Диспетчер", "+79006667788", listOf(MessengerChannel.RUSAL_PULSE, MessengerChannel.MAX))
            )
        ),
        ContactGroup(
            id = "friends",
            title = "Друзья",
            contacts = listOf(
                ContactItem("7", "Димон", "+79007778899", listOf(MessengerChannel.TELEGRAM, MessengerChannel.MAX)),
                ContactItem("8", "Саня", "+79008889900", listOf(MessengerChannel.TELEGRAM))
            )
        )
    )
}
