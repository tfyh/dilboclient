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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.dilbo.storage.LocalCache
import org.dilbo.storage.ResProvider
import org.tfyh.control.Logger
import org.tfyh.data.Config
import org.tfyh.data.Formatter

/**
 * The main entry function to launch the application.
 */
suspend fun main() {
    val logger = Logger.singleton()
    logger.init("dilbo") { s -> println(s) }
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
            logger.immediate("Launcher.kt", "Configuration loaded.")
            // initialise the resource provider and UI provider factory
            val resProvider = ResProvider.singleton()
            resProvider.initDrawablesAndFonts()
            logger.immediate("Launcher.kt", "Resources loaded.")
            // launch the Application. Note: This will not return after Main.start() has completed.
            try {
                Application.launch(Main::class.java)
            } catch (e: Exception) {
                logger.fatal("Launcher.kt",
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