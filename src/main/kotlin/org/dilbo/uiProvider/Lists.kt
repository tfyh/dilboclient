package org.dilbo.uiProvider

import javafx.scene.control.ScrollPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import org.dilbo.core.UIProviderFactory
import org.dilbo.storage.ResProvider
import org.dilbo.uiProvider.Menu.Companion.menuBackground
import org.dilbo.uiProvider.Menu.Companion.menuBackgroundHover
import org.tfyh.control.EventQueue
import org.tfyh.control.EventType
import org.tfyh.control.Logger
import org.tfyh.control.LoggerSeverity
import org.tfyh.data.*
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.AppLabel
import org.tfyh.jfx.ui.StyledText
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.util.I18n
import org.tfyh.util.Language

class Lists(override val item: Item, val dimensions: ViewBuilder.Dimensions): UIProviderIF  {

    /**
     * Per list type an entry shall be displayed with three entry columns: number; start; reference [boat(trip, reservation, damage), amd
     * person (messages)] followed by the description. The template will be used for the description
     */
    enum class ListType(val title: String,
                        val template: String,
                        val tableName : String,
                        val numberField: String,
                        val startTimeField: String,
                        val uuidField: String,
                        val daysBack: Int) {
        TRIPS(I18n.singleton().t("Trips"),
            "{crew}: {destination}, {distance} km", "logbook",
            "number", "start", "asset_uuid", 20),
        DAMAGES(I18n.singleton().t("Damages"),
            "{severity}: {description}", "damages",
            "number", "reported_on", "asset_uuid", 90),
        MESSAGES(I18n.singleton().t("Messages"),
            "{subject}\n{body}", "messages",
            "number", "reported_on", "person_uuid", 30),
        RESERVATIONS(I18n.singleton().t("Reservations"),
            "{start} - {end}: {reason}. -> {contact}", "reservations",
            "number", "start", "asset_uuid", 10)
    }

    var listType: ListType = ListType.TRIPS
    private var sortOn: String = "number"
    private var ascending: Boolean = true
    private var records = mutableListOf<MutableMap<String, Any>>()
    private val invalidItem = Config.singleton().invalidItem
    private val i18n = I18n.singleton()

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
        maxHeight = dimensions.heightPx.toDouble()
    }
    private val headerBox = VBox()
    private val listsView = VBox(headerBox, scrollPane)

    private val logger = Logger("Lists")
    private val config = Config.singleton()

    private fun collectRecords() {
        val earliest = NoZoneDateTime.now().microtime() - (listType.daysBack * 24 * 3600)
        records.clear()
        val db = DataBase.singleton()
        val rows = db.getRows(listType.tableName)
        for (uid in rows.keys) {
            val row = rows[uid]
            if (row != null) {
                val number = Parser.parse(row[listType.numberField] ?: "0", ParserName.INT, Language.CSV)
                val start = Parser.parse(row[listType.startTimeField] ?: "", ParserName.DATETIME, Language.CSV)
                val startMicrotime = (start as NoZoneDateTime).microtime()
                val uuid = Parser.parse(row[listType.uuidField] ?: "", ParserName.STRING, Language.CSV) as String
                val personOrBoat = db.findByUuid(uuid)
                val personOrBoatTableName = db.tableOfFindBy()
                val personOrBoatTable = db.getTableOrNull(personOrBoatTableName)
                if ((personOrBoatTable != null) && (startMicrotime > earliest)) {
                    val recordForName = Record(personOrBoatTable.record.item)
                    val personOrBoatName = recordForName.rowToTemplate("name", personOrBoat)
                    records.add(mutableMapOf(
                        "uid" to (row["uid"] ?: ""),
                        "number" to number,
                        "startText" to Formatter.format(start, ParserName.DATETIME, config.language()),
                        "start" to startMicrotime,
                        "personOrBoat" to personOrBoatName,
                        "description" to StyledText.toStyled(UIProviderFactory.fill(listType.template, row))
                    ))
                }
            }
        }
    }

    private fun sortedRecords(sortOn: String, ascending: Boolean = true): MutableList<MutableMap<String, Any>> {
        return try {
            if (ascending)
                when (sortOn) {
                    "number" -> records.sortedBy { it["number"] as Int }
                    "start" -> records.sortedBy { it["start"] as Double }
                    "personOrBoat" -> records.sortedBy { it["personOrBoat"] as String }
                    else -> records
                }.toMutableList()
            else
                when (sortOn) {
                    "number" -> records.sortedByDescending { it["number"] as Int }
                    "start" -> records.sortedByDescending { it["start"] as Double }
                    "personOrBoat" -> records.sortedByDescending { it["personOrBoat"] as String }
                    else -> records
                }.toMutableList()
        } catch (e: Exception) {
            logger.log(LoggerSeverity.WARNING,
                "Lists.sort()", "Exception while sorting by $sortOn: $e")
            records
        }
    }

    private fun buildHeaderField(width: Double, sortOn: String, stackPane: StackPane) {
        stackPane.apply { prefWidth = width
            onMouseClicked = { buildPane(sortOn) }
            onMouseEntered = { background = menuBackgroundHover }
            onMouseExited = { background = menuBackground }
        }
    }

    private fun buildListsHeader(widths: Array<Double>): HBox {
        return HBox(AppDimensions.REGULAR_SPACING,
            StackPane(AppLabel("#", invalidItem, AppFonts.h3.size)).
            apply { buildHeaderField(widths[0], "number", this) },
            StackPane(AppLabel(i18n.t("start"), invalidItem, AppFonts.h3.size)).
            apply { buildHeaderField(widths[1], "start", this) },
            StackPane(AppLabel(i18n.t("person/boat"), invalidItem, AppFonts.h3.size)).
            apply { buildHeaderField(widths[2], "personOrBoat", this) },
            StackPane(AppLabel(i18n.t("description"), invalidItem, AppFonts.h3.size)).
            apply { prefWidth = widths[3] },
        )
    }

    /**
     * Create a single statistics line for display
     */
    private fun buildListsSingle(record: MutableMap<String, Any>,
                                 widths: Array<Double>): HBox {
        val numberField = StyledText.toStyled("~*${record["number"].toString()}*~")
        val startField = StyledText.toStyled(record["startText"] as String)
        val personOrBoatField = StyledText.toStyled(record["personOrBoat"].toString())
        val descriptionField = record["description"] as StyledText
        return HBox(AppDimensions.REGULAR_SPACING,numberField.apply { prefWidth = widths[0] },
            startField.apply { prefWidth = widths[1] },
            personOrBoatField.apply { prefWidth = widths[2] },
            descriptionField.apply { prefWidth = widths[3] }
        ).apply {
            border = AppColours.borderListItem()
            onMouseEntered = {
                border = AppColours.borderListItemHover()
            }
            onMouseExited = {
                border = AppColours.borderListItem()
            }
            onMouseClicked = {
                EventQueue.append(type = EventType.MENU_EVENT, name = "displayDetails", uid = record["uid"].toString())
            }
        }
    }

    /**
     * This builds and rebuilds the statistics Pane.
     */
    private fun buildPane(sortOn: String, ascending: Boolean? = null) {
        // toggle ascending if not given
        if ((ascending == null) && (this@Lists.sortOn == sortOn))
            this@Lists.ascending = !this@Lists.ascending
        this@Lists.sortOn = sortOn

        // compute field widths
        val widthToDistribute = dimensions.widthPx - // subtract 5 spacings for 4 element plus three more as buffer
                8 * AppDimensions.REGULAR_SPACING
        val widths: Array<Double> = arrayOf(
            widthToDistribute * 0.05,
            widthToDistribute * 0.15,
            widthToDistribute * 0.15,
            widthToDistribute * 0.65
        )

        // rebuild the header
        headerBox.children.removeAll { true }
        headerBox.children.add(AppLabel(
            listType.title + " (" + i18n.t("%1 days back only", listType.daysBack.toString()) + ")",
            invalidItem, AppFonts.h2.size))
        headerBox.children.add(buildListsHeader(widths))

        // rebuild the scroll pane
        val statisticsLines : MutableList<Pane> = mutableListOf()
        val sortedRecords = sortedRecords(this@Lists.sortOn, this@Lists.ascending)
        for (record in sortedRecords)
            statisticsLines.add(buildListsSingle(record, widths))
        listPane.children.removeAll { true }
        listPane.children.addAll(*statisticsLines.toTypedArray())
    }

    /**
     * Compose the left hand context menu for the statistics type selection.
     */
    private fun menuItemSet(selectedOption: String): Pane {
        val modalDimensions = ViewBuilder.singleton().getStageDimensions(ViewBuilder.StageType.LISTS)
        val menu = Menu(Config.singleton().getItem(".access.menus.lists"),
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
    fun listsAndMenu(selectedOption: String): Pane {
        collectRecords()
        buildPane("distance", false)
        val statisticsPane = HBox(AppDimensions.REGULAR_SPACING,
            menuItemSet(selectedOption), listsView).
        apply { prefWidth = dimensions.widthPx * 1.1 }
        return statisticsPane
    }

    override fun build(): Pane {
        return listsAndMenu(listType.name.lowercase())
    }
}