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

import javafx.beans.property.ObjectProperty
import javafx.beans.property.SimpleObjectProperty
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import org.dilbo.core.UIProviderFactory
import org.tfyh.control.Event
import org.tfyh.control.EventHandlerIF
import org.tfyh.control.EventType
import org.tfyh.data.Item
import org.tfyh.jfx.ui.StyledText
import org.tfyh.jfx.ui.UIProviderIF

class TextView(override val item: Item): UIProviderIF, EventHandlerIF {

    private val pane = HBox()
    private var textFlow: ObjectProperty<Pane> = SimpleObjectProperty()

    fun getText(): String {
        val text = UIProviderFactory.fill((item.getChild("template")?.valueCsv() ?: "?template?"), mutableMapOf())
        return text
    }

    override fun build(): Pane {
        textFlow.value = StyledText.toStyled(getText())
        pane.children.add(textFlow.get())
        return pane
    }

    override fun handleEvent(event: Event): Boolean {
        if ((event.type === EventType.API_EVENT) && (event.name == "sessionStarted")) {
            textFlow.value = StyledText.toStyled(getText())
            return true
        }
        return false
    }

}