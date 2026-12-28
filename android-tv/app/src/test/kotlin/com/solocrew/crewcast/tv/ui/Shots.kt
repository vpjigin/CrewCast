package com.solocrew.crewcast.tv.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import java.io.File

/** Saves pictures of the screens when CREWCAST_SHOTS names a folder, for looking at the design without a TV. */
object Shots {
    private val folder = System.getenv("CREWCAST_SHOTS")?.let(::File)

    fun save(compose: ComposeContentTestRule, name: String) {
        folder ?: return
        folder.mkdirs()
        val image = compose.onNode(isRoot()).captureToImage().asAndroidBitmap()
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
