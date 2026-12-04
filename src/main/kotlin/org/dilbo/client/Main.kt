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

package org.dilbo.client

import javafx.application.Application
import javafx.scene.Scene
import javafx.stage.Screen
import javafx.stage.Stage
import javafx.stage.StageStyle
import org.dilbo.core.ApiEventHandler
import org.dilbo.core.AssetInfos
import org.dilbo.core.TextSuggestionsEventHandler
import org.dilbo.core.UIProviderFactory
import org.tfyh.api.ApiHandler
import org.tfyh.control.Cron
import org.tfyh.control.EventQueue
import org.tfyh.control.EventType
import org.tfyh.control.LoggerSeverity
import org.tfyh.jfx.ui.ViewBuilder

/**
 * The main entry class. Just an entry point for the application.
 */
class Main : Application() {

    private lateinit var primaryStage: Stage
    val uiProviderFactory = UIProviderFactory()

    companion object {
        val screenWidth = Screen.getPrimary().bounds.width
        val screenHeight = Screen.getPrimary().bounds.height
        val windowHeight = screenHeight
        val windowWidth = screenWidth
     }

    override fun start(primaryStage: Stage) {
        this.primaryStage = primaryStage

        // initialise the event management. Needs the toolkit to be initialised
        EventQueue.start(listOf(
            ApiHandler.singleton(),
            ApiEventHandler.singleton(),
            AssetInfos.singleton(),
            TextSuggestionsEventHandler
        ))
        logger.log(LoggerSeverity.INFO, "Main.start()", "Event queue started.")

        // build the user interface
        startUI()
        logger.log(LoggerSeverity.INFO, "Main.start()", "User interface started.")
        Cron.start()
        logger.log(LoggerSeverity.INFO, "Main.start()", "Cron timer started")

        // Trigger the login prompt
        EventQueue.append(type = EventType.API_EVENT, name = "login")

    }

    fun startUI() {
        val viewBuilder = ViewBuilder.singleton()
        viewBuilder.init(uiProviderFactory, primaryStage, windowWidth.toInt(), windowHeight.toInt())
        primaryStage.initStyle(StageStyle.UNDECORATED)
        primaryStage.scene = Scene(viewBuilder.build(), windowWidth, windowHeight)
        // primaryStage.show()
    }

}