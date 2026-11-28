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
import javafx.geometry.Pos
import javafx.scene.Cursor
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.Background
import javafx.scene.layout.BackgroundFill
import javafx.scene.layout.CornerRadii
import javafx.scene.layout.Pane
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import org.dilbo.storage.ResProvider
import org.dilbo.uiProvider.Menu.Companion.menuBackground
import org.dilbo.uiProvider.Menu.Companion.menuBackgroundHover
import org.dilbo.uiProvider.Menu.Companion.menuInsets
import org.tfyh.api.ApiHandler
import org.tfyh.control.Cron
import org.tfyh.control.Event
import org.tfyh.control.EventHandlerIF
import org.tfyh.control.EventType
import org.tfyh.data.Config
import org.tfyh.data.Item
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.jfx.ui.appLabel
import org.tfyh.util.ResProviderIF
import java.io.ByteArrayInputStream

/**
 * Provide an API status icon. Will be updated all 0.5 seconds. Clicking on the item will reload all data.
 */
class ApiStatus(val item: Item, val dimensions: ViewBuilder.Dimensions): UIProviderIF, EventHandlerIF, Cron.Receiver {

    val imageView: ImageView = ImageView()

    /**
     * Provide an API status icon. Will be updated all 0.5 seconds. Clicking on the item will reload all data.
     */
    override fun build(): Pane {
        Cron.register(this, 200L)
        val hw = (if (dimensions.isPortrait()) dimensions.widthPx else dimensions.heightPx) - 8 * AppDimensions.SMALL_SPACING
        imageView.apply {
            image = getApiStatusIcon(ApiHandler.ApiStatusEnum.IDLE, ResProvider.singleton())
            fitWidth = hw
            fitHeight = hw
        }
        val statusPane = StackPane(imageView).apply {
            alignment = Pos.CENTER
            prefWidth = dimensions.widthPx.toDouble()
            prefHeight = dimensions.heightPx.toDouble()
            cursor = Cursor.HAND
            onMouseEntered = { background = menuBackgroundHover }
            onMouseExited = { background = sectorBackground }
            onMouseClicked = { e ->
                if (!e.isControlDown) // controlDown click is used for debugging.
                    ViewBuilder.singleton().show(ViewBuilder.StageType.MESSAGE, buildAbout())
            }
        }
        return statusPane
    }

    override fun handleEvent(event: Event): Boolean {
        if ((event.type == EventType.UI_EVENT) &&
            ((event.sourceItem.getChild("type")?.valueStr() ?: "") == "apiAbout")) {
            ViewBuilder.singleton().show(ViewBuilder.StageType.MESSAGE,buildAbout())
            return true
        }
        else return false
    }

    override suspend fun onCronMoment() {
        Platform.runLater {
            imageView.image = getApiStatusIcon(ApiHandler.singleton().getApiStatus(), ResProvider.singleton())
        }
    }

    companion object {

        private fun getApiStatusIcon(apiStatus: ApiHandler.ApiStatusEnum, resProvider: ResProviderIF): Image {
            return when (apiStatus) {
                ApiHandler.ApiStatusEnum.IDLE -> Image(ByteArrayInputStream(resProvider.getDrawable("connection_idle.png")))
                ApiHandler.ApiStatusEnum.BUSY -> Image(ByteArrayInputStream(resProvider.getDrawable("connection_busy.png")))
                ApiHandler.ApiStatusEnum.ALERT -> Image(ByteArrayInputStream(resProvider.getDrawable("connection_alert.png")))
            }
        }

        val sectorBackground = Background(BackgroundFill(
            AppColours.background_body, CornerRadii.EMPTY, menuInsets
        ))

        fun buildAbout(): Pane {
            val apiHandler = ApiHandler.singleton()
            val apiStatus = apiHandler.getApiStatus()
            val apiAbout = "URL: " +  apiHandler.getUrl() + "\n" +
                    "Status: " +  apiStatus + "\n" +
                    "server: " + apiHandler.getWelcomeMessage().replace("//", "~\\")
            val apiStatusIcon =
                getApiStatusIcon(apiStatus, ResProvider.singleton())
            return VBox(20.0, ImageView(apiStatusIcon).apply {
                fitWidth = 250.0
                fitHeight = 250.0
            }, appLabel(apiAbout, Config.singleton().invalidItem)).apply {
                alignment = Pos.CENTER
            }
        }
    }

}