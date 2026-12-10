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

import org.dilbo.storage.ResProvider
import org.dilbo.uiProvider.*
import org.tfyh.control.Event
import org.tfyh.data.Config
import org.tfyh.data.Item
import org.tfyh.jfx.ui.Sector
import org.tfyh.jfx.ui.UIProviderFactoryIF
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.jfx.ui.ViewBuilder.Dimensions
import org.tfyh.util.I18n
import org.tfyh.util.User

class UIProviderFactory: UIProviderFactoryIF {

    /**
     * Use the companion object functions to display a provider on a separate stage, like a modal or  a dialogue.
     */
    companion object {

        val viewBuilder = ViewBuilder.singleton()
        var splashScreen: SplashScreen? = null

        /**
         * Display a list of records, i.e. trips, damages, reservations, messages
         */
        fun displayList(event: Event) {
            val listToShow = Lists(event.sourceItem,
                viewBuilder.getStageDimensions(ViewBuilder.StageType.LISTS))
            listToShow.listType = try {
                Lists.ListType.valueOf(event.name.uppercase())
            } catch (_: IllegalArgumentException) {
                Lists.ListType.TRIPS
            }
            viewBuilder.show(ViewBuilder.StageType.LISTS, listToShow.build())
        }

        /**
         * Display a ranking of cumulated distance for persons, boats, destinations or waters
         */
        fun displayRanking(event: Event) {
            val statistics = Statistics(event.sourceItem, viewBuilder.getStageDimensions(ViewBuilder.StageType.STATISTICS))
            statistics.statisticsType = try {
                Statistics.StatisticsType.valueOf(event.name.uppercase())
            } catch (_: IllegalArgumentException) {
                Statistics.StatisticsType.PERSON
            }
            viewBuilder.show(ViewBuilder.StageType.STATISTICS, statistics.build())
        }

        /**
         * Display the details for a record in the modal. This does not depend on trigger source.
         */
        fun displayDetails(event: Event) {
            val detailsView = DetailsView(event.sourceItem, event.uid,
                viewBuilder.getStageDimensions(ViewBuilder.StageType.MESSAGE))
            ViewBuilder.singleton().show(ViewBuilder.StageType.MESSAGE, detailsView.build())
        }

        /**
         * Display the splash screen
         */
        fun displaySplash(w: Double, h: Double) {
            val splashScreen = SplashScreen(Config.singleton().invalidItem, w, h)
            this.splashScreen = splashScreen
            ViewBuilder.singleton().show(ViewBuilder.StageType.SPLASH, splashScreen.build())
        }

        /**
         * Replace the log line by the new one on the splash screen
         */
        fun logOnSplashScreen(message: String) {
            val splashScreen = this.splashScreen ?: return
            if (ViewBuilder.singleton().stage(ViewBuilder.StageType.SPLASH).isShowing) {
                splashScreen.splashScreenActivityText.value = message
            }
        }

        /**
         * Open the backup converter
         */
        fun openConverter() {
            val converter = Converter()
            ViewBuilder.singleton().show(ViewBuilder.StageType.MESSAGE, converter.build())
        }
    }

    /**
     * get the provider instance FOR A SECTOR using the given configuration item
     */
    override fun getProvider(item: Item, dimensions: Dimensions, host: Sector): UIProviderIF {

        val config = Config.singleton()
        if (!item.isValid())
            Warning(item, "-???-")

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
                "Bf5QcG|no content provider defi..."))
            else -> Warning(item, I18n.singleton().t(
                "IgraQV|Invalid content provider", type))
        }
    }

}
