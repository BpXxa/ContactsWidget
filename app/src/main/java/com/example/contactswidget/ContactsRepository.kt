package com.example.contactswidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ContactItem(
    val id: String,
    val name: String,
    val phones: List<String>,
    val selectedPhoneIndex: Int = 0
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

    private var cachedGroups: List<ContactGroup>? = null
    private var isDirty: Boolean = false

    fun getGroups(context: Context): List<ContactGroup> {
        cachedGroups?.let { return it }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawJson = prefs.getString(KEY_GROUPS_JSON, null)

        val loaded = if (rawJson.isNullOrBlank()) {
            isDirty = true
            getDefaultGroups()
        } else {
            parseJson(rawJson)
        }

        cachedGroups = loaded
        return loaded
    }

    fun updateGroupsInMemory(groups: List<ContactGroup>) {
        cachedGroups = groups
        isDirty = true
    }

    fun updateActivePhoneInMemory(groupId: String, contactId: String, newPhoneIndex: Int): List<ContactGroup> {
        val current = cachedGroups ?: return emptyList()
        val updated = current.map { group ->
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
        cachedGroups = updated
        isDirty = true
        return updated
    }

    fun flushToDisk(context: Context) {
        val groupsToSave = cachedGroups ?: return
        if (!isDirty) return

        val jsonArray = JSONArray()
        groupsToSave.forEach { group ->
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

        isDirty = false
    }

    private fun parseJson(rawJson: String): List<ContactGroup> {
        return try {
            val jsonArray = JSONArray(rawJson)
            val result = mutableListOf<ContactGroup>()
            for (i in 0 until jsonArray.length()) {
                val groupObj = jsonArray.getJSONObject(i)
                val contactsArray = groupObj.getJSONArray("contacts")
                val contacts = mutableListOf<ContactItem>()

                for (j in 0 until contactsArray.length()) {
                    val cObj = contactsArray.getJSONObject(j)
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
                            selectedPhoneIndex = savedIndex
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

    private fun getDefaultGroups(): List<ContactGroup> = listOf(
        ContactGroup(
            id = "family",
            title = "Семья",
            contacts = listOf(
                ContactItem("1", "Мама", listOf("+79001112233", "+74951112233"), 0),
                ContactItem("2", "Брат", listOf("+79002223344"), 0)
            )
        ),
        ContactGroup(
            id = "work",
            title = "Работа",
            contacts = listOf(
                ContactItem("4", "Алексей (Мастер)", listOf("+79004445566", "+73912223344"), 0)
            )
        )
    )
}
