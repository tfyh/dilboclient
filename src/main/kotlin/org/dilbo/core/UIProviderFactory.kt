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

import io.ktor.client.*
import javafx.scene.control.ScrollPane
import javafx.scene.layout.Border
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import org.dilbo.storage.ResProvider
import org.dilbo.uiProvider.*
import org.dilbo.uiProvider.ListView
import org.tfyh.api.ApiHandler
import org.tfyh.control.Event
import org.tfyh.data.*
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.*
import org.tfyh.jfx.ui.ViewBuilder.Dimensions
import org.tfyh.util.I18n
import org.tfyh.util.Language
import org.tfyh.util.User

class UIProviderFactory: UIProviderFactoryIF {


    companion object {

        private var httpClient = HttpClient()
        fun setHttpClient(httpClient: HttpClient) { this.httpClient = httpClient }

        // STATIC FUNCTIONS FOR TEXT FORMATTING
        // ====================================
        /**
         * Fill a template string with available values. Use the uid to get the row's definition.
         */
        fun fill(template: String, row: Map<String, String>): String {

            val config = Config.singleton()
            var filled = template.replace("~\\", "\n")

            // check special text
            filled = filled.replace("{welcomeMessage}", ApiHandler.singleton().getWelcomeMessage())

            // check for configuration path elements, whether a replacement is requested
            var c1 = filled.indexOf ("{.")
            var c2 = filled.indexOf ("}", c1)
            while ((c1 >= 0) && (c2 >= 0)) {
                val configPath = filled.substring (c1 + 1, c2)
                val configItem = config.getItem(configPath)
                if (configItem.isValid()) {
                    filled = filled.substring(0, c1) + configItem.valueStr() + filled.substring(c2 + 1)
                    c2 = 0
                }
                c1 = filled.indexOf("{.", c2)
                c2 = filled.indexOf("}", c1)
            }

            // check for row fields next, whether a replacement is requested
            if (row.isEmpty())
                return filled
            val uid = row["uid"] ?:
                return filled
            val tableName = Indices.singleton().getTableForUid(uid)
            val recordItem = config.getItem(".tables.$tableName")
            if (!recordItem.isValid())
                return filled
            val record = Record(recordItem)
            record.parse(row, language = Language.CSV)

            for (key in row.keys) {
                val search = "{$key}"
                if (filled.indexOf(search) >= 0) {
                    val columnItem = recordItem.getChild(key)
                    val toDisplay =
                        if (columnItem != null)
                            record.valueToDisplay(columnItem, config.language())
                        else
                            ""
                    filled = filled.replace(search, toDisplay)
                }
            }
            return filled
        }

        // LIST DISPLAY
        // ============
        fun displayList(event: Event) {
            val viewBuilder = ViewBuilder.singleton()
            val listToShow = Lists(event.sourceItem,
                viewBuilder.getStageDimensions(ViewBuilder.StageType.LISTS))
            listToShow.listType = try {
                Lists.ListType.valueOf(event.name.uppercase())
            } catch (_: IllegalArgumentException) {
                Lists.ListType.TRIPS
            }
            viewBuilder.show(ViewBuilder.StageType.LISTS, listToShow.build())
        }

        // RANKING DISPLAY
        // ===============
        fun displayRanking(event: Event) {
            val viewBuilder = ViewBuilder.singleton()
            val statistics = Statistics(event.sourceItem, viewBuilder.getStageDimensions(ViewBuilder.StageType.STATISTICS))
            statistics.statisticsType = try {
                Statistics.StatisticsType.valueOf(event.name.uppercase())
            } catch (_: IllegalArgumentException) {
                Statistics.StatisticsType.PERSON
            }
            viewBuilder.show(ViewBuilder.StageType.STATISTICS, statistics.build())
        }

        // DETAILS DISPLAY
        // ===============
        /**
         * Display the details for a record in the modal. This does not depend on trigger source.
         */
        fun displayDetails(event: Event) {

            val uid = event.uid
            val db = DataBase.singleton()
            val indices = Indices.singleton()
            val tableName = indices.getTableForUid(uid)
            val row = db.select(tableName,
                Table.Selector(fieldName = "uid", compare = Table.Comparison.EQUAL, filter = uid),
                1).getOrNull(0) ?: mutableMapOf()

            val viewBuilder = ViewBuilder.singleton()
            val modalWidth = viewBuilder.getStageDimensions(ViewBuilder.StageType.MESSAGE).widthPx
            val config = Config.singleton()
            val recordItem = config.getItem(".tables.$tableName")
            if (recordItem.isValid()) {

                val record = Record(recordItem)
                record.parse(row, Language.CSV)

                val heading = AppLabel(recordItem.label() + ": " + record.recordToTemplate("name"),
                    recordItem, AppFonts.h2.size).apply {
                        border = Border(AppColours.textBorderStroke())
                }
                val details = mutableListOf<HBox>()
                var i =0
                for (field in recordItem.getChildren()) {
                    if (!ParserConstraints.isEmpty(record.value(field.name()),
                            field.type().parser())) {
                        val toShow =
                            if ((field.name() != "uuid") && (field.name() != "uid"))
                                record.valueToDisplay(field, config.language())
                            else
                                record.formatValue(field, config.language())
                        val fieldLabel = AppLabel("~*" + field.label() + "*~", field)
                        fieldLabel.prefWidth = modalWidth * 0.4
                        val valueLabel = AppLabel(toShow, Config.singleton().invalidItem)
                        HBox.setHgrow(valueLabel, Priority.ALWAYS)
                        val detail = HBox(fieldLabel, valueLabel).apply {
                            prefWidth = modalWidth.toDouble()
                            background = AppColours.background(
                                if ((i % 2) == 1) AppColours.background_table_even_rows
                                else AppColours.background_body)
                        }
                        details.add(detail)
                        i++
                    }
                }

                val detailsPane = ScrollPane(VBox(AppDimensions.SMALL_SPACING, *details.toTypedArray())).apply {
                    vbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
                    hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
                    isPannable = true
                    border = AppColours.borderNone()
                    background = Sector.sectorBackground
                    prefWidth = modalWidth.toDouble()
                }
                val content = VBox(heading, detailsPane)
                viewBuilder.show(ViewBuilder.StageType.MESSAGE, content)

            }
        }

        /**
         * Get a summary of the current dilbo installation for display in the dialogue
         */
        fun dilboAbout(): String {
            val config = Config.singleton()
            val appURL = config.appUrl
            val appVersion = config.appVersion
            val language = config.language()
            val localFilePath = config.localFilePath
            return "the digital logbook for rowing and canoeing~\\" +
                    "\u00a9 $appURL~\\" +
                    "version: $appVersion~\\" +
                    "language: $language~\\" +
                    "local file path: $localFilePath~\\"
        }
    }

    /**
     * get the provider instance for a sector using the given configuration item
     */
    override fun getProvider(item: Item, dimensions: Dimensions, host: Sector): UIProviderIF {

        if (item == Config.singleton().invalidItem)
            Warning(item, "-???-")

        val config = Config.singleton()
        val providerName = item.value()
        val providerItem = config.getItem(".ui.providers.$providerName")
        val type: String = providerItem.getChild("type")?.valueCsv() ?: "noProvider"

        val menuItem = config.getItem(".access.menus.client")
        val permissionsString: String = item.getChild("permissions")?.valueStr() ?: "anonymous"
        val isDisplayAllowed = User.singleton().isAllowedItem(permissionsString)

        return if (!isDisplayAllowed) {
            val message = if (User.singleton().userId() > 0)
                I18n.singleton().t("aJAUJg|Sorry, no access to °%1°", item.label())
            else ""
            Warning(item, message)
        } else when (type) {
            "menu" -> Menu(menuItem, dimensions, ResProvider.singleton(), host)
            "list" -> ListView(providerItem, dimensions)
            "statistics" -> Statistics(providerItem, dimensions)
            "clock" -> Clock(providerItem, dimensions)
            "apiStatus" -> ApiStatus(providerItem, dimensions)
            "textView" -> TextView(providerItem)
            "imageView" -> ResourceImage(providerItem, dimensions)
            "noProvider" -> Warning(item, I18n.singleton().t(
                "no content provider defined for this sector."))
            else -> Warning(item, I18n.singleton().t(
                "Invalid content provider '%1' defined for this sector", type))
        }
    }

}
