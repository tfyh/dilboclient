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

import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Cursor
import javafx.scene.control.Tooltip
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.*
import org.dilbo.core.FormHandler
import org.dilbo.core.UIProviderFactory
import org.tfyh.control.Event
import org.tfyh.control.EventHandlerIF
import org.tfyh.control.EventType
import org.tfyh.data.Item
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.AppLabel
import org.tfyh.jfx.ui.Sector
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.util.I18n
import org.tfyh.util.ResProviderIF
import org.tfyh.util.User
import java.io.ByteArrayInputStream


class Menu(override val item: Item, val dimensions: ViewBuilder.Dimensions, val resProvider: ResProviderIF,
           val host: Sector?): UIProviderIF, EventHandlerIF {

    private var limitedTo = arrayOf<String>()
    fun limitTo(optionsList: Array<String>) { limitedTo = optionsList }
    private var horizontal = (this@Menu.item.getChild("horizontal")?.value() ?: false) as Boolean
    fun setHorizontal(horizontal: Boolean) { this.horizontal = horizontal }

    private val menuOptions = mutableMapOf<String, MenuOption>()
    private var selectedOption = ""
    private var uid = ""

    // MENU ITEMS
    // ==========
    data class MenuOption (
        val item: Item,
        private val resProvider: ResProviderIF
    ) {
        val icon: Image =
            Image(ByteArrayInputStream(resProvider.getDrawable(
                "menu_" + item.parent().name() + "_"  + item.name() + ".png")))
        val permissions = item.nodeReadPermissions()
        fun isAllowedMenuItem(): Boolean = User.singleton().isAllowedItem(permissions)
        fun isHiddenMenuItem(): Boolean = User.singleton().isHiddenItem(permissions)
    }

    /**
     * Set the uid of the record presetting the form, when clicking on the menu
     */
    fun setUid(uid: String) { this.uid = uid }
    /**
     * Set the currently selected option of the menu which will not be responding on clicks.
     */
    fun setSelectedOption(selectedOption: String) {
        this.selectedOption = selectedOption
    }

    override fun build(): Pane {
        val user = User.singleton()
        menuOptions.clear()
        for (menuItem in this@Menu.item.getChildren()) {
            val permissionsString: String = menuItem.nodeReadPermissions()
            val isDisplayAllowed = user.isAllowedItem(permissionsString)
            val isOfSet = limitedTo.isEmpty() || (limitedTo.indexOf(menuItem.name()) >= 0)
            if (isDisplayAllowed && isOfSet)
                menuOptions[menuItem.name()] = MenuOption(menuItem, resProvider)
        }
        val menuIcons = mutableListOf<StackPane>()
        // All menu images must be squares, their size is fit to the smaller dimension of the menu sector
        val hw = (if (horizontal) dimensions.heightPx else dimensions.widthPx) - 4 * AppDimensions.SMALL_SPACING
        for (menuOptionName in menuOptions.keys) {
            val menuOption = menuOptions[menuOptionName]
            if (menuOption != null) {
                val showOption = menuOption.isAllowedMenuItem()
                        && (!menuOption.isHiddenMenuItem() || (limitedTo.indexOf(menuOptionName) >= 0))
                val imageView = ImageView(menuOption.icon).apply {
                    fitWidth = hw
                    fitHeight = hw
                }
                val tooltip = Tooltip(menuOption.item.label() + " [" + menuOption.item.description() + "]").apply {
                    font = AppFonts.p
                }
                Tooltip.install(imageView, tooltip)  // the menu tooltip will be installed for all ui complexities

                if (showOption) {
                    val menuIcon = StackPane(imageView).apply {
                        border = menuBorder
                        background = menuBackground
                        if (menuOptionName != selectedOption) {
                            cursor = Cursor.HAND
                            onMouseEntered = { background = menuBackgroundHover }
                            onMouseExited = { background = menuBackground }
                            onMouseClicked = {
                                val floatingEvent = Event(id = -1, type = EventType.MENU_EVENT, name = menuOption.item.name(),
                                    uid = uid, sourceItem = menuOption.item)
                                handleMenuEvent(floatingEvent)
                            }
                        } else {
                            background = menuBackgroundHover
                        }
                    }
                    menuIcons.add(menuIcon)
                }
            }
        }
        val menuPane = if (horizontal) HBox(*menuIcons.toTypedArray()).apply { alignment = Pos.CENTER }
                       else VBox(*menuIcons.toTypedArray()).apply { alignment = Pos.CENTER }
        return menuPane.apply { background = Sector.sectorBackground }
    }

    fun handleStatisticsMenuEvent(event: Event): Boolean {
        val permissionString = if (event.sourceItem.isValid())
            event.sourceItem.nodeReadPermissions()
        else
            item.getChild(event.name)?.nodeReadPermissions() ?: ""
        val isAllowedAction = User.singleton().isAllowedItem(permissionString)
        if (isAllowedAction) {
            when (event.name) {
                // forms (menu actions)
                "person",
                "boat",
                "destination",
                "water" -> UIProviderFactory.displayRanking(event)
                else -> return false
            }
            return true
        }
        else {
            ViewBuilder.singleton().show(ViewBuilder.StageType.MESSAGE,
                VBox(AppDimensions.REGULAR_SPACING,
                    AppLabel(I18n.singleton().t("QJrL6O|Forbidden"),
                        event.sourceItem, AppFonts.h3.size),
                    AppLabel(I18n.singleton().t("Q9FnS3|I°m afraid action °%1° i...", event.name),
                        event.sourceItem)))
            return false
        }
    }

    fun handleListsMenuEvent(event: Event): Boolean {
        val permissionString = if (event.sourceItem.isValid())
            event.sourceItem.nodeReadPermissions()
        else
            item.getChild(event.name)?.nodeReadPermissions() ?: ""
        val isAllowedAction = User.singleton().isAllowedItem(permissionString)
        if (isAllowedAction) {
            when (event.name) {
                // forms (menu actions)
                "trips",
                "damages",
                "reservations",
                "messages" -> UIProviderFactory.displayList(event)
                else -> return false
            }
            return true
        }
        else {
            ViewBuilder.singleton().show(ViewBuilder.StageType.MESSAGE,
                VBox(AppDimensions.REGULAR_SPACING,
                    AppLabel(I18n.singleton().t("QJrL6O|Forbidden"),
                        event.sourceItem, AppFonts.h3.size),
                    AppLabel(I18n.singleton().t("Q9FnS3|I°m afraid action °%1° i...", event.name),
                        event.sourceItem)))
            return false
        }
    }

    fun handleClientMenuEvent(event: Event): Boolean {
        val permissionString = if (event.sourceItem.isValid())
                                   event.sourceItem.nodeReadPermissions()
                               else
                                   item.getChild(event.name)?.nodeReadPermissions() ?: ""
        val isAllowedAction = User.singleton().isAllowedItem(permissionString)
        if (isAllowedAction) {
            val formHandler = FormHandler.singleton()
            when (event.name) {
                // forms (menu actions)
                "enterTrip" -> formHandler.enterTrip(event)
                "endTrip" -> formHandler.endTrip(event)
                "editTrip" -> formHandler.editTrip(event)
                "cancelTrip" -> formHandler.cancelTrip(event)
                "reportDamage" -> formHandler.reportDamage(event)
                "requestReservation" -> formHandler.requestReservation(event)
                "sendMessage" -> formHandler.sendMessage(event)
                "displayDetails" -> UIProviderFactory.displayDetails(event)
                "displayList" -> UIProviderFactory.displayList(event)
                "displayRanking" -> UIProviderFactory.displayRanking(event)
                "editPreferences" -> formHandler.editPreferences(event)
                "runConverter" -> UIProviderFactory.openConverter()
            }
            return true
        }
        else {
            ViewBuilder.singleton().show(ViewBuilder.StageType.MESSAGE,
                VBox(AppDimensions.REGULAR_SPACING,
                    AppLabel(I18n.singleton().t("QJrL6O|Forbidden"),
                        item = event.sourceItem, AppFonts.h3.size),
                    AppLabel(
                        I18n.singleton().t("Q9FnS3|I°m afraid action °%1° i...", event.name),
                        item = event.sourceItem, AppFonts.p.size
                    )
                ))
            return false
        }
    }

    fun handleMenuEvent(event: Event): Boolean {
        return if (!event.sourceItem.isValid() || (event.sourceItem.parent().name() == "client"))
            handleClientMenuEvent(event)
        else if (event.sourceItem.parent().name() == "statistics")
            handleStatisticsMenuEvent(event)
        else if (event.sourceItem.parent().name() == "lists")
            handleListsMenuEvent(event)
        else
            false
    }

    override fun handleEvent(event: Event): Boolean {
        if ((event.type == EventType.API_EVENT) &&
            (event.name == "sessionStarted")) {
            host?.update()
            return true
        } else if (event.type == EventType.MENU_EVENT) {
            return handleMenuEvent(event)
        }
        return false
    }

    companion object {
        val menuInsets = Insets(AppDimensions.SMALL_SPACING)
        val menuBackground = Background(BackgroundFill(
            AppColours.background_body, CornerRadii.EMPTY, menuInsets
        ))
        val menuBackgroundHover = Background(BackgroundFill(
            AppColours.background_form_input_hover, CornerRadii.EMPTY, menuInsets
        ))
        val menuBorder = Border(BorderStroke(
            AppColours.background_body, BorderStrokeStyle.SOLID,
            CornerRadii.EMPTY, BorderWidths(0.0), menuInsets
        ))
    }

}