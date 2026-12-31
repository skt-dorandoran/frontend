package org.duckdns.dorandoran.callaiassistant.screens

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import org.robolectric.Robolectric
import org.robolectric.Shadows

private const val LONG_NAME = "행복가정의학과의원 진료예약 상담창구 김하나 선생님"

/** 지어낸 연락처. 번호 조건은 앱이 넘긴 검색어(%숫자%)로 거른다. */
private val contacts = listOf(
    "행복 병원" to "010-0000-0000",
    LONG_NAME to "010-0000-1111",
    "김하나" to "010-0000-2222",
    "이두리" to "010-0000-3333",
    "박세찬" to "010-0000-4444"
)

class FakeContacts : ContentProvider() {
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        val columns = projection ?: arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME)
        val digits = (args?.getOrNull(1)?.trim('%') ?: uri.lastPathSegment.orEmpty()).filter { it.isDigit() }
        val cursor = MatrixCursor(columns)
        contacts.filter { (_, number) -> number.replace("-", "").contains(digits) }.forEach { (name, number) ->
            cursor.addRow(columns.map { if (it == ContactsContract.CommonDataKinds.Phone.NUMBER) number else name })
        }
        return cursor
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}

class FakeCallLog : ContentProvider() {
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        val columns = projection ?: emptyArray()
        val cursor = MatrixCursor(columns)
        repeat(30) { i ->
            val (name, number) = contacts[i % contacts.size]
            cursor.addRow(
                columns.map {
                    when (it) {
                        CallLog.Calls._ID -> i.toLong()
                        CallLog.Calls.NUMBER -> number
                        CallLog.Calls.TYPE -> i % 3 + 1
                        CallLog.Calls.DATE -> 0L
                        CallLog.Calls.DURATION -> 60L * i
                        else -> name
                    }
                }
            )
        }
        return cursor
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}

fun fakePhoneData(context: Context) {
    Shadows.shadowOf(context.applicationContext as Application)
        .grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG)
    Robolectric.buildContentProvider(FakeContacts::class.java).create(ContactsContract.AUTHORITY)
    Robolectric.buildContentProvider(FakeCallLog::class.java).create(CallLog.AUTHORITY)
}
