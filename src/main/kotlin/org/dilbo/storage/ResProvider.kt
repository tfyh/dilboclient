package org.dilbo.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tfyh.control.LoggerSeverity
import org.tfyh.data.Config
import org.tfyh.util.ResProviderIF
import java.io.File

/**
 * Provides access to the jar-bundled resources. Because this class is located at org/dilbo/storage within the java
 * archive, all resource files will also end up there. Make sure the jar includes the sources.
 */
class ResProvider private constructor(): ResProviderIF {

    companion object {
        val instance = ResProvider()
        fun singleton() = instance
    }

    val drawables = mutableMapOf<String, ByteArray>()
    val fonts = mutableMapOf<String, ByteArray>()

    override val drawablesList = listOf(
        // Because there is no way to list files in the jar archives directory, the list has to
        // be provided here. Make sure it is the complete list.
        "app_logo.png",
        "boat_available.png",
        "boat_booked.png",
        "boat_damaged.png",
        "boat_onthewater.png",
        "connection_alert.png",
        "connection_busy.png",
        "connection_idle.png",
        "menu_client_cancelTrip.png",
        "menu_client_displayList.png",
        "menu_client_displayRanking.png",
        "menu_client_editPreferences.png",
        "menu_client_editTrip.png",
        "menu_client_endTrip.png",
        "menu_client_enterTrip.png",
        "menu_client_reportDamage.png",
        "menu_client_requestReservation.png",
        "menu_client_sendMessage.png",
        "record_not_synched.png",
        "menu_statistics_person.png",
        "menu_statistics_boat.png",
        "menu_statistics_destination.png",
        "menu_statistics_water.png",
        "menu_lists_trips.png",
        "menu_lists_damages.png",
        "menu_lists_reservations.png",
        "menu_lists_messages.png",
        "none.png"
    )
    override val fontsList = listOf(
        "prompt_bold.ttf",
        "prompt_bold_italic.ttf",
        "prompt_italic.ttf",
        "prompt_medium.ttf"
    )

    override suspend fun readBytes(path: String): ByteArray {
        val resourceAsStream = this.javaClass.getResourceAsStream(path)
        if (resourceAsStream == null) {
            Config.singleton().logger.log(LoggerSeverity.WARNING,"ResourceProvider.readBytes()",
                "Resource not found: $path")
            return byteArrayOf()
        }
        return withContext(Dispatchers.IO) {
            resourceAsStream.readAllBytes()
        }
    }

    override suspend fun initDrawablesAndFonts() {
        for (file in drawablesList)
            drawables[file] = readBytes("drawables/$file")
        for (file in fontsList)
            fonts[file] = readBytes("fonts/$file")
        drawables["club_logo.png"] =
            if (File("club_logo.png").exists()) File("club_logo.png").readBytes()
            else drawables["app_logo.png"] ?: byteArrayOf()
    }

    override fun getDrawable(fileName: String): ByteArray {
        return drawables[fileName] ?: byteArrayOf()
    }

    override fun getFont(fileName: String): ByteArray {
        return fonts[fileName] ?: byteArrayOf()
    }

}