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
import javafx.scene.control.ScrollPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.layout.VBox
import org.dilbo.core.AssetInfos
import org.dilbo.core.UIProviderFactory
import org.tfyh.control.*
import org.tfyh.data.*
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppDrawables
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.AppLabel
import org.tfyh.jfx.ui.ListItem
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.util.I18n
import org.tfyh.util.Language
import kotlin.collections.List
import kotlin.collections.MutableList
import kotlin.collections.MutableMap
import kotlin.collections.mutableListOf
import kotlin.collections.mutableMapOf
import kotlin.collections.set
import kotlin.collections.sortedWith
import kotlin.collections.toList
import kotlin.collections.toMutableList
import kotlin.text.isNotEmpty
import kotlin.text.isNullOrEmpty
import kotlin.text.split
import kotlin.text.substring
import kotlin.text.toDouble
import kotlin.text.toInt

/**
 * Provide a list of data, e.g. the open trips.
 */
class ListView(override val item: Item, val dimensions: ViewBuilder.Dimensions): UIProviderIF, EventHandlerIF {

    private val optionsMap: MutableMap<String, String> = mutableMapOf()
    private val tableName = item.getChild("table")?.valueStr() ?: "_noTable_"
    private val header = AppLabel(item.label(), item, AppFonts.h2.size)
    private val collapsed = mutableListOf<String>()
    private val listItemWidth = dimensions.widthPx.toDouble() - 2 * AppDimensions.SMALL_SPACING

    // the listPane holds the listItems
    private val listPane = VBox().apply {
        border = AppColours.borderNone()
        background = AppColours.backgroundTransparent()
    }
    // the scrollPane holds the listPane
    private val scrollPane = ScrollPane(listPane).apply {
        border = AppColours.borderNone()
        background = AppColours.backgroundTransparent()
        hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
        vbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
        isPannable = true
    }
    // and the listView puts a fixed headline on top of it.
    private val listView = VBox(header, scrollPane)

    // building process helpers
    var lastGroup = ""
    var even = false
    var collapsedGroup = false
    var listItemIndex = 0


    init {
        val options = item.getChild("options")?.valueStr()?.split(";") ?: mutableListOf()
        for (option in options)
            if (option.isNotEmpty())
                optionsMap[option.split("=")[0]] = option.split("=")[1]
    }

    override fun toString() = "List " + item.name() + "@" + item.path()

    /**
     * Select the rows to display according to the given filter within the optionsMap
     * @return the list of sorted rows.
     */
    private fun selectRows(): List<MutableMap<String, String>> {
        val timestamp = PM.start("List.selectRows() $this select")
        val dbc = DataBase.singleton()
        val selected = dbc.selectByMatch(tableName, optionsMap)
        // apply the asset status filter
        val assetInfos = AssetInfos.singleton()
        val statusFilter = optionsMap["asset_status"] ?: // for the available/damaged boats list
        (if (optionsMap["end"] == "") "onthewater" else "") // for the open trips list
        val filtered: MutableList<MutableMap<String, String>> =
            if (statusFilter.isNotEmpty()) {
                val buildIt = mutableListOf<MutableMap<String, String>>()
                for (row in selected) {
                    // rows are by default visible. THe status below is used to hide unavailable boats
                    val uuid = if (tableName == "assets") row["uuid"] else row["asset_uuid"]
                    val assetInfo = assetInfos[uuid?.substring(0, 11) ?: ""]
                    if ((uuid != null) && (assetInfo.places >= 0)) {
                        row["places"] = assetInfo.places.toString()
                        when (statusFilter) {
                            "available" ->
                                if ((assetInfo.baseStatus != "NOTAVAILABLE") && (assetInfo.baseStatus != "HIDDEN"))
                                    buildIt.add(row)
                            // the list of available boats shows all boats, for those unavailable it indicates the
                            // unavailability status
                            "damaged" -> if (assetInfo.damaged) buildIt.add(row)
                            // boats which are currently booked may have more bookings in the reservations list
                            // filter the open ones
                            "booked" -> if (assetInfo.booked) {
                                val start = Parser.parse(row["start"] ?: "", ParserName.DATETIME, Language.CSV) as NoZoneDateTime
                                val end = Parser.parse(row["end"] ?: "", ParserName.DATETIME, Language.CSV) as NoZoneDateTime
                                val now = NoZoneDateTime.now().microtime()
                                if ((start.microtime() < now) && (end.microtime() > now))
                                    buildIt.add(row)
                            }
                            "onthewater" -> if (assetInfo.away) buildIt.add(row)
                        }
                    }
                }
                buildIt
            }
            else selected.toMutableList()
        timestamp?.end()
        return filtered.toList()
    }

    /**
     * Sort the rows of the list if the optionsMap sort parameter is not null or empty according to the default sorting
     * of the list's table: for assets 1. places, 2. name, for logbook: 1. start, 2. number all other 1. name, 2. number.
     * All ascending.
     */
    private fun sortRows(filtered: List<MutableMap<String, String>>): List<MutableMap<String, String>> {
        if (optionsMap["sort"].isNullOrEmpty())
            return filtered
        val timestamp = PM.start("List.buildList() $this sort")
        val recordItem = Config.singleton().getItem(".tables.$tableName")
        val sorted: List<MutableMap<String, String>> =
            when (tableName) {
                "assets" -> {
                    filtered.sortedWith(compareBy(
                        {
                            try { (it["places"]?.toInt() ?: 0) }
                            catch (_: Exception) { 0 }
                        },
                        { it["name"] ?: "no-name" }))
                }
                "logbook" -> Table.sortRows("start.number", filtered, recordItem)
                else -> Table.sortRows("name.number", filtered, recordItem)
            }
        timestamp?.end()
        return sorted
    }

    /**
     * Add an element to the list or modify respectively keep it unchanged if existing. Use the template for text
     * display. If a list is grouped, add or retain the grouping headers.
     * @param groupBy the name of the row field by which the groups shall be built. The rows must be sorted to
     * have consecutive group blocks.
     * @param row the row to be displayed as list item in the list
     * @param template the template for the text to be displayed
     */
    fun addOrModifyElement(groupBy: String, row: MutableMap<String,String>,
                           template: String) {
        val uuid = if (tableName == "assets") row["uuid"] else row["asset_uuid"]
        val shortUuid = uuid?.substring(0, 11) ?: ""
        val uid = row["uid"] ?: "?elementUid"
        val modified = (row["modified"] ?: "0").toDouble()
        val group = row[groupBy] ?: ""
        val assetInformation = AssetInfos.singleton()[shortUuid]

        var nextListItemBox = if (listPane.children.size <= listItemIndex) null
            else listPane.children[listItemIndex] as ListItem.ListItemBox?

        // add or retain grouping bar. the group value is maintained in the uid field of the ListItemBox
        if (group != lastGroup) {
            if (nextListItemBox?.uid != group) {
                // the next list item is not the correct group header. Insert the
                val headerListItem = ListItem(group,
                        AppDrawables.emptyImage, group, item,
                        headerRow = true, evenRow = false,
                        endIcon = if (modified > 1.0) AppDrawables.emptyImage else AppDrawables["record_not_synched"],
                        boxWidth = listItemWidth)
                headerListItem.textColour.value = null
                listPane.children.add(listItemIndex, headerListItem.build())
            }
            lastGroup = group
            even = false
            collapsedGroup = collapsed.contains(group)
            // forward the listItemIndex, because the header is either inserted or kept
            listItemIndex++
        }

        // add list item
        // remove not matching list items. This may completely clear the remainder of the list
        var matched: Boolean
        do {
            nextListItemBox = if (listPane.children.size <= listItemIndex) null
                                else listPane.children[listItemIndex] as ListItem.ListItemBox?
            matched = (nextListItemBox?.uid == uid)
            if (!matched && (nextListItemBox != null))
                listPane.children.remove(nextListItemBox)
        } while (!matched && (listPane.children.size > listItemIndex))

        // add or keep the next list item
        val frontIcon = assetInformation.iconResource
        val listItemText = UIProviderFactory.fill(template, row)
        val endIcon = if (modified > 0) AppDrawables.emptyImage else AppDrawables["record_not_synched.png"]
        val changed = (nextListItemBox?.listItem()?.frontIcon != assetInformation.iconResource) ||
                        (nextListItemBox.listItem().endIcon != endIcon) ||
                        (nextListItemBox.listItem().listItemText().textProperty().value != listItemText)
        if (!matched || changed) {
            // no match found, add the list item
            val listItem = ListItem(uid, frontIcon,
                listItemText, this.item,
                headerRow = false, evenRow = even,
                endIcon = if (modified > 0) AppDrawables.emptyImage else AppDrawables["record_not_synched.png"],
                boxWidth = listItemWidth)
            if (changed)
                listPane.children.remove(nextListItemBox)
            nextListItemBox = listItem.build() as ListItem.ListItemBox?
            listPane.children.add(listItemIndex, nextListItemBox)
        }

        // special case: disable unavailable boats in the available boats list
        val disabled = ((item.name() == "available_boats") && (frontIcon != AppDrawables.emptyImage))
        nextListItemBox?.listItem()?.hoverBorder?.value =
            if (disabled) AppColours.borderListItemHoverDisabled()
            else AppColours.borderListItemHover()
        nextListItemBox?.listItem()?.textColour?.value =
            if (disabled) AppColours.background_form_button_hover else null
        // hide collapsed group
        nextListItemBox?.managedProperty()?.bind(nextListItemBox.visibleProperty())
        nextListItemBox?.isVisible = (!collapsedGroup)

        // forward the listItem index and swap the row background colour
        listItemIndex++
        if (nextListItemBox?.isVisible ?: false)
            even = !even
    }

    /**
     * Build the list according to the provider settings.
     */
    fun buildList() {
        val timestamp = PM.start("List.buildList() $this")
        // select the rows
        val filtered = selectRows()
        // sort
        val sorted = sortRows(filtered)
        // (re-)build list
        val template = item.getChild("template")?.valueStr() ?: return
        val timestamp1 = PM.start("List.buildList() $this (re)build")
            val groupBy = optionsMap["groupBy"] ?: ""
        // reset the list helpers
        lastGroup = ""
        even = false
        collapsedGroup = false
        listItemIndex = 0
        for (row in sorted)
            addOrModifyElement(groupBy, row, template)
        while (listItemIndex < listPane.children.size)
            listPane.children.removeAt(listItemIndex)
        timestamp1?.end()
        timestamp?.end()
    }

    override fun handleEvent(event: Event): Boolean {
        // Data change, either a backing table or the asset-information list
        if (event.type == EventType.DATA_EVENT) {
            if (
                (event.sourceItem.name() == tableName) // usual case
                || (event.name == "assetInfosRebuilt") // for open sessions
                ) {
                Platform.runLater {
                    updateListItems()
                }
                return true
            }
        }
        // UI-event (click) is only relevant, if the source item is the item of this list
        else if ((event.type == EventType.UI_EVENT) && (event.sourceItem == item)) {
            if ((event.name == "collapse")) {
                val group = event.uid
                if (collapsed.indexOf(group) != -1)
                    collapsed.remove(group)
                else
                    collapsed.add(group)
                build()
                return true
            } else {
                val db = DataBase.singleton()
                val row = db.findByUid(event.uid)
                val table = db.tableOfFindBy()
                val uuid = if (table == "assets") row["uuid"] else row["asset_uuid"]
                val assetInformation = AssetInfos.singleton()[uuid?.substring(0,11)]

                // if the boat is not available, display the details of the unavailability cause
                if (event.name == "click") {
                    val indices = Indices.singleton()
                    val tableName = indices.getTableForUid(event.uid)
                    when (tableName) {
                        "assets" -> {
                            if (assetInformation.available)
                                EventQueue.append(type = EventType.MENU_EVENT, name = "enterTrip", uid = event.uid)
                            else
                                ViewBuilder.singleton().show(ViewBuilder.StageType.MESSAGE,
                                    HBox(AppLabel(
                                        I18n.singleton().t("The boat is currently unavailable: %1.",
                                            assetInformation.displayAs()), Config.singleton().invalidItem, AppFonts.h3.size)))
                        }
                        "logbook" -> EventQueue.append(type = EventType.MENU_EVENT, name = "endTrip", uid = event.uid)
                        // else includes by purpose damages and reservations
                        else -> EventQueue.append(type = EventType.MENU_EVENT, name = "displayDetails", uid = event.uid)
                    }
                    return true
                }
                else { // rightClick
                    UIProviderFactory.displayDetails(event)
                    return true
                }
            }
        }
        return false
    }

    fun updateListItems() {
        buildList()
    }

    override fun build(): Pane {
        updateListItems()
        return listView.apply {
            prefWidth = dimensions.widthPx.toDouble()
            border = AppColours.borderNone()
            background = AppColours.backgroundTransparent()
        }
    }

}