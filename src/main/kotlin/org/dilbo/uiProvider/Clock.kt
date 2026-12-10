/**
 * dilbo - digital logbook for Rowing and Canoeing
 * https://www.dilbo.org
 * Copyright:  2023-2025  Martin Glade
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */

package org.dilbo.uiProvider

import javafx.application.Platform
import javafx.beans.property.SimpleStringProperty
import javafx.geometry.Pos
import javafx.scene.Cursor
import javafx.scene.control.Label
import javafx.scene.layout.Pane
import javafx.scene.layout.StackPane
import org.dilbo.storage.ResProvider
import org.dilbo.uiProvider.ApiStatus.Companion.sectorBackground
import org.dilbo.uiProvider.Menu.Companion.menuBackgroundHover
import org.tfyh.control.*
import org.tfyh.data.Item
import org.tfyh.data.NoZoneDateTime
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.util.Language

/**
 * Provide a date and time display. Will be updated all 0.5 seconds.
 */
class Clock(override val item: Item, val dimensions: ViewBuilder.Dimensions): UIProviderIF, EventHandlerIF, Cron.Receiver {

    // val model = Model()
    val timeProperty = SimpleStringProperty("00:00:00")

    override fun build(): Pane {
        val label = Label()
        label.font = AppFonts.h3
        label.textProperty().bindBidirectional(timeProperty)
        Cron.register(this, 500L)

        // use a stack-pane to centre the element
        val stackPane = StackPane(label).apply {
            alignment = Pos.CENTER
            prefWidth = dimensions.widthPx.toDouble()
            prefHeight = dimensions.heightPx.toDouble()
            cursor = Cursor.HAND
            onMouseEntered = { background = menuBackgroundHover }
            onMouseExited = { background = sectorBackground }
            onMouseClicked = { EventQueue.append(type = EventType.UI_EVENT, name = "dilboAbout", sourceItem = item) }
        }
        return stackPane
    }

    /**
     * This is to handle the click on the Sector.
     */
    override fun handleEvent(event: Event): Boolean {
        if ((event.type == EventType.UI_EVENT) &&
            (event.name == "dilboAbout"))  {
            val dilboAbout = DilboAbout(ResProvider.singleton())
            ViewBuilder.singleton().show(ViewBuilder.StageType.MESSAGE, dilboAbout.build())
            return true
        }
        return false
    }

    /**
     * This is to handle the time update of the clock.
     */
    override suspend fun onCronMoment() {
        Platform.runLater {
            try {
                timeProperty.value = NoZoneDateTime.now().toDateTimeString(Language.CSV).substring(11, 19)
            } catch (e: Exception) {
                e.printStackTrace()
                Logger.singleton().warning("Clock.onCronMoment()", "Exception raised: ${e.message}")
            }
        }
    }

}