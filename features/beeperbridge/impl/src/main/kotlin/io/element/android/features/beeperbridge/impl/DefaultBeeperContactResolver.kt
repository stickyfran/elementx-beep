/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(FlowPreview::class)

package io.element.android.features.beeperbridge.impl

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.beeperbridge.api.AndroidContactInfo
import io.element.android.features.beeperbridge.api.BeeperContactResolver
import io.element.android.features.beeperbridge.api.PhoneNormalizer
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.di.annotations.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class DefaultBeeperContactResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
    private val dispatchers: CoroutineDispatchers,
) : BeeperContactResolver {
    init {
        BeeperContactResolver.current = this
    }

    override fun resolveContactCached(name: String?, phone: String?): AndroidContactInfo? {
        val cacheKey = buildCacheKey(name, phone) ?: return null
        return contactCache[cacheKey]
    }

    private val _contactsVersion = MutableStateFlow(0L)
    override val contactsVersion: StateFlow<Long> = _contactsVersion.asStateFlow()

    private val contactCache = ConcurrentHashMap<String, AndroidContactInfo>()
    private val negativeCache = ConcurrentHashMap.newKeySet<String>()

    private val changeNotifier = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            super.onChange(selfChange, uri)
            changeNotifier.tryEmit(Unit)
        }
    }

    @Volatile
    private var isObserverRegistered = false

    private fun ensureObserverRegistered() {
        if (!isObserverRegistered && hasContactsPermission()) {
            synchronized(this) {
                if (!isObserverRegistered && hasContactsPermission()) {
                    try {
                        context.contentResolver.registerContentObserver(
                            ContactsContract.Contacts.CONTENT_URI,
                            true,
                            observer,
                        )
                        isObserverRegistered = true
                        appCoroutineScope.launch(dispatchers.computation) {
                            changeNotifier
                                .debounce(500.milliseconds)
                                .collect {
                                    Timber.d("DefaultBeeperContactResolver: Contacts changed in Android database, clearing cache")
                                    invalidateCache()
                                }
                        }
                        Timber.d("DefaultBeeperContactResolver: Registered contacts ContentObserver")
                    } catch (e: Exception) {
                        Timber.w(e, "DefaultBeeperContactResolver: Could not register contacts ContentObserver")
                    }
                }
            }
        }
    }

    override fun invalidateCache() {
        contactCache.clear()
        negativeCache.clear()
        _contactsVersion.value = System.currentTimeMillis()
    }

    override fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    override suspend fun resolveContact(name: String?, phone: String?): AndroidContactInfo? = withContext(dispatchers.io) {
        if (!hasContactsPermission()) {
            return@withContext null
        }
        ensureObserverRegistered()

        val cacheKey = buildCacheKey(name, phone)
        if (cacheKey != null) {
            if (negativeCache.contains(cacheKey)) return@withContext null
            val cached = contactCache[cacheKey]
            if (cached != null) return@withContext cached
        }

        try {
            val resolved = queryContact(name, phone)
            if (cacheKey != null) {
                if (resolved != null) {
                    cacheContact(cacheKey, resolved)
                } else {
                    negativeCache.add(cacheKey)
                }
            }
            return@withContext resolved
        } catch (e: Exception) {
            Timber.w(e, "DefaultBeeperContactResolver: Error resolving contact")
        }

        return@withContext null
    }

    private fun queryContact(name: String?, phone: String?): AndroidContactInfo? {
        val cleanPhone = phone?.filter { it.isDigit() }?.takeIf { it.length >= 7 }
        if (cleanPhone != null) {
            val byPhone = queryContactByPhone(cleanPhone)
            if (byPhone != null) return byPhone
        }

        val cleanName = name?.trim()?.takeIf { it.isNotBlank() }
        if (cleanName != null) {
            return queryContactByName(cleanName)
        }
        return null
    }

    private fun buildCacheKey(name: String?, phone: String?): String? {
        val cleanPhone = phone?.filter { it.isDigit() }?.takeIf { it.length >= 7 }
        if (cleanPhone != null) {
            return "phone:$cleanPhone"
        }
        val cleanName = name?.trim()?.takeIf { it.isNotBlank() }
        if (cleanName != null) {
            return "name:$cleanName"
        }
        return null
    }

    private fun cacheContact(primaryKey: String, contact: AndroidContactInfo) {
        contactCache[primaryKey] = contact
        if (contact.displayName.isNotBlank()) {
            contactCache["name:${contact.displayName.trim()}"] = contact
        }
        for (num in contact.phoneNumbers) {
            val digits = num.filter { it.isDigit() }
            if (digits.length >= 7) {
                contactCache["phone:$digits"] = contact
            }
        }
    }

    private data class RawContactItem(
        val contactId: Long,
        val displayName: String,
        val number: String?,
        val photoUri: String?,
    )

    private class ContactDataDetails {
        val phones = mutableListOf<String>()
        var birthday: String? = null
        var postalAddress: String? = null
        var email: String? = null
        var notes: String? = null
    }

    private fun batchLoadContactData(contactIds: Set<Long>): Map<Long, ContactDataDetails> {
        if (contactIds.isEmpty()) return emptyMap()
        val result = mutableMapOf<Long, ContactDataDetails>()
        val placeholders = contactIds.joinToString(",") { "?" }
        val uri = ContactsContract.Data.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.Data.CONTACT_ID,
            ContactsContract.Data.MIMETYPE,
            ContactsContract.Data.DATA1,
            ContactsContract.Data.DATA2,
            ContactsContract.Data.DATA4,
            ContactsContract.Data.DATA7,
        )
        val selection = "${ContactsContract.Data.CONTACT_ID} IN ($placeholders)"
        val selectionArgs = contactIds.map { it.toString() }.toTypedArray()

        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, null)
            while (cursor != null && cursor.moveToNext()) {
                val contactId = cursor.getLong(cursor.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID))
                val mimeType = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Data.MIMETYPE))
                val data1 = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Data.DATA1))
                val details = result.getOrPut(contactId) { ContactDataDetails() }

                when (mimeType) {
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                        if (!data1.isNullOrBlank()) {
                            val trimmed = data1.trim()
                            val existingIdx = details.phones.indexOfFirst { PhoneNormalizer.areSamePhone(it, trimmed) }
                            if (existingIdx == -1) {
                                details.phones.add(trimmed)
                            } else {
                                val existing = details.phones[existingIdx]
                                val existingDigits = PhoneNormalizer.extractDigits(existing).length
                                val newDigits = PhoneNormalizer.extractDigits(trimmed).length
                                if ((!existing.startsWith("+") && trimmed.startsWith("+")) ||
                                    (existing.startsWith("+") == trimmed.startsWith("+") && newDigits > existingDigits)
                                ) {
                                    details.phones[existingIdx] = trimmed
                                }
                            }
                        }
                    }
                    ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE -> {
                        val eventType = cursor.getInt(cursor.getColumnIndexOrThrow(ContactsContract.Data.DATA2))
                        if (eventType == ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY && !data1.isNullOrBlank()) {
                            details.birthday = data1
                        }
                    }
                    ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> {
                        if (!data1.isNullOrBlank()) {
                            details.postalAddress = data1
                        } else {
                            val street = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Data.DATA4))
                            val city = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.Data.DATA7))
                            details.postalAddress = listOfNotNull(street, city).joinToString(", ").takeIf { it.isNotBlank() }
                        }
                    }
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> {
                        if (!data1.isNullOrBlank() && details.email == null) {
                            details.email = data1
                        }
                    }
                    ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> {
                        if (!data1.isNullOrBlank() && details.notes == null) {
                            details.notes = data1
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "DefaultBeeperContactResolver: Error batch loading contact details")
        } finally {
            cursor?.close()
        }
        return result
    }

    override suspend fun searchContacts(query: String, limit: Int): List<AndroidContactInfo> = withContext(dispatchers.io) {
        if (!hasContactsPermission() || query.isBlank()) {
            return@withContext emptyList()
        }
        ensureObserverRegistered()

        val rawContacts = mutableListOf<RawContactItem>()
        val uri = android.net.Uri.withAppendedPath(
            ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
            android.net.Uri.encode(query.trim())
        )
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
        )

        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(uri, projection, null, null, null)
            val seenContactIds = mutableSetOf<Long>()
            while (cursor != null && cursor.moveToNext() && rawContacts.size < limit) {
                val contactId = cursor.getLong(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID))
                if (!seenContactIds.add(contactId)) continue
                val displayName = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)) ?: ""
                val number = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER))
                val photoUri = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI))
                rawContacts.add(RawContactItem(contactId, displayName, number, photoUri))
            }
        } catch (e: Exception) {
            Timber.w(e, "DefaultBeeperContactResolver: Error searching contacts")
        } finally {
            cursor?.close()
        }

        if (rawContacts.isEmpty()) return@withContext emptyList()

        val contactIds = rawContacts.map { it.contactId }.toSet()
        val detailsMap = batchLoadContactData(contactIds)

        val results = rawContacts.map { raw ->
            val details = detailsMap[raw.contactId]
            val allPhones = details?.phones?.ifEmpty { raw.number?.let(::listOf).orEmpty() } ?: raw.number?.let(::listOf).orEmpty()
            AndroidContactInfo(
                contactId = raw.contactId,
                displayName = raw.displayName,
                phoneNumber = raw.number ?: allPhones.firstOrNull(),
                phoneNumbers = allPhones,
                birthday = details?.birthday,
                photoUri = raw.photoUri,
                postalAddress = details?.postalAddress,
                email = details?.email,
                notes = details?.notes,
            )
        }

        results.forEach { contact ->
            if (contact.displayName.isNotBlank()) {
                contactCache["name:${contact.displayName.trim()}"] = contact
            }
            for (num in contact.phoneNumbers) {
                val digits = num.filter { it.isDigit() }
                if (digits.length >= 7) {
                    contactCache["phone:$digits"] = contact
                }
            }
        }
        results
    }

    private fun queryContactByPhone(digits: String): AndroidContactInfo? {
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
        )

        val searchSuffix = if (digits.length > 8) digits.takeLast(8) else digits
        val selection = "${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
        val selectionArgs = arrayOf("%$searchSuffix%")

        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, null)
            if (cursor != null && cursor.moveToFirst()) {
                val contactId = cursor.getLong(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID))
                val displayName = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)) ?: ""
                val number = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER))
                val photoUri = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI))
                val details = batchLoadContactData(setOf(contactId))[contactId]
                val allPhones = details?.phones?.ifEmpty { number?.let(::listOf).orEmpty() } ?: number?.let(::listOf).orEmpty()

                return AndroidContactInfo(
                    contactId = contactId,
                    displayName = displayName,
                    phoneNumber = number ?: allPhones.firstOrNull(),
                    phoneNumbers = allPhones,
                    birthday = details?.birthday,
                    photoUri = photoUri,
                    postalAddress = details?.postalAddress,
                    email = details?.email,
                    notes = details?.notes,
                )
            }
        } finally {
            cursor?.close()
        }
        return null
    }

    private fun queryContactByName(name: String): AndroidContactInfo? {
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
        )

        val clean = name.removePrefix("@").trim()
        if (clean.isBlank()) return null

        // 1. Direct substring match
        val directResult = doQueryContactByName(uri, projection, "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$clean%"), clean)
        if (directResult != null) return directResult

        // 2. Multi-word match (e.g. "bruno.musco" or "bruno_musco" -> matches "Bruno Musco")
        val words = clean.replace(Regex("""[._\-]+"""), " ").split(" ").filter { it.length >= 2 }
        if (words.size > 1) {
            val selection = words.joinToString(" AND ") { "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?" }
            val selectionArgs = words.map { "%$it%" }.toTypedArray()
            val multiWordResult = doQueryContactByName(uri, projection, selection, selectionArgs, clean)
            if (multiWordResult != null) return multiWordResult
        }

        return null
    }

    private fun doQueryContactByName(
        uri: Uri,
        projection: Array<String>,
        selection: String,
        selectionArgs: Array<String>,
        fallbackName: String,
    ): AndroidContactInfo? {
        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, null)
            if (cursor != null && cursor.moveToFirst()) {
                val contactId = cursor.getLong(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID))
                val displayName = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)) ?: fallbackName
                val number = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER))
                val photoUri = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI))
                val details = batchLoadContactData(setOf(contactId))[contactId]
                val allPhones = details?.phones?.ifEmpty { number?.let(::listOf).orEmpty() } ?: number?.let(::listOf).orEmpty()

                return AndroidContactInfo(
                    contactId = contactId,
                    displayName = displayName,
                    phoneNumber = number ?: allPhones.firstOrNull(),
                    phoneNumbers = allPhones,
                    birthday = details?.birthday,
                    photoUri = photoUri,
                    postalAddress = details?.postalAddress,
                    email = details?.email,
                    notes = details?.notes,
                )
            }
        } catch (e: Exception) {
            Timber.w(e, "DefaultBeeperContactResolver: Error executing contact query")
        } finally {
            cursor?.close()
        }
        return null
    }

    override fun updateContact(contactId: Long, newName: String?, newPhone: String?): Boolean {
        if (!hasContactsPermission()) return false
        var updated = false
        try {
            if (!newName.isNullOrBlank()) {
                val where = "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?"
                val params = arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                val values = android.content.ContentValues().apply {
                    put(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, newName)
                    put(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, newName)
                }
                val count = context.contentResolver.update(ContactsContract.Data.CONTENT_URI, values, where, params)
                if (count > 0) updated = true
            }
            if (!newPhone.isNullOrBlank()) {
                val where = "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?"
                val params = arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                val values = android.content.ContentValues().apply {
                    put(ContactsContract.CommonDataKinds.Phone.NUMBER, newPhone)
                }
                val count = context.contentResolver.update(ContactsContract.Data.CONTENT_URI, values, where, params)
                if (count > 0) updated = true
            }
            if (updated) {
                invalidateCache()
            }
        } catch (e: Exception) {
            Timber.e(e, "DefaultBeeperContactResolver: Failed to update contact $contactId")
        }
        return updated
    }
}
