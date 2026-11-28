/**
 *
 *       dilbo - digital logbook for Rowing and Canoeing
 *       -----------------------------------------------
 *       https://www.dilbo.org
 *
 * Copyright  2023-2024  Martin Glade
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.dilbo.core

import org.dilbo.client.logger
import org.tfyh.api.ApiHandler
import org.tfyh.control.Event
import org.tfyh.control.EventHandlerIF
import org.tfyh.control.EventType
import org.tfyh.control.LoggerSeverity
import org.tfyh.data.DataBase
import org.tfyh.data.SettingsLoader
import org.tfyh.jfx.ui.StyledText
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.jfx.ui.ViewBuilder.StageType

/**
 * handles all events triggered by API responses.
 */
class ApiEventHandler : EventHandlerIF {

    companion object {
        private val instance = ApiEventHandler()
        fun singleton() = instance
    }

    fun handleApiEvent(event: Event): Boolean {
        when (event.name) {
            "httpsError" -> {
                ViewBuilder.singleton().show(StageType.MESSAGE, StyledText.toAnnotatedString(event.message))
                return true
            }
            "login" -> {
                // this happens when the user enters the URL as part of the login process
                FormHandler.singleton().login(event)
                return true
            }
            "sessionStarted" -> {
                // fill the transactions queue. First add the still pending write transactions of the curren API user
                val redoCount = ApiHandler.singleton().initialiseQueue()
                if (redoCount > 0) logger.log(LoggerSeverity.WARNING, "ApiEcentHandler.handleEvent()",
                    "Session started. Will redo $redoCount still pending transactions of the current user.")
                // Then add the configuration loader request for changed configuration
                SettingsLoader.initialise()
                // Then add the database loader request for all tables
                DataBase.singleton().load()
                // finally start the queue handling
                ApiHandler.singleton().setStarted(true)
                return true
            }
            "settingsChanged" -> {
                // Changed settings must at least update the asset information.
                AssetInfos.singleton().build()
                return true
            }
            else -> return false
        }
    }

    /**
     * Handle all API and menu events coming in. UI And CLOCK events are handled by the tfyh framework or the
     * UIProvider itself.
     */
    override fun handleEvent(event: Event): Boolean {
        return if (event.type == EventType.API_EVENT)
            handleApiEvent(event)
        else false
    }

}
