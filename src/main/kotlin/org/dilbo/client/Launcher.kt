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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.dilbo.core.ApiEventHandler
import org.dilbo.core.FormHandler
import org.dilbo.core.ListConditions
import org.dilbo.core.UIProviderFactory
import org.dilbo.storage.LocalCache
import org.dilbo.storage.ResProvider
import org.tfyh.api.ApiHandler
import org.tfyh.control.Logger
import org.tfyh.control.LoggerSeverity
import org.tfyh.data.Config
import org.tfyh.data.DataBase
import org.tfyh.data.Formatter
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppFonts

val logger = Logger("app")
private val httpClient = HttpClient()

/**
 * The main entry function to launch the application.
 */
suspend fun main() {
    // load the configuration. Because this involves resource reading, it must be executed asynchronously.
    withContext(Dispatchers.Default) {
        val config = Config.singleton()
        val localCache = LocalCache.singleton()

        // TODO FOR TESTING PURPOSES ONLY
        localCache.clear()
        // TODO FOR TESTING PURPOSES ONLY

        config.setLocalCache(localCache)
        config.localFilePath = localCache.init()

        try {
            // load the configuration
            if (!config.ready())
                config.load(ResProvider.singleton())
            Formatter.useSeconds = false
            logger.log(LoggerSeverity.INFO, "Launcher.kt", "Configuration loaded.")

            // initialise the resource provider and UI provider factory
            val resProvider = ResProvider.singleton()
            resProvider.initDrawablesAndFonts()
            logger.log(LoggerSeverity.INFO, "Launcher.kt", "Resources loaded.")
            AppColours.load() // from configuration
            val fontZoom = config.getItem(".theme.typography.zoom").value()
            AppFonts.load(ResProvider.singleton(), if ((fontZoom is Double) && (fontZoom > 0.3)) fontZoom else 1.0)
            logger.log(LoggerSeverity.INFO, "Launcher.kt", "Design loaded.")

            // instantiate the database singleton
            val db = DataBase.singleton()
            db.setLocalCache(localCache)  // the storage location
            db.setListConditionsIF(ListConditions)  // the object to get list parameters from
            val loaded = db.load(true)  // read the locally available data
            logger.log(LoggerSeverity.INFO, "Launcher.kt", "Database cache loaded tables: $loaded")

            // initialise API
            ApiEventHandler.singleton()
            ApiHandler.singleton().setLocalCache(localCache)
            ApiHandler.singleton().setHttpClient(httpClient)
            logger.log(LoggerSeverity.INFO, "Launcher.kt", "API initialised")

            // instantiate the form handler singleton and add the http client for direct posts
            UIProviderFactory.setHttpClient(httpClient)
            FormHandler.singleton().setHttpClient(httpClient)
            logger.log(LoggerSeverity.INFO, "Launcher.kt", "Application preparation completed.")

            // launch the Application. Note: This will not return after Main.start() has completed.
            try {
                Application.launch(Main::class.java)
            } catch (e: Exception) {
                logger.log(LoggerSeverity.ERROR, "Launcher.kt",
                    "Exception at the application to level: ${e.cause}: ${e.message}.\nStackTrace: ${e.stackTrace}")
            }

        } catch (e: Exception) {
            if (e is CancellationException) {
                ensureActive()
            }
            e.printStackTrace()
        }
    }
}