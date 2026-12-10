package org.dilbo.uiProvider

import javafx.scene.control.ScrollPane
import javafx.scene.layout.*
import org.tfyh.data.*
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.AppLabel
import org.tfyh.jfx.ui.Sector
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.util.Language

class DetailsView(override val item: Item, val uid: String, val dimensions: ViewBuilder.Dimensions): UIProviderIF {

    private val relativeNameWidth = 0.4
    private val expertFields = arrayOf("uid", "created_by", "created_on", "modified", "history")
    private val idFields = arrayOf("uid", "uuid")
    private val detailsPane: ScrollPane
    private val heading: AppLabel
    private val content = VBox()

    private val viewBuilder = ViewBuilder.singleton()
    private val modalWidth = viewBuilder.getStageDimensions(ViewBuilder.StageType.MESSAGE).widthPx
    private val tableName: String
    private val config = Config.singleton()

    fun detailsLine(field: Item, record: Record,  isEven: Boolean): HBox? {
        // check whether the detail shall be displayed
        val fName = field.name()
        val fParser = field.type().parser()
        val isEmpty = ParserConstraints.isEmpty(record.value(fName),fParser)
        val isExpert = expertFields.contains(fName)
        val isId = idFields.contains(fName)
        val isBoolean = fParser == ParserName.BOOLEAN
        if (isEmpty || isExpert || isBoolean)
            return null
        // get the value to display. Do not resolve ids
        val toShow =
            if (isId)
                record.formatValue(field, config.language())
            else
                record.valueToDisplay(field, config.language())
        // get the label
        val fieldLabel = AppLabel("~*" + field.label() + "*~", field)
        fieldLabel.prefWidth = modalWidth * relativeNameWidth
        fieldLabel.maxWidth = modalWidth * relativeNameWidth
        val valueLabel = AppLabel(toShow, Config.singleton().invalidItem)
        fieldLabel.prefWidth = modalWidth * (0.999 - relativeNameWidth)
        fieldLabel.maxWidth = modalWidth * (0.999 - relativeNameWidth)
        HBox.setHgrow(valueLabel, Priority.ALWAYS)
        // Compose the box
        return HBox(fieldLabel, valueLabel).apply {
            prefWidth = modalWidth.toDouble()
            background = AppColours.background(
                if (isEven) AppColours.background_table_even_rows
                else AppColours.background_body
            )
        }
    }

    init {

        val db = DataBase.singleton()
        val indices = Indices.singleton()
        tableName = indices.getTableForUid(uid)
        val row = db.select(
            tableName,
            Table.Selector(fieldName = "uid", compare = Table.Comparison.EQUAL, filter = uid),
            1
        ).getOrNull(0) ?: mutableMapOf()

        val details = mutableListOf<HBox>()
        val table = db.getTableOrNull(tableName)
        if (table != null) {
            val record = table.record
            record.parse(row, Language.CSV)
            heading = AppLabel(
                record.item.label() + ": " + record.recordToTemplate("name"),
                item, AppFonts.h2.size
            ).apply {
                border = Border(AppColours.textBorderStroke())
            }
            for (field in record.item.getChildren()) {
                val line = detailsLine(field, record, ((details.size % 2) == 1))
                if (line != null)
                    details.add(line)
            }
        } else
            heading = AppLabel("Invalid table name: $tableName", item, AppFonts.h2.size)

        detailsPane = ScrollPane(VBox(AppDimensions.SMALL_SPACING, *details.toTypedArray())).apply {
            vbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
            hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
            isPannable = true
            border = AppColours.borderNone()
            background = Sector.sectorBackground
            prefWidth = modalWidth.toDouble()
        }
    }

    override fun build(): Pane {
        content.children.clear()
        content.children.add(heading)
        content.children.add(detailsPane)
        return content
    }

}
