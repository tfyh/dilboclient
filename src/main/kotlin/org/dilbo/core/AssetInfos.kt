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

import javafx.scene.image.Image
import org.dilbo.storage.ResProvider
import org.tfyh.control.Event
import org.tfyh.control.EventHandlerIF
import org.tfyh.data.Config
import org.tfyh.data.DataBase
import org.tfyh.data.Parser
import org.tfyh.data.ParserName
import org.tfyh.data.Table
import org.tfyh.util.Language
import org.tfyh.data.NoZoneDateTime
import org.tfyh.control.EventQueue
import org.tfyh.control.EventType
import java.io.ByteArrayInputStream

class AssetInfos: EventHandlerIF {


    companion object {

        val assetInfoTables = listOf("assets", "logbook", "damages", "reservations")
        private lateinit var iconNone: Image
        private lateinit var iconDamaged: Image
        private lateinit var iconBooked: Image
        private lateinit var iconOnTheWater: Image
        private lateinit var iconAvailable: Image
        private val instance = AssetInfos()
        fun singleton() = instance
        private fun initIcons(): Image {
            val resProvider = ResProvider.singleton()
            iconNone = Image(ByteArrayInputStream(resProvider.getDrawable("none.png")))
            iconDamaged = Image(ByteArrayInputStream(resProvider.getDrawable("boat_damaged.png")))
            iconBooked = Image(ByteArrayInputStream(resProvider.getDrawable("boat_booked.png")))
            iconOnTheWater = Image(ByteArrayInputStream(resProvider.getDrawable("boat_onthewater.png")))
            iconAvailable = Image(ByteArrayInputStream(resProvider.getDrawable("boat_available.png")))
            return iconNone
        }
    }

    data class AssetInfo(
        var baseStatus: String = "AVAILABLE",
        var hidden: Boolean = false, // reflects baseStatus == "HIDE"
        var unavailable: Boolean = false, // reflects baseStatus == "NOTAVAILABLE"
        var away: Boolean = false, // is set true, if an open trip exists with this asset
        var booked: Boolean = false, // is set true, if a reservation exists with this asset for now
        var bookedLater: Boolean = false, // is set true, if a future reservation exists with this asset
        var damaged: Boolean = false, // is set true, if unfixed damages of severity "NOTUSEABLE" exists with this asset
        var damagedUsable: Boolean = false, // is set true, if unfixed damages of any other severity exists with this asset
        var available: Boolean = false, // reflects baseStatus == "AVAILABLE" && !away && !booked && !damaged
        var iconResource: Image = initIcons(), // this wll provide the late initialisation of all icons
        var places: Int = -1 // collected from the first boat variant
    ) {
        override fun toString() = "$baseStatus with $places places" +
                (if (hidden) " (hidden)" else "") +
                (if (away) " away" else "") +
                (if (booked) " booked" else "") +
                (if (damaged) " damaged" else "") +
                (if (damagedUsable) " damaged-usable" else "")
    }

    // The list of compiled status information per asset. Uses the short uuid for index.
    private val assetInfoList: MutableMap<String, AssetInfo> = mutableMapOf()

    /**
     * Get the asset information if already created, or create an empty new one, if not yet existing.
     */
    private fun getOrCreateAssetInfo(uuid: String?): AssetInfo {
        if (uuid == null)
            return AssetInfo() // this will create an AssetInfo which is not attached to the
        // assetInfoList, i.e. which will be ignored.
        val shortUuid = uuid.substring(0, 11)
        val assetInfo = assetInfoList[shortUuid] ?: AssetInfo()
        assetInfoList[shortUuid] = assetInfo
        return assetInfo
    }


    /**
     * Collect the asset status for all assets by scanning the logbook, damages and reservations,
     * or update some asset information on the changed table.
     */
     fun build(changedTable: Table? = null) {

        val changedTableName = changedTable?.record?.item?.name() ?: ""
        val buildForAllTables = (changedTable == null)
        if (buildForAllTables) assetInfoList.clear()

        val db = DataBase.singleton()
        var selector: Table.Selector
        // damaged
        if (buildForAllTables || (changedTableName == "damages")) {
            selector = Table.Selector(
                children = mutableListOf(
                    Table.Selector("fixed", Table.Comparison.EQUAL, false),
                    Table.Selector("severity", Table.Comparison.EQUAL, "NOTUSEABLE")
                ), childrenAnd = true
            )
            val damaged = db.select("damages", selector)
            for (assetInfoUuid in assetInfoList.keys)
                assetInfoList[assetInfoUuid]?.damaged = false
            for (row in damaged)
                getOrCreateAssetInfo(row["asset_uuid"]).damaged = true
        }

        // damaged, but still usable
        if (buildForAllTables || (changedTableName == "damages")) {
            selector = Table.Selector(
                children = mutableListOf(
                    Table.Selector("fixed", Table.Comparison.EQUAL, false),
                    Table.Selector("severity", Table.Comparison.NOT_EQUAL, "NOTUSEABLE")
                ), childrenAnd = true
            )
            val usable = db.select("damages", selector)
            for (assetInfoUuid in assetInfoList.keys)
                assetInfoList[assetInfoUuid]?.damagedUsable = false
            for (row in usable)
                getOrCreateAssetInfo(row["asset_uuid"]).damagedUsable = true
        }

        // away on the water
        if (buildForAllTables || (changedTableName == "logbook")) {
            selector = Table.Selector("end", Table.Comparison.IS_EMPTY, "")
            val away = db.select("logbook", selector)
            for (assetInfoUuid in assetInfoList.keys)
                assetInfoList[assetInfoUuid]?.away = false
            for (row in away)
                getOrCreateAssetInfo(row["asset_uuid"]).away = true
        }

        // currently booked (always rebuild due to the change of "now")
        val now: NoZoneDateTime = NoZoneDateTime.now()
        selector = Table.Selector(
            children = mutableListOf(
                Table.Selector("start", Table.Comparison.LOWER_OR_EQUAL, now),
                Table.Selector("end", Table.Comparison.GREATER_OR_EQUAL, now)
            ), childrenAnd = true
        )
        val booked = db.select("reservations", selector)
        for (assetInfoUuid in assetInfoList.keys)
            assetInfoList[assetInfoUuid]?.booked = false
        for (row in booked)
            getOrCreateAssetInfo(row["asset_uuid"]).booked = true

        // with a future reservation (always rebuild due to the change of "now")
        selector = Table.Selector("start", Table.Comparison.GREATER_THAN, now)
        val bookedLater = db.select("reservations", selector)
        for (assetInfoUuid in assetInfoList.keys)
            assetInfoList[assetInfoUuid]?.bookedLater = false
        for (row in bookedLater)
            getOrCreateAssetInfo(row["asset_uuid"]).bookedLater = true

        // add all other assets, the icon, places and base status, remove invalid boat uuids
        val assets = db.select(
            "assets",
            Table.Selector("invalid_from", Table.Comparison.IS_EMPTY, "")
        )

        val boatVariants = Config.singleton().getItem(".catalogues.boat_variants")
        for (asset in assets) {
            val uuid = asset["uuid"]
            if (uuid != null) {
                // initialise the asset information, if not yet available
                val shortUuid = uuid.substring(0, 11)
                val assetInfo = assetInfoList[shortUuid] ?: AssetInfo()
                if (assetInfoList[shortUuid] == null)
                    assetInfoList[shortUuid] = assetInfo

                // set the asset status information
                assetInfo.baseStatus = (asset["base_status"] ?: "").ifEmpty {  "AVAILABLE" }
                assetInfo.unavailable = (assetInfo.baseStatus == "NOTAVAILABLE")
                assetInfo.hidden = (assetInfo.baseStatus == "HIDE")
                assetInfo.available =
                    (assetInfo.baseStatus == "AVAILABLE") && !assetInfo.away &&
                            !assetInfo.booked && !assetInfo.damaged

                // set the asset status icon
                assetInfo.iconResource =
                    if (assetInfo.damaged) iconDamaged
                    else if (assetInfo.booked) iconBooked
                    else if (assetInfo.away) iconOnTheWater
                    else iconAvailable

                // get the asset places by using the first of ita variant options
                val variantOptions = Parser.parse(
                    asset["variant_options"] ?: "",
                    ParserName.STRING_LIST, Language.CSV
                ) as List<*>
                val firstVariantName = (variantOptions.getOrNull(0) as String?) ?: ""
                assetInfo.places =
                    (boatVariants.getChild(firstVariantName)?.getChild("places")
                        ?.value() as Int?) ?: 0
            }
        }
        // create a new event on completion for Lists to listen to.
        EventQueue.append(type = EventType.DATA_EVENT, name = "assetInfosRebuilt",
            sourceItem = if (!buildForAllTables) changedTable.record.item else Config.singleton().invalidItem)
    }

    /**
     * Get the asset information for a single asset. If the uuid has no match, an empty
     * asset information is returned. It can be identified by the value of places = -1
     */
    operator fun get(uuid: String?): AssetInfo {
        return assetInfoList[uuid] ?: AssetInfo()
    }

    override fun handleEvent(event: Event): Boolean {
        if ((event.type != EventType.DATA_EVENT) || (event.name == "assetInfosRebuilt"))
            return false
        val table = DataBase.singleton().getTableOrNull(event.sourceItem.name()) ?: return false
        if ((assetInfoTables.indexOf(table.record.item.name()) >= 0)) {
            // rebuild all Asset information
            build(table)
        }
        return true
    }

}
