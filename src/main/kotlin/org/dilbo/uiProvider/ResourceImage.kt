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

import javafx.geometry.Pos
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.Pane
import javafx.scene.layout.StackPane
import org.dilbo.storage.ResProvider
import org.tfyh.data.Item
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import java.io.ByteArrayInputStream

/**
 * Provide an image loaded from the server. Used for tenant club logo asf.
 */
class ResourceImage(override val item: Item, val dimensions: ViewBuilder.Dimensions): UIProviderIF, ImageView() {

    override fun build(): Pane {
        val imageView = ImageView()
        val resProvider = ResProvider.singleton()
        val location = item.getChild("resources")?.value() ?: ""
        imageView.image = Image(ByteArrayInputStream(resProvider.drawables[location]))

        imageView.apply {
            if ((image.width / dimensions.widthPx) < (image.height / dimensions.heightPx))
                fitHeight = dimensions.heightPx.toDouble() - 4 * AppDimensions.SMALL_SPACING
            else fitWidth = dimensions.widthPx.toDouble() - 4 * AppDimensions.SMALL_SPACING
            preserveRatioProperty().set(true)
        }
        val imagePane = StackPane(imageView).apply {
            alignment = Pos.CENTER
            prefWidth = dimensions.widthPx.toDouble()
        }
        return imagePane
    }

}