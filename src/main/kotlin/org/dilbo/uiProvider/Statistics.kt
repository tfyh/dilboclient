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

import javafx.scene.control.ScrollPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.layout.VBox
import org.dilbo.storage.ResProvider
import org.tfyh.control.Logger
import org.tfyh.control.LoggerSeverity
import org.tfyh.data.Config
import org.tfyh.data.DataBase
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.jfx.ui.appLabel
import org.tfyh.util.I18n

class Statistics(val dimensions: ViewBuilder.Dimensions): UIProviderIF {

    enum class StatisticsType { PERSONS, BOATS, DESTINATIONS, WATERS }

    private var statisticsType: StatisticsType = StatisticsType.PERSONS
    private var sortOn: String = "row"
    private var ascending: Boolean = false
    private var statistics = mutableMapOf<String, MutableMap<String, Any>>()
    private val invalidItem = Config.singleton().invalidItem
    private val i18n = I18n.singleton()
    private var maxDistance : Double = 0.0

    private val header = appLabel("Ranking", invalidItem, AppFonts.h2)
    private val listPane = VBox(AppDimensions.SMALL_SPACING).apply {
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
    private val headerBox = VBox(header)
    private val statisticsView = VBox(headerBox, scrollPane)

    private val logger = Logger("Statistics")

    private fun addToPivotRecord(distance: Double, pivotRecord: MutableMap<String, Any>) {
        val count = (pivotRecord["count"] as Int? ?: 0) + 1
        pivotRecord["count"] = count
        val sum = (pivotRecord["sum"] as Double? ?: 0.0) + distance
        if (sum > maxDistance) maxDistance = sum
        pivotRecord["sum"] = sum
    }

    private fun gatherValues() {
        statistics.clear()
        maxDistance = 0.0
        val db = DataBase.singleton()
        val trips = db.getRecords("logbook")
        for (uid in trips.keys) {
            val trip = trips[uid]
            if (trip != null) {
                val distance = trip["distance"] as Double? ?: 0.0
                val pivotRowField = if (statisticsType == StatisticsType.BOATS) trip["boat"] as String? ?: ""
                                    else trip["destination"] as String? ?: ""
                val pivotRowListField = if (statisticsType == StatisticsType.PERSONS) trip["crew"] ?: arrayListOf<String>()
                                    else trip["waters"] ?: arrayListOf<String>()
                val pivotRowElementField = pivotRowListField as? ArrayList<*> ?: arrayListOf<String>()

                when (statisticsType) {
                    StatisticsType.PERSONS,
                    StatisticsType.WATERS -> {
                        for (element in pivotRowElementField) {
                            if (element is String) {
                                if (statistics[element] == null)
                                    statistics[element] = mutableMapOf()
                                val pivotRecord = statistics[element]
                                if (pivotRecord != null)
                                    addToPivotRecord(distance, pivotRecord)
                            }
                        }
                    }

                    StatisticsType.BOATS,
                    StatisticsType.DESTINATIONS -> {
                        val pivotRecord = statistics[pivotRowField]
                        if (pivotRecord != null)
                            addToPivotRecord(distance, pivotRecord)
                    }
                }
            }
        }
    }

    private fun sortedRecords(sortOn: String, ascending: Boolean = true): MutableList<MutableMap<String, Any>> {
        val records: MutableList<MutableMap<String, Any>> = mutableListOf()
        for (rowField in statistics.keys) {
            val record = statistics[rowField] ?: mutableMapOf()
            record["row"] = rowField
            records.add(record)
        }
        return try {
            if (ascending)
                when (sortOn) {
                    "row" -> records.sortedBy { it["row"] as String }
                    "distance" -> records.sortedBy { it["sum"] as Double }
                    "count" -> records.sortedBy { it["count"] as Int }
                    else -> records
                }.toMutableList()
            else
                when (sortOn) {
                    "row" -> records.sortedByDescending { it["row"] as String }
                    "distance" -> records.sortedByDescending { it["sum"] as Double }
                    "count" -> records.sortedByDescending { it["count"] as Int }
                    else -> records
                }.toMutableList()
            } catch (e: Exception) {
                logger.log(LoggerSeverity.WARNING,
                    "StatisticsData.sort()", "Exception while sorting by $sortOn: $e")
                records
            }
    }

    private fun sort(sortOn: String) {
        // TODO
    }

    private fun buildStatisticsHeader(widths: Array<Double>): HBox {
        val typeFieldName = statisticsType.name.lowercase()
        return HBox(AppDimensions.REGULAR_SPACING,
                    appLabel(typeFieldName, invalidItem, AppFonts.h3).
                        apply { prefWidth = widths[0]; onMouseClicked = { sort("person") } },
                    appLabel(i18n.t("distance"), invalidItem, AppFonts.h3).
                        apply { prefWidth = widths[1]; onMouseClicked = { sort("distance") } },
                    appLabel(i18n.t("km"), invalidItem, AppFonts.h3).
                        apply { prefWidth = widths[2]; onMouseClicked = { sort("distance") } },
                    appLabel(i18n.t("trips"), invalidItem, AppFonts.h3).
                        apply { prefWidth = widths[3]; onMouseClicked = { sort("count")  } }
                    )
    }

    private fun distanceBar(distance: Double, widthPx: Double): Pane {
        val bar = HBox().apply {
            background = AppColours.background(AppColours.background_table_header)
            prefWidth = (widthPx - 2 * AppDimensions.SMALL_SPACING) * distance / maxDistance
        }
        val spacer = HBox().apply {
            prefWidth = (widthPx - 2 * AppDimensions.SMALL_SPACING) * (1 - distance / maxDistance)
            background = AppColours.background(AppColours.background_body)
        }
        val barAndPadding = HBox(bar, spacer)
        barAndPadding.prefWidth = widthPx
        return barAndPadding
    }

    private fun buildStatisticsSingle(record: MutableMap<String, Any>,
                                      widths: Array<Double>): HBox {
        val rowField = record["row"] as String? ?: ""
        val sumField = record["sum"] as Double? ?: 0.0
        val countField = record["count"] as Int? ?: 0
        return HBox(AppDimensions.REGULAR_SPACING,
                    appLabel(rowField, invalidItem).
                        apply { prefWidth = widths[0] },
                    distanceBar(sumField, widths[1]),
                    appLabel(sumField.toString(), invalidItem, AppFonts.h3).
                        apply { prefWidth = widths[2] },
                    appLabel(countField.toString(), invalidItem, AppFonts.h3).
                        apply { prefWidth = widths[3] }
                    )
    }

    private fun buildPane() {
        gatherValues()
        val statisticsLines : MutableList<Pane> = mutableListOf()
        val widthToDistribute = dimensions.widthPx - // subtract 5 spacings for 4 element plus another one as buffer
                6 * AppDimensions.REGULAR_SPACING
        val widths: Array<Double> = arrayOf(
            widthToDistribute * 0.4, widthToDistribute * 0.3, widthToDistribute * 0.15, widthToDistribute * 0.15
        )
        headerBox.children.add(buildStatisticsHeader(widths))
        val sortedRecords = sortedRecords(sortOn, ascending)
        for (record in sortedRecords)
            statisticsLines.add(buildStatisticsSingle(record, widths))
        listPane.children.removeAll { true }
        listPane.children.addAll(*statisticsLines.toTypedArray())
    }

    /**
     * Compose the left hand context menu for the statistics type selection.
     */
    private fun menuItemSet(selectedOption: String): Pane {
        val modalDimensions = ViewBuilder.singleton().getStageDimensions(ViewBuilder.StageType.STATISTICS)
        val menu = Menu(Config.singleton().getItem(".access.menus.statistics"),
            ViewBuilder.Dimensions((modalDimensions.widthPx * 0.1).toInt(),modalDimensions.heightPx),
            ResProvider.singleton(), null)
        menu.setHorizontal(false)
        menu.setSelectedOption(selectedOption)
        return menu.build()
    }

    /**
     * Compose the form including the left hand context menu. The context menu options shall always start with the
     * selected menu option which will be deactivated.
     */
    fun statisticsAndMenu(selectedOption: String): Pane {
        buildPane()
        val statisticsPane = HBox(AppDimensions.REGULAR_SPACING,
            menuItemSet(selectedOption), statisticsView).
                            apply { prefWidth = dimensions.widthPx * 1.1 }
        return statisticsPane
    }

    override fun build(): Pane {
        return statisticsAndMenu(statisticsType.name.lowercase())
    }

}