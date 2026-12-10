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

import io.ktor.client.*
import javafx.application.Application
import javafx.application.Platform
import javafx.scene.Scene
import javafx.stage.Screen
import javafx.stage.Stage
import javafx.stage.StageStyle
import org.dilbo.core.*
import org.dilbo.storage.LocalCache
import org.dilbo.storage.ResProvider
import org.tfyh.api.ApiHandler
import org.tfyh.control.Cron
import org.tfyh.control.EventQueue
import org.tfyh.control.EventType
import org.tfyh.control.Logger
import org.tfyh.data.DataBase
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDrawables
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.ViewBuilder

/**
 * The main entry class. Just an entry point for the application.
 */
class Main : Application() {

    private lateinit var primaryStage: Stage
    val uiProviderFactory = UIProviderFactory()
    private val httpClient = HttpClient()
    val logger = Logger.singleton()

    companion object {

        val screenWidth = Screen.getPrimary().bounds.width
        val screenHeight = Screen.getPrimary().bounds.height
        val windowHeight = screenHeight
        val windowWidth = screenWidth

    }

    /**
     * This includes all activities which are run synchronously
     */
    fun loadApplication() {
        Platform.runLater {
            UIProviderFactory.displaySplash(windowWidth, windowHeight)
            logger.setConsole { message -> UIProviderFactory.logOnSplashScreen(message) }
        }

        val resProvider = ResProvider.singleton()
        AppColours.load() // from configuration
        AppFonts.load(resProvider, AppFonts.Family.PROMPT)
        AppDrawables.initDrawables(resProvider)
        logger.info("Launcher.kt", "Design loaded.")

        // instantiate the database singleton
        val localCache = LocalCache.singleton()
        val db = DataBase.singleton()
        db.setLocalCache(localCache)  // the storage location
        db.setListConditionsIF(ListConditions)  // the object to get list parameters from
        val loaded = db.load(true)  // read the locally available data
        logger.info("Launcher.kt", "Database cache loaded tables: $loaded")

        // initialise API
        ApiEventHandler.singleton()
        ApiHandler.singleton().setLocalCache(localCache)
        ApiHandler.singleton().setHttpClient(httpClient)
        logger.info("Launcher.kt", "API initialised")

        // instantiate the form handler singleton and add the http client for direct posts
        FormHandler.singleton().setHttpClient(httpClient)
        logger.info("Launcher.kt", "Application preparation completed.")
    }

    override fun start(primaryStage: Stage) {
        this.primaryStage = primaryStage
        loadApplication()

        // initialise the event management. Needs the toolkit to be initialised
        EventQueue.start(listOf(
            ApiHandler.singleton(),
            ApiEventHandler.singleton(),
            AssetInfos.singleton(),
            TextSuggestionsEventHandler
        ))
        logger.info("Main.start()", "Event queue started.")

        // build the user interface
        startUI()
        logger.info("Main.start()", "User interface started.")
        Cron.start()
        logger.info("Main.start()", "Cron timer started")

        // Trigger the login prompt
        EventQueue.append(type = EventType.API_EVENT, name = "login")

    }

    fun startUI() {
        val viewBuilder = ViewBuilder.singleton()
        viewBuilder.init(uiProviderFactory, primaryStage, windowWidth.toInt(), windowHeight.toInt())
        primaryStage.initStyle(StageStyle.UNDECORATED)
        primaryStage.scene = Scene(viewBuilder.build(), windowWidth, windowHeight)
        // primaryStage.show() will come after login.
    }

}