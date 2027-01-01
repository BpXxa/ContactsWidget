package com.example.contactswidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PhoneEntry(
    val number: String,
    val label: String = ""
)

data class ContactItem(
    val id: String,
    val name: String,
    val phones: List<PhoneEntry>,
    val selectedPhoneIndex: Int = 0
) {
    val activePhone: String
        get() = phones.getOrElse(selectedPhoneIndex) { phones.firstOrNull() }?.number.orEmpty()
}

data class ContactGroup(
    val id: String,
    val title: String,
    val contacts: List<ContactItem>
)

fun formatPhoneNumber(raw: String): String {
    val digits = raw.filter { it.isDigit() }
    if (digits.isEmpty()) return raw.trim()

    // 1. Городской Ачинск: 5 цифр без кода (XXXXX) -> (39151) X-XX-XX
    if (digits.length == 5) {
        return "(39151) ${digits[0]}-${digits.substring(1, 3)}-${digits.substring(3, 5)}"
    }

    // 2. Городской Ачинск с кодом 39151 (10 цифр) -> (39151) X-XX-XX
    if (digits.length == 10 && digits.startsWith("39151")) {
        val local = digits.substring(5)
        return "(39151) ${local[0]}-${local.substring(1, 3)}-${local.substring(3, 5)}"
    }

    // 3. 11 цифр с префиксом 7 или 8
    if (digits.length == 11 && (digits.startsWith("7") || digits.startsWith("8"))) {
        val body = digits.substring(1) // 10 цифр после 7/8
        // Если это Ачинский городской: +739151XXXXX или 839151XXXXX
        if (body.startsWith("39151")) {
            val local = body.substring(5)
            return "(39151) ${local[0]}-${local.substring(1, 3)}-${local.substring(3, 5)}"
        }
        // Обычный сотовый: +7-XXX-XXX-XX-XX
        return "+7-${body.substring(0, 3)}-${body.substring(3, 6)}-${body.substring(6, 8)}-${body.substring(8, 10)}"
    }

    // 4. 10 цифр сотового без 7/8 -> +7-XXX-XXX-XX-XX
    if (digits.length == 10) {
        return "+7-${digits.substring(0, 3)}-${digits.substring(3, 6)}-${digits.substring(6, 8)}-${digits.substring(8, 10)}"
    }

    return raw.trim()
}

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
                        contact.phones.forEach { entry ->
                            val pObj = JSONObject().apply {
                                put("number", entry.number)
                                put("label", entry.label)
                            }
                            phonesArray.put(pObj)
                        }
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
                    val phones = mutableListOf<PhoneEntry>()
                    val phonesArray = cObj.optJSONArray("phones")
                    if (phonesArray != null) {
                        for (p in 0 until phonesArray.length()) {
                            val item = phonesArray.opt(p)
                            if (item is JSONObject) {
                                val num = item.optString("number")
                                val lbl = item.optString("label")
                                if (num.isNotBlank()) phones.add(PhoneEntry(num, lbl))
                            } else if (item is String && item.isNotBlank()) {
                                phones.add(PhoneEntry(item, ""))
                            }
                        }
                    }

                    val savedIndex = cObj.optInt("selectedPhoneIndex", 0)
                        .coerceIn(0, (phones.size - 1).coerceAtLeast(0))

                    contacts.add(
                        ContactItem(
                            id = cObj.optString("id", "$i-$j"),
                            name = cObj.getString("name"),
                            phones = phones.ifEmpty { listOf(PhoneEntry("", "")) },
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
                ContactItem("1", "Мама", listOf(PhoneEntry("+79001112233", "Моб."), PhoneEntry("83915171234", "Дом.")), 0),
                ContactItem("2", "Брат", listOf(PhoneEntry("+79002223344", "Моб.")), 0)
            )
        )
    )
}
