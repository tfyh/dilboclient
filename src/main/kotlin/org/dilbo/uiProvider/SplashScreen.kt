package org.dilbo.uiProvider

import javafx.beans.property.SimpleStringProperty
import javafx.geometry.Pos
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.Pane
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.scene.text.Text
import org.dilbo.storage.ResProvider
import org.tfyh.data.Item
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.ui.UIProviderIF
import java.io.ByteArrayInputStream

class SplashScreen(override val item: Item, val w: Double, val h: Double): UIProviderIF {

    val splashScreenActivityText = SimpleStringProperty(" ... ")
    var isSplashShowing = false

    val splashLogo = ImageView(
        Image(ByteArrayInputStream(ResProvider.singleton().drawables["app_logo.png"]))
    ).apply {
        fitWidth = 250.0
        fitHeight = 250.0
    }

    override fun build(): Pane {
        val activity = Text(splashScreenActivityText.value)
        activity.textProperty().bindBidirectional(splashScreenActivityText)
        val splashContent = VBox(AppDimensions.REGULAR_SPACING, splashLogo, activity).apply {
            alignment = Pos.CENTER
        }
        isSplashShowing = true
        return StackPane(splashContent).apply {
            alignment = Pos.CENTER
            prefWidth = w
            prefHeight = h
        }
    }
}