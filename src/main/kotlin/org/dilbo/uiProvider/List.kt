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
import javafx.scene.image.Image
import javafx.scene.layout.Pane
import javafx.scene.layout.VBox
import org.dilbo.core.AssetInfos
import org.dilbo.core.UIProviderFactory
import org.dilbo.storage.ResProvider
import org.tfyh.control.Event
import org.tfyh.control.EventHandlerIF
import org.tfyh.control.EventType
import org.tfyh.control.EventQueue
import org.tfyh.data.*
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.*
import java.io.ByteArrayInputStream
import kotlin.Boolean
import kotlin.Exception
import kotlin.String
import kotlin.apply
import kotlin.collections.List
import kotlin.collections.MutableList
import kotlin.collections.MutableMap
import kotlin.collections.emptyList
import kotlin.collections.mutableListOf
import kotlin.collections.mutableMapOf
import kotlin.collections.removeAll
import kotlin.collections.set
import kotlin.collections.sortedWith
import kotlin.collections.toList
import kotlin.collections.toMutableList
import kotlin.collections.toTypedArray
import kotlin.text.isNotEmpty
import kotlin.text.split
import kotlin.text.toDouble
import kotlin.text.toInt

/**
 * Provide a list of data, e.g. the open trips.
 */
class List(val item: Item, val dimensions: ViewBuilder.Dimensions): UIProviderIF, EventHandlerIF {

    private val optionsMap: MutableMap<String, String> = mutableMapOf()
    private val tableName = item.getChild("table")?.valueStr() ?: "_noTable_"
    private val header = appLabel(item.label(), item, AppFonts.h2)
    private val collapsed = mutableListOf<String>()

    private val listPane = VBox().apply {
        border = AppColours.borderNone()
        background = AppColours.backgroundTransparent()
    }

    private val scrollPane = ScrollPane(listPane).apply {
        border = AppColours.borderNone()
        background = AppColours.backgroundTransparent()
        hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
        vbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
        isPannable = true
    }
    private val listView = VBox(header, scrollPane)


    init {
        val options = item.getChild("options")?.valueStr()?.split(";") ?: mutableListOf()
        for (option in options)
            if (option.isNotEmpty())
                optionsMap[option.split("=")[0]] = option.split("=")[1]
    }

    override fun toString() = "List " + item.name() + "@" + item.path()

    /**
     * Build a list according to the provider settings.
     */
    fun buildList() : List<ListItem> {

        val tableName = item.getChild("table")?.valueStr() ?: return emptyList()
        val template = item.getChild("template")?.valueStr() ?: return emptyList()

        // select the rows
        val config = Config.singleton()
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
                    val uuid = if (tableName == "assets") row["uuid"] else row["asset_uuid"]
                    val assetInfo = assetInfos[uuid?.substring(0, 11) ?: ""]
                    if ((uuid != null) && (assetInfo.places >= 0)) {
                        row["places"] = assetInfo.places.toString()
                        when (statusFilter) {
                            "available" -> if (assetInfo.available) buildIt.add(row)
                            "damaged" -> if (assetInfo.damaged) buildIt.add(row)
                            "booked" -> if (assetInfo.booked) buildIt.add(row)
                            "onthewater" -> if (assetInfo.away) buildIt.add(row)
                        }
                    }
                }
                buildIt
            }
            else selected.toMutableList()

        // sort
        val sort = optionsMap["sort"] ?: ""
        val recordItem = config.getItem(".tables.$tableName")
        val sorted: List<MutableMap<String, String>> =
            if (sort.isNotEmpty()) {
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
            } else
                filtered

        // build new list
        val listElements = mutableListOf<ListItem>()
        val groupBy = optionsMap["groupBy"] ?: ""
        var lastGroup = ""
        val resProvider = ResProvider.singleton()
        val noneIcon =
            Image(ByteArrayInputStream(resProvider.getDrawable("none.png")))
        val notSynchedIcon =
            Image(ByteArrayInputStream(resProvider.getDrawable("record_not_synched.png")))

        var even = false
        var collapsedGroup = false
        for (element in sorted) {
            val elementUuid = if (tableName == "assets") element["uuid"] else element["asset_uuid"]
            val elementShortUuid = elementUuid?.substring(0, 11) ?: ""
            val elementUid = element["uid"] ?: "?uid?"
            val elementModified = (element["modified"] ?: "0").toDouble()
            val group = element[groupBy] ?: ""
            // add grouping bar
            if (group != lastGroup) {
                listElements.add(
                    ListItem(group, noneIcon, group, item,
                        headerRow = true, evenRow = false, endIcon = if (elementModified > 1.0) noneIcon else notSynchedIcon)
                )
                lastGroup = group
                even = false
                collapsedGroup = collapsed.contains(group)
            }
            // add list element
            val icon = AssetInfos.singleton()[elementShortUuid].iconResource
            if (!collapsedGroup)
                listElements.add(
                    ListItem(elementUid, icon, UIProviderFactory.fill(template, element), this.item,
                         headerRow = false, evenRow = even,
                        endIcon = if (elementModified > 0) noneIcon else notSynchedIcon)
            )
            even = !even
        }
        return listElements.toList()
    }

    override fun handleEvent(event: Event): Boolean {
        // Data change, either a backing table or the asset-information list
        if (event.type == EventType.DATA_EVENT) {
            if (
                (event.sourceItem.name() == tableName) // usual case
                || (event.name == "assetInfosRebuilt") // for open sessions
                ) {
                Platform.runLater { buildPane() }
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
                // typically an event triggered by a list item
                if (event.name == "click") {
                    val indices = Indices.singleton()
                    val tableName = indices.getTableForUid(event.uid)
                    when (tableName) {
                        "assets" -> EventQueue.append(type = EventType.MENU_EVENT, name = "enterTrip", uid = event.uid)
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

    fun buildPane() {
        val listItems = mutableListOf<Pane>()
        val list = buildList()
        for (element in list)
            listItems.add(element.build().apply {
                prefWidth = dimensions.widthPx - 2 * AppDimensions.REGULAR_SPACING
            })
        listPane.children.removeAll { true }
        listPane.children.addAll(*listItems.toTypedArray())
    }

    override fun build(): Pane {
        buildPane()
        return listView.apply {
            prefWidth = dimensions.widthPx.toDouble()
            border = AppColours.borderNone()
            background = AppColours.backgroundTransparent()
        }
    }

}