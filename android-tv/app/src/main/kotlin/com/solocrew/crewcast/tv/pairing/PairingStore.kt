package com.solocrew.crewcast.tv.pairing

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import java.util.UUID

/** The key each computer gave this TV. Kept in the app's own storage, which other apps can't read. */
class PairingStore(private val context: Context) {

    private val saved = context.getSharedPreferences("pairing", Context.MODE_PRIVATE)

    /** Random, and made only for Crewcast. Lets a computer replace this TV instead of listing it twice. */
    val tvId: String
        get() = saved.getString("tvId", null)
            ?: UUID.randomUUID().toString().also { id -> saved.edit { putString("tvId", id) } }

    val tvName: String
        get() {
            val chosen = if (Build.VERSION.SDK_INT >= 25) {
                Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            } else {
                null
            }
            return chosen?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: "TV"
        }

    fun token(computerId: String): String? = saved.getString(key(computerId), null)

    fun save(computerId: String, token: String) = saved.edit { putString(key(computerId), token) }

    fun forget(computerId: String) = saved.edit { remove(key(computerId)) }

    private fun key(computerId: String) = "token:$computerId"
}
