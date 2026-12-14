package com.scrollless.app.data.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import com.scrollless.app.domain.android.AndroidActionResult
import com.scrollless.app.domain.android.AndroidActionStatus
import com.scrollless.app.domain.android.AndroidCommand
import java.util.Locale

data class ContactMatch(val displayName: String, val phoneNumber: String)

sealed interface ContactResolution {
    data class Resolved(val contact: ContactMatch) : ContactResolution
    data class Ambiguous(val contacts: List<ContactMatch>) : ContactResolution
    data object Missing : ContactResolution
}

class AndroidContactResolver(private val context: Context) {
    fun resolve(name: String): ContactResolution {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            throw ContactsPermissionRequired()
        }
        val requested = normalize(name)
        val contacts = linkedSetOf<ContactMatch>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC"
        )?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val displayName = cursor.getString(nameIndex).orEmpty()
                val phoneNumber = cursor.getString(numberIndex).orEmpty()
                if (phoneNumber.isNotBlank() && normalize(displayName) == requested) {
                    contacts += ContactMatch(displayName, phoneNumber)
                }
            }
        }
        return resolveContactMatches(name, contacts.toList())
    }

    private fun normalize(value: String): String = value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
}

internal fun resolveContactMatches(name: String, contacts: List<ContactMatch>): ContactResolution {
    val requested = name.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
    val matches = contacts.filter { it.displayName.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT) == requested }
    return when (matches.size) {
        0 -> ContactResolution.Missing
        1 -> ContactResolution.Resolved(matches.first())
        else -> ContactResolution.Ambiguous(matches)
    }
}

class ContactsPermissionRequired : SecurityException()

fun AndroidActionResult.withContactCandidates(candidates: List<ContactMatch>): AndroidActionResult = copy(
    details = details + candidates.mapIndexed { index, contact ->
        "candidate_${index}_label" to "${contact.displayName} (${contact.phoneNumber})"
    }
)
