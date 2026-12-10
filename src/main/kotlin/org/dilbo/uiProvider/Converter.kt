package org.dilbo.uiProvider

import javafx.beans.property.SimpleStringProperty
import javafx.geometry.Insets
import javafx.scene.Node
import javafx.scene.control.Button
import javafx.scene.control.ScrollPane
import javafx.scene.control.TextArea
import javafx.scene.image.ImageView
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.layout.VBox
import javafx.stage.FileChooser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.dilbo.converter.DilboBackupCreator
import org.dilbo.converter.EfaBackupParser
import org.tfyh.control.Event
import org.tfyh.control.EventHandlerIF
import org.tfyh.control.Logger
import org.tfyh.data.Config
import org.tfyh.data.Item
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.design.AppDrawables
import org.tfyh.jfx.design.AppFonts
import org.tfyh.jfx.ui.AppLabel
import org.tfyh.jfx.ui.UIProviderIF
import org.tfyh.jfx.ui.ViewBuilder
import java.io.File

/**
 * A view to select a backup to convert and show the conversion progress
 */
class Converter: EventHandlerIF, UIProviderIF {

    private val dimensions: ViewBuilder.Dimensions = ViewBuilder.singleton().getStageDimensions(ViewBuilder.StageType.MESSAGE)
    private val zipPathLabel = AppLabel("", Config.singleton().invalidItem, AppFonts.p.size)
    private val logText = SimpleStringProperty()
    private val logTextarea = TextArea().apply {
        isEditable = false
        textProperty().bindBidirectional(logText)
    }
    private val logPane = VBox(AppDimensions.SMALL_SPACING, logTextarea).apply {
        border = AppColours.borderNone()
        background = AppColours.backgroundTransparent()
    }
    private val scrollPane = ScrollPane(logPane).apply {
        border = AppColours.borderNone()
        background = AppColours.backgroundTransparent()
        hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
        vbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
        maxHeight = dimensions.heightPx.toDouble()
        isPannable = true
    }
    private val headerBox =
        HBox(
        AppDimensions.REGULAR_SPACING,ImageView( AppDrawables["app_logo.png"]).apply {
                fitHeight = 128.0
                fitWidth = 128.0
            },
            VBox(AppDimensions.REGULAR_SPACING, AppLabel("dilbo-converter",
                Config.singleton().invalidItem, AppFonts.h3.size),
                createFileChooserButton(),
                zipPathLabel
                )
    )

    private val efaBackupParser: EfaBackupParser = EfaBackupParser()
    private val dilboBackupCreator: DilboBackupCreator = DilboBackupCreator()

    override fun handleEvent(event: Event): Boolean {
        TODO("Not yet implemented")
    }

    override val item: Item
        get() = Config.singleton().invalidItem

    fun chooseFile(): File? {
        val fileChooser = FileChooser()
        fileChooser.title = "Choose backup file"
        fileChooser.extensionFilters.add(FileChooser.ExtensionFilter("Backup files", "*.zip"))
        fileChooser.initialDirectory = File(System.getProperty("user.dir"))
        val archive = fileChooser.showOpenDialog(null)
        if (archive == null) {
            logText.value += "\nBackup selection cancelled."
            return null
        }
        logText.value += "Backup selected: ${archive.canonicalPath}"
        return archive
    }

    suspend fun prepareRuleset(name: String) {
        efaBackupParser.readRuleset(name)
        efaBackupParser.setEfaFieldNames()
    }

    suspend fun parse(zipFile: File?) {
        if (zipFile != null) {
            efaBackupParser.parse(zipFile)
            efaBackupParser.mapEfaToDilbo()
            dilboBackupCreator.create(zipFile.parentFile.absolutePath)
        }
    }

    private fun createFileChooserButton(): Node {
        val chooserButton = Button("Choose File")
        chooserButton.setOnAction {
            val archive = chooseFile()
            CoroutineScope(Dispatchers.IO).launch {
                prepareRuleset("efa2dilbo")
                Logger.singleton().setConsole({
                    s -> logText.value += s + "\n"
                })
                parse(archive)
            }
        }
        return HBox(chooserButton).apply {
            padding = Insets(AppDimensions.SMALL_SPACING)
        }
    }

    override fun build(): Pane {
        return VBox(AppDimensions.REGULAR_SPACING, headerBox, scrollPane)
    }
}