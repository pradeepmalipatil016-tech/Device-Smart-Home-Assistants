package com.scrollless.app.data.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

class AndroidFileAccessStore(private val context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun persistReadTree(uri: Uri): Boolean {
        if (uri.scheme != ContentScheme || !DocumentsContract.isTreeUri(uri)) return false
        return runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            reconcile()
            context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        }.getOrDefault(false)
    }

    fun reconcile(): Set<Uri> {
        val current = context.contentResolver.persistedUriPermissions
            .asSequence()
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }
            .toSet()
        preferences.edit().putStringSet(KEY_TREE_URIS, current.map(Uri::toString).toSet()).apply()
        return current
    }

    fun persistedReadTrees(): List<Uri> = reconcile().toList()

    private companion object {
        const val PREFERENCES = "file_access"
        const val KEY_TREE_URIS = "tree_uris"
        const val ContentScheme = "content"
    }
}
