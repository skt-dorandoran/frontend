package org.duckdns.dorandoran.callaiassistant.data

import android.Manifest
import android.content.Context
import android.provider.CallLog
import android.provider.ContactsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.duckdns.dorandoran.callaiassistant.util.hasPermission
import java.util.Date

class CallLogRepository(private val context: Context) {

    data class ContactMatch(val name: String, val number: String)

    suspend fun getCallHistory(limit: Int = 100): List<CallLogItem> = withContext(Dispatchers.IO) {
        if (!context.hasPermission(Manifest.permission.READ_CALL_LOG)) return@withContext emptyList()
        val calls = mutableListOf<CallLogItem>()
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.NUMBER,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.CACHED_NAME
        )

        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            null,
            null,
            "${CallLog.Calls.DATE} DESC"
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(CallLog.Calls._ID)
            val numberIndex = cursor.getColumnIndex(CallLog.Calls.NUMBER)
            val typeIndex = cursor.getColumnIndex(CallLog.Calls.TYPE)
            val dateIndex = cursor.getColumnIndex(CallLog.Calls.DATE)
            val durationIndex = cursor.getColumnIndex(CallLog.Calls.DURATION)
            val nameIndex = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)

            var count = 0
            while (cursor.moveToNext() && count < limit) {
                val id = cursor.getLong(idIndex)
                val number = cursor.getString(numberIndex) ?: ""
                val type = when (cursor.getInt(typeIndex)) {
                    CallLog.Calls.INCOMING_TYPE -> CallType.INCOMING
                    CallLog.Calls.OUTGOING_TYPE -> CallType.OUTGOING
                    CallLog.Calls.MISSED_TYPE -> CallType.MISSED
                    else -> CallType.OUTGOING
                }
                val date = Date(cursor.getLong(dateIndex))
                val duration = cursor.getLong(durationIndex)
                val cachedName = cursor.getString(nameIndex)

                val contactName = cachedName?.takeIf { it.isNotBlank() }
                    ?: getContactNameSync(number)

                calls.add(
                    CallLogItem(
                        id = id,
                        phoneNumber = number,
                        contactName = contactName,
                        callType = type,
                        date = date,
                        duration = duration
                    )
                )
                count++
            }
        }
        calls
    }

    suspend fun getContactName(phoneNumber: String): String? = withContext(Dispatchers.IO) {
        getContactNameSync(phoneNumber)
    }

    suspend fun getLatestCallPhoneNumber(): String? = withContext(Dispatchers.IO) {
        if (!context.hasPermission(Manifest.permission.READ_CALL_LOG)) return@withContext null
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.TYPE
        )
        val selection = "${CallLog.Calls.NUMBER} IS NOT NULL AND ${CallLog.Calls.NUMBER} != ''"

        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            selection,
            null,
            "${CallLog.Calls.DATE} DESC"
        )?.use { cursor ->
            val numberIndex = cursor.getColumnIndex(CallLog.Calls.NUMBER)
            val typeIndex = cursor.getColumnIndex(CallLog.Calls.TYPE)

            while (cursor.moveToNext()) {
                val rawNumber = cursor.getString(numberIndex).orEmpty()
                val number = rawNumber.filter { it.isDigit() || it == '+' }
                if (number.isBlank()) continue

                // 마지막 수신/발신(및 부재중 포함) 번호를 우선 사용한다.
                when (cursor.getInt(typeIndex)) {
                    CallLog.Calls.INCOMING_TYPE,
                    CallLog.Calls.OUTGOING_TYPE,
                    CallLog.Calls.MISSED_TYPE -> return@withContext number
                }
            }
        }

        null
    }

    suspend fun searchContacts(query: String, limit: Int = 3): Pair<List<ContactMatch>, Int> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isBlank() || !context.hasPermission(Manifest.permission.READ_CONTACTS)) {
                return@withContext Pair(emptyList(), 0)
            }

            val digitsOnly = trimmed.filter { it.isDigit() }
            val namePattern = "%$trimmed%"
            val numberPattern = if (digitsOnly.isNotEmpty()) "%$digitsOnly%" else namePattern
            val altNumberPattern = when {
                digitsOnly.startsWith("0") && digitsOnly.length > 1 -> "%82${digitsOnly.drop(1)}%"
                digitsOnly.startsWith("82") && digitsOnly.length > 2 -> "%0${digitsOnly.drop(2)}%"
                else -> numberPattern
            }

            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            val rawNumberColumn = ContactsContract.CommonDataKinds.Phone.NUMBER
            val normalizedNumberExpr = "REPLACE(REPLACE(REPLACE(REPLACE(REPLACE($rawNumberColumn, '-', ''), ' ', ''), ')', ''), '(', ''), '+', '')"
            val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR $normalizedNumberExpr LIKE ? OR $normalizedNumberExpr LIKE ?"
            val selectionArgs = arrayOf(namePattern, numberPattern, altNumberPattern)

            val map = LinkedHashMap<String, ContactMatch>()
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val number = cursor.getString(numberIndex) ?: ""
                    if (number.isBlank()) continue
                    val name = cursor.getString(nameIndex) ?: number
                    if (!map.containsKey(number)) {
                        map[number] = ContactMatch(name = name, number = number)
                    }
                }
            }

            val all = map.values.toList()
            Pair(all.take(limit), all.size)
        }

    private fun getContactNameSync(phoneNumber: String): String? {
        if (phoneNumber.isBlank() || !context.hasPermission(Manifest.permission.READ_CONTACTS)) return null
        val uri = ContactsContract.PhoneLookup.CONTENT_FILTER_URI.buildUpon()
            .appendPath(phoneNumber)
            .build()
        val projection = arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME)
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                return cursor.getString(nameIndex)
            }
        }
        return null
    }
}
