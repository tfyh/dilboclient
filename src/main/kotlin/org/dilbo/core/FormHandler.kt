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
import io.ktor.client.network.sockets.*
import io.ktor.client.plugins.*
import io.ktor.client.request.forms.*
import io.ktor.http.*
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import org.dilbo.storage.ResProvider
import org.dilbo.uiProvider.Menu
import org.tfyh.api.ApiHandler
import org.tfyh.control.Event
import org.tfyh.control.EventQueue
import org.tfyh.control.EventType
import org.tfyh.control.Logger
import org.tfyh.data.*
import org.tfyh.jfx.design.AppDimensions
import org.tfyh.jfx.ui.Form
import org.tfyh.jfx.ui.FormField
import org.tfyh.jfx.ui.StyledText
import org.tfyh.jfx.ui.ViewBuilder
import org.tfyh.jfx.ui.ViewBuilder.StageType
import org.tfyh.util.I18n
import org.tfyh.util.Language
import org.tfyh.util.User
import kotlin.time.Clock

class FormHandler private constructor() {

    val config = Config.singleton()
    val i18n = I18n.singleton()
    val logger = Logger.singleton()
    private var lang = config.language()
    private var recordItem: Item = config.invalidItem
    private var formDefinition: String = ""
    private lateinit var form : Form
    private lateinit var httpClient: HttpClient
    lateinit var postURL: String
    lateinit var postParameters: Parameters

    private var eventUid: String = ""
    private var eventRecord: Record = Record(config.invalidItem)
    private var eventTableName: String = eventRecord.item.name()

    companion object {
        private val instance = FormHandler()
        fun singleton() = instance
        fun getFormStageDimensions() = ViewBuilder.singleton().getStageDimensions(StageType.FORM)
    }

    fun setHttpClient(httpClient: HttpClient) { this.httpClient = httpClient }

    // ==============================
    // COMMON PRE- AND POSTPROCESSING
    // ==============================
    /**
     * Set the event context by retrieving the last event's uid from the event handler
     */
    private fun setEventContext(event: Event) {
        eventUid = event.uid
        val db = DataBase.singleton()
        val row = db.findByUid(event.uid)
        if (row.isNotEmpty()) {
            val tableRecord = config.getItem(".tables.${db.tableOfFindBy()}")
            eventRecord = Record(tableRecord)
            eventRecord.parse(row, Language.CSV, false)
            eventTableName = eventRecord.item.name()
        } else {
            eventRecord = Record(config.invalidItem)
            eventTableName = "[undefined]"
        }
        lang = config.language()
    }
    /**
     * Get the maximum number in a numbered table. Will filter on the sports year start for logbook
     * and workbook.
     */
    private fun getMaxNumber(tableName: String): Int {
        val db = DataBase.singleton()
        val where =
            if (tableName.contains("book"))
                Table.Selector(if (tableName == "workbook") "date" else  "start",
                    Table.Comparison.GREATER_OR_EQUAL,
                    DilboSettings.singleton().sportsYearStart()
                )
            else null
        val maxNumberRecords = db.select(tableName, where, 1, "-number")
        return try { maxNumberRecords.first()["number"]?.toInt() ?: 0 } catch (_: Exception) { 0 }
    }
    /**
     * Add the close form event and hide the form
     */
    private fun hideForm() {
        ViewBuilder.singleton().hide(StageType.FORM)
    }

    /**
     * split a field which contains a list into a set of fields, one per allowed entry
     */
    private fun splitCrewField(presets: MutableMap<String, String>) {
        val listFieldName = "crew"
        val list = Parser.parse(presets[listFieldName] ?: "", ParserName.STRING_LIST, Language.CSV) as List<*>
        for (i in list.indices)
            presets["$listFieldName#" + (i + 1)] = list.getOrNull(i) as String? ?: ""
    }

    /**
     * join a set of fields which contain elements of a single list field, into the single list field.
     */
    private fun joinCrewField() {
        val fieldName = "crew"
        val listField = form.inputFields[fieldName]
        if (listField != null) {
            var list = ""
            for (i in 1 .. 24) {
                val inputField = form.inputFields["crew#$i"]
                if ((inputField != null) && (inputField.entered.value.ifEmpty { inputField.preset }).isNotEmpty())
                    list += "," + Codec.encodeCsvEntry(inputField.entered.value.ifEmpty { inputField.preset }, ",")
            }
            if (list.isNotEmpty()) list = list.substring(1)
            listField.entered.value = "[$list]"
            listField.changed = (listField.entered.value != listField.preset)
        }
    }

    /**
     * Compose the left hand context menu for the form.
     */
    private fun menuItemSet(menuOptions: Array<String>, selectedOption: String): Pane {
        val modalDimensions = getFormStageDimensions()
        val menu = Menu(Config.singleton().getItem(".access.menus.client"),
            ViewBuilder.Dimensions((modalDimensions.widthPx * 0.1).toInt(),modalDimensions.heightPx),
            ResProvider.singleton(), null)
        menu.limitTo(menuOptions)
        menu.setHorizontal(false)
        menu.setUid(eventUid)
        menu.setSelectedOption(selectedOption)
        return menu.build()
    }

    /**
     * Compose the form including the left hand context menu. The context menu options shall always start with the
     * selected menu option which will be deactivated.
     */
    fun formAndMenu(menuOptions: Array<String>): Pane {
        val formPane = HBox(AppDimensions.REGULAR_SPACING,
            menuItemSet(menuOptions, menuOptions.first()), form.build()).apply {
            prefWidth = form.widthPx * 1.1
        }
        return formPane
    }

    // ============
    // TEXT EDITING
    // ============
    fun suggestText(event: Event) {
        // initialise form
        recordItem = config.invalidItem
        formDefinition = "R;~defaultText;\nR;suggestedTranslation;\nr;submit;"
        form = Form(recordItem, formDefinition,
            ViewBuilder.singleton().getStageDimensions(StageType.SUGGEST_TEXT))
            { suggestTextDone(event) }
        form.formHeadline = i18n.t("mMghx1|Please suggest a differe...")
        form.init()
        form.previousErrors = event.message
        form.presetWithStrings(mapOf(
            "defaultText" to I18n.singleton().tDefault(event.sourceItem.labelToken() + "|"),
            "suggestedTranslation" to I18n.singleton().t(event.sourceItem.labelToken() + "|")), true)
        // show form
        ViewBuilder.singleton().show(StageType.SUGGEST_TEXT, form.build())
    }

    fun suggestTextDone(event: Event) {
        // first validate the form
        if (form.validate(event.appendCloneToQueue(newName = "noRedoForTextSuggestion")) {}) {
            ViewBuilder.singleton().hide(StageType.SUGGEST_TEXT)
            val token = event.sourceItem.labelToken()
            val language = config.language()
            val suggested = form.inputFields["suggestedTranslation"]?.entered?.value ?: ""
            println("Suggestion submitted (language $language) for $token|... is: $suggested")
            postURL = "https://www.dilbo.org/translations/suggest_translation.php"
            postParameters = parameters {
                append("tk", token)
                append("lg", language.toString())
                append("tl", suggested)
            }
            val response = runBlocking {
                try {
                    httpClient.submitForm (url = postURL, formParameters = postParameters)
                } catch (e: Exception) {
                    if (e is CancellationException) {
                        currentCoroutineContext().ensureActive()
                    }
                    if ((e is HttpRequestTimeoutException) ||
                        (e is ConnectTimeoutException) ||
                        (e is SocketTimeoutException)) {
                        val msg = "$postURL: Connection failed, translation suggestion not saved."
                        logger.error("FormHandler.suggestTextDone()", msg)
                        ViewBuilder.singleton().show(
                            StageType.MESSAGE,
                            StyledText.toStyled(msg))
                    }
                    null
                }
            }
            if ((response != null) && (response.status.value >= 300)) {
                val msg = "$postURL: Connection error $response, translation suggestion not saved."
                logger.error("FormHandler.suggestTextDone()", msg)
                ViewBuilder.singleton().show(StageType.MESSAGE,
                    StyledText.toStyled(msg))
            } else {
                val msg = "Translation suggestion saved."
                logger.info("FormHandler.suggestTextDone()", msg)
                ViewBuilder.singleton().show(StageType.MESSAGE,
                    StyledText.toStyled(msg))
            }
        }
    }

    // ==========
    // USER LOGIN
    // ==========
    fun login(event: Event) {
        // initialise form
        recordItem = config.invalidItem
        formDefinition = "R;url;\nR;*account;\nr;*password;\nR;submit;log in"
        form = Form(recordItem, formDefinition,
            ViewBuilder.singleton().getStageDimensions(StageType.LOGIN_PROMPT))
            { loginDone(event) }
        form.formHeadline = i18n.t("pWT7jB|Please log in")
        form.init()
        form.presetWithStrings(mapOf(
            "url" to "http://localhost",
            "account" to "1142"), true)
        ApiHandler.singleton().setServerUrl("http://localhost")
        // show form
        form.previousErrors = event.message
        ViewBuilder.singleton().show(StageType.LOGIN_PROMPT, form.build())
    }

    fun loginDone(event: Event) {
        // first validate the form
        if (form.validate(event, ::login)) {
            // validation was successful. Hide form
            ViewBuilder.singleton().hideLogin()
            val apiHandler = ApiHandler.singleton()
            val serverUrl =
                (form.inputFields["url"]?.entered?.value ?: "").ifEmpty { form.inputFields["url"]?.preset ?: "" }
            val userId =
                try { form.inputFields["account"]?.entered?.value?.toInt() ?: -1 }
                catch (_: Exception) { -1 }
            val password = form.inputFields["password"]?.entered?.value ?: ""
            if (userId < 1) {
                login(event.appendCloneToQueue(newMessage = I18n.singleton().t("Tdm3zD|Please use a numeric use...")))
            } else if (password.isNotEmpty()) {
                if (serverUrl.isNotEmpty()) apiHandler.setServerUrl(serverUrl)
                apiHandler.setCredentials(userId, password)
                EventQueue.append(EventType.SUBMIT_EVENT, "loginDone")
                ViewBuilder.singleton().primaryStage.show()
                ViewBuilder.singleton().primaryStage.toFront()
                // keep the splash screen while loading in front
                ViewBuilder.singleton().stage(StageType.SPLASH).toFront()
            }
        } else {
            // do nothing on invalid entries or no change. At least the password field must have changed.
        }
    }

    // ================
    // USER PREFERENCES
    // ================
    fun editPreferences(event: Event) {
        event.appendCloneToQueue(newName = event.name + "Done")
        // TODO
    }


    // ============
    // ASSET DAMAGE
    // ============
    fun reportDamage(event: Event) {
        setEventContext(event)
        // initialise form
        recordItem = config.getItem(".tables.damages")
        formDefinition = "R;~number,;\n" +
                "r;~reported_on,reported_by;\n" +
                "r;asset_uuid,severity;\n" +
                "R;logbook_text;\n" +
                "R;description;\n" +
                "R;submit,;"
        form = Form(recordItem, formDefinition, getFormStageDimensions())
            { if (form.validate(event, ::reportDamage)) submit(true) }
        form.formHeadline = i18n.t("ln94nL|Please enter the damage ...")
        form.init()
        // prepare presets
        val presets: MutableMap<String, String> = mutableMapOf()
        val user = User.singleton()
        val indices = Indices.singleton()
        presets["number"] = "" + (getMaxNumber("damages") + 1)
        if (user.role() != "bths")
            presets["reported_by"] = indices.getNameForUuid(user.uuid())
        presets["reported_on"] = NoZoneDateTime.now().dateTimeCleansed
        if (eventTableName == "assets") {
            presets["asset_uuid"] = eventRecord.valueToDisplayByName("name", lang)
        } else if (eventTableName == "logbook") {
            presets["asset_uuid"] = eventRecord.valueToDisplayByName("asset_uuid", Language.CSV)
            presets["logbook_text"] = "#" + eventRecord.valueToDisplayByName("number", lang) +
                    ": " + indices.getTableForUid(eventUid) +
                    " (" + eventRecord.valueToDisplayByName("start", lang) +
                    " ...) " + eventRecord.valueToDisplayByName("destination", lang)
        }
        form.previousErrors = event.message
        form.presetWithStrings(presets)
        // show form
        val modalContent =
            when (eventTableName) {
                "logbook" -> formAndMenu(arrayOf("reportDamage", "endTrip", "editTrip", "cancelTrip"))
                "assets" -> formAndMenu(arrayOf("reportDamage", "requestReservation", "enterTrip"))
                else -> formAndMenu(arrayOf("reportDamage"))
            }
        ViewBuilder.singleton().show(StageType.FORM, modalContent)
    }

    // =================
    // ASSET RESERVATION
    // =================
    fun requestReservation(event: Event) {
        setEventContext(event)
        // initialise form
        recordItem = config.getItem(".tables.reservations")
        formDefinition = "R;~number,;\n" +
                "r;start,end;\n" +
                "r;reason;\n" +
                "R;asset_uuid,person_uuid;\n" +
                "R;submit,;"
        form = Form(recordItem, formDefinition, getFormStageDimensions())
            { if (form.validate(event, ::requestReservation)) submit(true) }
        form.formHeadline = i18n.t("fIFMck|Please enter your reserv...")
        form.init()
        // prepare presets
        val presets: MutableMap<String, String> = mutableMapOf()
        presets["number"] = "" + (getMaxNumber("reservations") + 1)
        val user = User.singleton()
        val indices = Indices.singleton()
        if (user.role() != "bths")
            presets["contact"] = indices.getNameForUuid(user.uuid())
        if ((eventTableName == "assets") || (eventTableName == "logbook")  || (eventTableName == "damages")) {
            presets["asset_uuid"] = eventRecord.valueToDisplayByName("name", lang)
        }
        form.previousErrors = event.message
        form.presetWithStrings(presets)
        // show form
        val modalContent =
            if (eventTableName == "assets")
                formAndMenu(arrayOf("requestReservation", "enterTrip", "reportDamage"))
            else formAndMenu(arrayOf("requestReservation"))
        ViewBuilder.singleton().show(StageType.FORM, modalContent)
    }

    // ===============
    // MESSAGE SENDING
    // ===============
    fun sendMessage(event: Event) {
        setEventContext(event)
        // initialise form
        recordItem = config.getItem(".tables.messages")
        formDefinition = "R;~number,~sent_on;\n" +
                "r;*sent_to,;\n" +
                "r;*sent_from,reply_to;\n" +
                "R;*subject;\n" +
                "r;body;\n" +
                "R;submit,;"
        form = Form(recordItem, formDefinition, getFormStageDimensions())
            { if (form.validate(event, ::sendMessage)) submit(true) }
        form.formHeadline = i18n.t("M8hzhW|Please provide your mess...")
        form.init()

        // prepare presets
        val presets: MutableMap<String, String> = mutableMapOf()
        presets["sent_on"] = NoZoneDateTime.now().dateTimeCleansed
        presets["number"] = "" + (getMaxNumber("messages") + 1)
        val user = User.singleton()
        val indices = Indices.singleton()
        if (user.role() != "bths")
            presets["sent_from"] = indices.getNameForUuid(user.uuid())

        presets["subject"] = when (eventTableName) {
            "assets"
                -> eventRecord.valueToDisplayByName("name", lang)
            "damages", "reservations", "logbook"
                -> eventRecord.item.label() + " #" + eventRecord.valueToDisplayByName("number", lang)
            else -> ""
        }
        form.previousErrors = event.message
        form.presetWithStrings(presets)
        // show form
        val modalContent = formAndMenu(arrayOf("sendMessage"))
        ViewBuilder.singleton().show(StageType.FORM, modalContent)
    }

    // =================
    // TRIP FORM HELPERS
    // =================
    private fun onBoatChange(boatName: String) {
        // get the boat record
        val db = DataBase.singleton()
        val boatRecord = db.selectByName("assets", boatName)
        if (boatRecord.isEmpty())
            return
        // get the first variant and its places count
        val variantOptions = Parser.parse(boatRecord["variant_options"] ?: "", ParserName.STRING_LIST, Language.CSV) as List<*>
        val variantOption = if (variantOptions.isEmpty()) "" else (variantOptions.first() as String)
        val variantItem = config.getItem(".catalogues.boat_variants.$variantOption")
        val places =
            if (variantItem.hasChild("places")) (variantItem.getChild("places")?.value() as Int?) ?: 0
            else 0
        // adjust the crew member input fields according to the places count
        if (places > 0)
            for (inputFieldName in form.inputFields.keys) {
                val inputField = form.inputFields[inputFieldName]
                if ((inputField != null) && (inputField.nameDataField == "crew"))
                    if (inputField.listPosition > places) inputField.setVisibility(false)
                    else inputField.setVisibility(true)
            }
    }

    private fun onDestinationChange(destinationName: String) {
        // get the destination record
        val db = DataBase.singleton()
        val destinationRow = db.selectByName("destinations", destinationName)
        if (destinationRow.isEmpty())
            return
        // get the waters names
        var watersNames = ""
        val watersList = Parser.parse(destinationRow["waters_uuids"] ?: "", ParserName.STRING_LIST, Language.CSV) as List<*>
        for (waters in watersList) {
            val watersRow = db.findByUuid(waters as String)
            watersNames += "," + (watersRow["name"] ?: waters)
        }
        if (watersNames.isNotEmpty()) {
            val watersInput = form.inputFields["waters"]
            watersInput?.entered?.value = watersNames.substring(1)
        }
        // get the distance
        val distance = destinationRow["distance"] ?: "0"
        val distanceInput = form.inputFields["distance"]
        distanceInput?.entered?.value = distance
    }

    private fun setBoatAndDestinationListeners() {
        form.inputFields["asset_uuid"]?.addListener(
            FormField.FormFieldListener(onFocusLost = {
                onBoatChange(it)
            })
        )
        form.inputFields["destination"]?.addListener(
            FormField.FormFieldListener(onFocusLost = {
                onDestinationChange(it)
            })
        )
    }

    // ==========
    // TRIP START
    // ==========
    fun enterTrip(event: Event) {
        setEventContext(event)
        // initialise form
        recordItem = config.getItem(".tables.logbook")
        formDefinition = "r;~number,~logbookname,;\n" +
                "R;start,;\n" +
                "r;asset_uuid,session_type,;\n" +
                "r;destination,waters,distance;\n" +
                "R;crew#1,crew#2,crew#3;\n" +
                "r;crew#4,crew#5,crew#6;\n" +
                "r;crew#7,crew#8,crew#9;\n" +
                "R;comments;\n" +
                "R;submit,;"
        form = Form(recordItem, formDefinition, getFormStageDimensions())
            { joinCrewField(); if (form.validate(event, ::enterTrip)) submit(true) }
        form.formHeadline = i18n.t("Ozq6QO|Please enter your trip d...")
        form.init()

        // set listeners for boat and destination
        setBoatAndDestinationListeners()

        // prepare presets
        val presets: MutableMap<String, String> = mutableMapOf()
        presets["logbookname"] = config.getItem(".app.user_preferences.logbook").valueCsv()
        presets["number"] = "" + (getMaxNumber("logbook") + 1)
        presets["session_type"] = config.getItem(".catalogues.session_types.NORMAL").label()
        presets["start"] = Formatter.format(
            Clock.System.now(),
            ParserName.DATETIME, Language.CSV
        )
        // There are two ways to trigger the form display: a click on the enter trip menu icon and a click
        // on the available boats list. Only the latter provides a boat as context information
        if (eventTableName == "assets") {
            presets["asset_uuid"] = eventRecord.valueToDisplayByName("name", lang)
            onBoatChange(presets["asset_uuid"] ?: "")
        }
        form.previousErrors = event.message
        form.presetWithStrings(presets)
        // show form
        val modalContent =
                if (eventTableName == "assets")
                    formAndMenu(arrayOf("enterTrip", "reportDamage", "requestReservation"))
                else formAndMenu(arrayOf("enterTrip"))
        ViewBuilder.singleton().show(StageType.FORM, modalContent.apply {
            prefWidth = form.widthPx.toDouble()
        })
    }

    // ========
    // TRIP END
    // ========
    fun endTrip(event: Event) {
        setEventContext(event)
        if ((eventTableName != "logbook") || eventUid.isEmpty())
            return
        // initialise form
        recordItem = config.getItem(".tables.logbook")
        formDefinition = "r;~number,~logbookname,;\n" +
                "r;start,end,;\n" +
                "r;asset_uuid,session_type,;\n" +
                "r;destination,waters,distance;\n" +
                "R;crew#1,crew#2,crew#3;\n" +
                "r;crew#4,crew#5,crew#6;\n" +
                "r;crew#7,crew#8,crew#9;\n" +
                "r;comments;\n" +
                "R;submit,;"
        form = Form(recordItem, formDefinition, getFormStageDimensions())
            { joinCrewField(); if (form.validate(event, ::endTrip)) submit(false) }
        form.formHeadline = i18n.t("JUnXbB|Please check entries and...")
        form.init()

        // set listeners for boat and destination
        setBoatAndDestinationListeners()

        // prepare presets
        val presets: MutableMap<String, String> = eventRecord.formatToDisplay(lang, true).toMutableMap()
        presets["end"] = Formatter.format(
            Clock.System.now(),
            ParserName.DATETIME, Language.CSV
        )
        splitCrewField(presets)
        form.previousErrors = event.message
        form.presetWithStrings(presets, true)
        // show form
        onBoatChange(presets["asset_uuid"] ?: "")
        onDestinationChange(presets["destination"] ?: "")
        val modalContent =
            formAndMenu(arrayOf("endTrip", "editTrip", "cancelTrip", "reportDamage"))
        ViewBuilder.singleton().show(StageType.FORM, modalContent)
    }

    // =========
    // TRIP EDIT
    // =========
    fun editTrip(event: Event) {
        setEventContext(event)
        if (eventTableName != "logbook")
            return
        // initialise form
        recordItem = config.getItem(".tables.logbook")
        formDefinition = "r;~number,,;\n" +
                "r;start,end,;\n" +
                "r;asset_uuid,session_type,;\n" +
                "r;destination,waters,distance;\n" +
                "R;crew#1,crew#2,crew#3;\n" +
                "r;crew#4,crew#5,crew#6;\n" +
                "r;crew#7,crew#8,crew#9;\n" +
                "r;comments;\n" +
                "R;submit,;"
        form = Form(recordItem, formDefinition, getFormStageDimensions())
            { joinCrewField(); if (form.validate(event, ::editTrip)) submit(false) }
        form.formHeadline = i18n.t("rT119B|Please edit your trip de...")
        form.init()

        // set listeners for boat and destination
        setBoatAndDestinationListeners()

        // prepare presets
        val presets: MutableMap<String, String> = eventRecord.formatToDisplay(lang, true)
        splitCrewField(presets)
        form.previousErrors = event.message
        form.presetWithStrings(presets)
        onBoatChange(presets["asset_uuid"] ?: "")
        onDestinationChange(presets["destination"] ?: "")
        // show form
        val modalContent =
            formAndMenu(arrayOf("editTrip", "endTrip", "cancelTrip", "reportDamage"))
        ViewBuilder.singleton().show(StageType.FORM, modalContent)
    }

    // ===========
    // TRIP CANCEL
    // ===========
    fun cancelTrip(event: Event) {
        setEventContext(event)
        if (eventTableName != "logbook")
            return
        // initialise form
        recordItem = config.getItem(".tables.logbook")
        formDefinition = "R;~number,~asset_uuid;\nr;~start,~end;\nR;~destination,~distance;\nR;comments;\nR;submit;"
        form = Form(recordItem, formDefinition, getFormStageDimensions())
            { if (form.validate(event, ::cancelTrip)) submit(false) }
        val tripDetails = eventRecord.recordToTemplate("full")
        form.formHeadline = i18n.t("CXoF90|Really delete trip %1?", tripDetails)
        form.init()
        val presets: MutableMap<String, String> = eventRecord.formatToDisplay(lang, true)
        presets["end"] = Formatter.format(Clock.System.now(), ParserName.DATETIME, Language.CSV )
        form.previousErrors = event.message
        form.presetWithStrings(presets)
        // show form
        val modalContent =
            formAndMenu(arrayOf("cancelTrip", "endTrip", "editTrip", "reportDamage"))
        ViewBuilder.singleton().show(StageType.FORM, modalContent)
    }

    private fun submit(insert: Boolean) {
        hideForm()
        form.submit(eventUid, insert)
    }

}
