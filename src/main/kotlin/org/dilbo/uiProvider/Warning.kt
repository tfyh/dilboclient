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

import javafx.scene.layout.Pane
import javafx.scene.layout.VBox
import org.tfyh.data.Item
import org.tfyh.jfx.ui.AppLabel
import org.tfyh.jfx.ui.UIProviderIF

class Warning(override val item: Item, val message: String): UIProviderIF {

    override fun build(): Pane {
        return VBox(AppLabel(message, item))
    }

}