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

package org.dilbo.converter

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.dilbo.storage.ResProvider
import org.tfyh.control.EventQueue
import org.tfyh.control.Logger
import org.tfyh.data.*
import org.tfyh.util.I18n
import org.tfyh.util.Language
import java.io.File
import java.util.zip.ZipFile

/**
 * The class to read and parse the efa backup and import it into a dilbo database.
 */
class EfaBackupParser() {

    enum class Efa2DilboMappingPolicy {
        ADD_DATE_IF_EMPTY, ADD_TIME, COPY, COPY_BOOKNAME, COPY_DISTANCE, COPY_LIST,
        CREATE_BOAT_VARIANTS, MAP_DAMAGE_NUMBER, MAP_TO_ASSETS, MERGE_CREW,
        MILLIS_TO_DATE, MILLIS_TO_MICROTIME,
        SKIP, SKIP_TABLE,
        USE_NAME_IF_EMPTY
    }

    data class Efa2DilboMappingRule(val source: String, val dilboTable: String, val dilboField: String,
                                    val ruleEfa2dilbo: Efa2DilboMappingPolicy, val ruleJoinField: String, val valueType: String)


    private val efaDataFields : MutableMap<String, MutableList<String>> = mutableMapOf()

    val efa2tables : MutableMap<String, EfaDataTable> = mutableMapOf()
    val dilboTables : DataBase = DataBase.secondary()
    private val ruleset: MutableMap<String, MutableMap<String, Efa2DilboMappingRule>> = mutableMapOf()
    private val dilboUids : MutableMap<String, String> = mutableMapOf()
    private var damageNewNumber = 1
    private val damageNumberMapping: MutableMap<String, String> = mutableMapOf()
    private val logger = Logger.singleton()

    /**
     * Read the rule-set. It contains a rule per efa data column, so this will also
     * provide the efa table structure information.
     */
    suspend fun readRuleset(rulesetName: String) {
        val mappingCSV = String(ResProvider.singleton().readBytes("Config/mapping/$rulesetName"), Charsets.UTF_8)
        val mappings = Codec.csvToMap(mappingCSV)
        for (mapping in mappings) {
            for (key in mapping.keys) {
                if (key == "efa2able") {
                    val tableName = mapping[key]
                    if (tableName != null) {
                        if (ruleset[tableName] == null)
                            ruleset[tableName] = mutableMapOf()
                    }
                }
                if (key == "efa2column") {
                    val tableName = mapping["efa2table"]
                    if (tableName != null) {
                        if (ruleset[tableName] == null)
                            ruleset[tableName] = mutableMapOf()
                        val columnName = mapping[key]
                        val tableRuleset = ruleset[tableName]
                        if ((tableRuleset != null) && (columnName != null)) {
                            tableRuleset[columnName] = Efa2DilboMappingRule(mapping["source"] ?: "",
                                mapping["dilbo table"] ?: "",mapping["dilbo field"] ?: "",
                                Efa2DilboMappingPolicy.valueOf(mapping["rule efa2dilbo"]?.uppercase() ?: "COPY"),mapping["rule join field"] ?: "",
                                mapping["value_type"] ?: "")
                        }
                    }
                }
            }
        }
    }

    /**
     * Initialise the efa database structure information in this.efaDataFields from the ruleset.
     */
    fun setEfaFieldNames() {
        efaDataFields.clear()
        for (tableName in ruleset.keys) {
            val tableRules = ruleset[tableName]
            if (tableRules != null) {
                if (efaDataFields[tableName] == null)
                    efaDataFields[tableName] = mutableListOf()
                val fieldSet = efaDataFields[tableName]
                if (fieldSet != null) {
                    for (columnName in tableRules.keys)
                        fieldSet.add(columnName)
                }
            }
        }
    }

    /**
     * Parse the full backup into memory
     */
    suspend fun parse(backup: File) {
        EventQueue.disable()
        withContext(Dispatchers.IO) {
            ZipFile(backup).use { zipFile ->
                val entries = zipFile.entries()
                logger.info("EfaBackupParser.parse()", "- Starting import.")
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    zipFile.getInputStream(entry).use { inputStream ->
                        val entryName = entry.name
                        val bytes = inputStream.readAllBytes()
                        val fileContents = String(bytes = bytes, Charsets.UTF_8)
                        if (fileContents.isNotEmpty()) {
                            val xmlTag = XmlTag.getTree(fileContents, listOf(), false)
                            val efaTable = EfaDataTable(xmlTag, entryName, this@EfaBackupParser)
                            val efa2TableName = entryName.split(".")[entryName.split(".").size - 1]
                            if (efa2TableName == "efa2logbook") {
                                val efa2LogbookTable = efa2tables[efa2TableName]
                                if (efa2LogbookTable == null) efa2tables[efa2TableName] = efaTable
                                else efa2LogbookTable.mergeLogbooks(efaTable)
                            } else
                                efa2tables[efa2TableName] = efaTable
                            if (efaTable.header["name"] != null)
                                logger.info("EfaBackupParser.parse()",
                                    "  . ${efaTable.header["name"]} in ${efaTable.header["type"]} file contained ${efaTable.efa2RecordsIndex.size} records.")
                            else
                                logger.info("EfaBackupParser.parse()",
                                    "  . $efa2TableName file contains ${efaTable.objects.size} object entries.")
                        }
                    }
                }
            }
        }
    }

    /**
     * Outer iteration for all table data. Mapping is below
     */
    fun mapEfaToDilbo() {
        logger.info("EfaBackupParser.mapEfaToDilbo()", "- Starting mapping.")
        for (efa2table in efa2tables.keys) {
            // import all tables, use the efa2tablessequence as provided in the rules. It is necessary
            // that the boats table precedes the boat status table.
            val bookName = if (efa2table.endsWith(".efa2logbook")) efa2table.split(".")[0]
                else if (efa2table.endsWith(".efa2clubwork")) efa2table.split(".")[0]
                else ""
            val efa2TableName = efa2table.split(".")[efa2table.split(".").size - 1]
            val tableRules = ruleset[efa2TableName]
            val efa2tableData = efa2tables[efa2table]
            try {
                if ((tableRules != null) && (efa2tableData != null)) {

                    // iterate through all records
                    val dilboTableName = tableRules[tableRules.keys.first()]?.dilboTable
                    var mapped = 0
                    for (efa2recordUid in efa2tableData.efa2RecordsIndex.keys) {
                        val efa2record = efa2tableData.efa2RecordsIndex[efa2recordUid]
                        if (efa2record != null) {
                            // create an empty dilboRecord
                            val dilboRecord: MutableMap<String, String> = mutableMapOf()
                            // create a new uid for it
                            var uid: String
                            do { uid = Ids.generateUid(6) } while (dilboUids[uid] != null)
                            dilboRecord["uid"] = uid
                            if (dilboTableName != null) {
                                for (columnName in tableRules.keys) {
                                    // Map all fields
                                    val efaValue = efa2record[columnName]
                                    val mappingRule = tableRules[columnName]
                                    if ((efaValue != null) && (mappingRule != null)) {
                                        mapEfa2Value(efa2TableName, columnName, bookName,
                                            efa2record, dilboRecord)
                                    }
                                }
                                if (dilboRecord.size > 1) {
                                    // a lengt of 1 indicates a skipped table, because this is just the generated uid.
                                    dilboUids[uid] = dilboTableName
                                    dilboTables.merge(dilboTableName, dilboRecord)
                                    mapped++
                                } else
                                    dilboUids[uid] = "not converted"

                            }
                            else
                                dilboUids[uid] = "not converted"
                        }
                    }
                    if (mapped > 0)
                        logger.info("EfaBackupParser.mapEfaToDilbo()", "  . mapped $mapped records of $efa2TableName into $dilboTableName.")
                    else if ((dilboTableName?.length ?: 0) > 1)
                        logger.info("EfaBackupParser.mapEfaToDilbo()", "  . no records mapped from $efa2TableName into $dilboTableName.")

                } else {
                    logger.info("EfaBackupParser.mapEfaToDilbo()", "  . no mapping rule for $efa2TableName.")
                }
            } catch (e: Exception) {
                println(e.message)
            }
        }
    }

    /**
     * Mapping activity efa to dilbo. Per value and record.
      */
    fun mapEfa2Value(efaTableName: String, efaColumn: String, efaBookName: String,
                     efa2record: MutableMap<String, String>, dilboRecord: MutableMap<String, String>) {
        val tableRules = ruleset[efaTableName]
        if (tableRules != null) {
            val i18n = I18n.singleton()
            val mappingRule = tableRules[efaColumn]
            if (mappingRule != null) {
                val efaValue = efa2record[efaColumn] ?: ""
                val dilboColumn = mappingRule.dilboField
                val efaToJoinColumn = mappingRule.ruleJoinField
                val efaToJoinValue = efa2record[mappingRule.ruleJoinField] ?: ""
                if ((mappingRule.ruleEfa2dilbo == Efa2DilboMappingPolicy.USE_NAME_IF_EMPTY) &&
                            efaValue.isEmpty() && efaToJoinValue.isEmpty())
                    Findings.addFinding(1, i18n.t("7zx0jm|empty Id and Name for °%...","$efaTableName.$efaToJoinColumn"))

                when (mappingRule.ruleEfa2dilbo) {
                    Efa2DilboMappingPolicy.ADD_DATE_IF_EMPTY -> {
                        // special case: for the logbook end time the date is empty, it is the same as for the start.
                        // dilbo does not use separate date and time fields and has to join the date value to the time
                        // if the EndDate was not already joined by the EndTime.
                        (dilboRecord[dilboColumn] ?: "").ifEmpty {
                            dilboRecord[dilboColumn] = "$efaToJoinValue $efaValue"
                        }
                    }

                    Efa2DilboMappingPolicy.ADD_TIME -> {
                        // add the time. If empty, add date of now and time.
                        dilboRecord[dilboColumn] = if (efaValue.isNotEmpty())
                            efaValue.split(" ")[0]
                        else
                            NoZoneDateTime().toDateString(Config.singleton().language()) + " " + efaToJoinValue
                    }

                    Efa2DilboMappingPolicy.COPY -> {
                        dilboRecord[dilboColumn] = efaValue
                    }

                    Efa2DilboMappingPolicy.COPY_BOOKNAME -> {
                        normalizeBookName(efaBookName, efaTableName.substring(4) + "s")
                    }

                    Efa2DilboMappingPolicy.COPY_DISTANCE -> {
                        val distance =
                            if (efaValue.indexOf("km") < 0) {
                                if (efaValue.indexOf("m") > 0) {
                                    try {
                                        efaValue.replace("m", "").trim().toDouble() / 1000.0
                                    } catch (_: Exception) {
                                        Findings.addFinding(2,i18n.t("dvGVan|missing unit °km° or °m°...",
                                                efaValue, efaTableName, efaColumn))
                                        0.0
                                    }
                                } else {
                                    0.0
                                }
                            } else
                                try {
                                    efaValue.replace("km", "").trim().toDouble()
                                } catch (_: Exception) {
                                    0.0
                                }
                        dilboRecord[dilboColumn] = distance.toString()
                    }

                    Efa2DilboMappingPolicy.COPY_LIST -> {
                        // replace list separator and uuid by short uuid. Affects allowed_group_uuids, destination_areas,
                        // waters_uuids, and member_uuids.
                        val elements = Codec.splitCsvRow(efaValue)
                        val newElements = mutableListOf<String>()
                        for (element in elements)
                            newElements.add(if (Ids.isUuid(element)) element.substring(0, 11) else element)
                        dilboRecord[dilboColumn] = newElements.joinToString(",")
                    }

                    Efa2DilboMappingPolicy.CREATE_BOAT_VARIANTS -> {
                        val bvNames = compileBoatVariants(efa2record)
                        val subtypeName = compileBoatSubtypes(efa2record)
                        var variantOptions = ""
                        for (option in bvNames)
                            variantOptions += ",$option"
                        if (variantOptions.isNotEmpty())
                            variantOptions = variantOptions.substring(1)
                        dilboRecord[dilboColumn] = variantOptions
                        dilboRecord["asset_subtype"] = subtypeName
                    }

                    Efa2DilboMappingPolicy.MAP_DAMAGE_NUMBER -> {
                        // <=== efa damage numbers are not unique, they are therefore renumbered, and
                        // the efa number is cached.
                        dilboRecord["efa_number"] = efaValue
                        val reference = "$efaValue.${efa2record["BoatId"]}"
                        val newNumber = damageNewNumber
                        damageNumberMapping[reference] = damageNewNumber.toString()
                        dilboRecord[dilboColumn] = newNumber.toString()
                        damageNewNumber++
                    }

                    Efa2DilboMappingPolicy.MERGE_CREW -> {
                        val crew: MutableList<String> = mutableListOf()
                        var coxed = "" // this is boolean false as String. Will be parsed and formatted.
                        if ((efa2record["CoxId"] != null) && Ids.isUuid(efa2record["CoxId"])) {
                            crew.add(efa2record["CoxId"]?.substring(0, 11) ?: "")
                            coxed = "on"
                        } else if ((efa2record["CoxName"] != null) &&
                            efa2record["CoxName"]?.isNotEmpty() ?: true
                        ) {
                            crew.add(efa2record["CoxName"] ?: "")
                            coxed = "on"
                        }
                        for (i in 1..24) {
                            val idName = "Crew${i}Id"
                            val nameName = "Crew${i}Name"
                            if ((efa2record[idName] != null) && Ids.isUuid(efa2record[idName]))
                                crew.add(efa2record[idName]?.substring(0, 11) ?: "")
                            else if ((efa2record[nameName] != null) && (efa2record[nameName]?.isNotEmpty() == true))
                                crew.add(efa2record[nameName] ?: "")
                        }
                        dilboRecord[dilboColumn] = Codec.joinCsvRow(crew, ",")
                        dilboRecord["coxed"] = coxed
                    }

                    Efa2DilboMappingPolicy.MILLIS_TO_MICROTIME -> {
                        // eternity in efa is 9,223,372,036,854,775,807 (19 characters) = 9.2E+18. Conversion to long will
                        // ensure that this is always the greatest value and search for the last valid one will return
                        // this value first
                        dilboRecord[dilboColumn] = try {
                            (efaValue.toLong() / 1000.0).toString()
                        } catch (_: Exception) {
                            "0.0"
                        }
                    }

                    Efa2DilboMappingPolicy.MILLIS_TO_DATE -> {
                        // usually the millis represent a date at 00:00 hours AM. Due to timezone effects, this sometimes
                        // is shifted to 23PM of the previous day. To ensure that this is covered, three hours are added
                        val efaSeconds = try { efaValue.toDouble() / 1000.0 } catch (_: Exception) { 0.0 }
                        val date = if (efaSeconds >= ParserConstraints.FOREVER_SECONDS)
                            ParserConstraints.empty(ParserName.DATE)
                        else
                            // usually the millis represent a date at 00:00 hours AM. Due to timezone effects, this sometimes
                            // is shifted to 23PM of the previous day. To ensure that this is covered, three hours are added
                            NoZoneDateTime.epochToDateTimeString((efaSeconds.toInt() / 60) + 180)
                        // Remove the extra hours by formatting it as date
                        dilboRecord[dilboColumn] = Formatter.format(date, ParserName.DATE, Language.CSV)
                    }

                    Efa2DilboMappingPolicy.USE_NAME_IF_EMPTY -> {
                        // this includes efa2logbook.WatersIdList. So if there were a mix of Ids and Names, the names will be dropped.
                        dilboRecord[dilboColumn] = efaValue.ifEmpty { efaToJoinValue }
                    }

                    Efa2DilboMappingPolicy.MAP_TO_ASSETS -> {
                        // special case of mapping the boat's base-status from the boat-status table to the boat table
                        val statusToMap = efa2record[efaToJoinColumn] ?: return
                        val uuidToUse = efa2record[efaColumn] ?: return
                        val assets = dilboTables.getTableOrNull("assets")
                        if (assets != null) {
                            val boat = assets.select(Table.Selector("uuid", Table.Comparison.EQUAL, uuidToUse))
                            val uidToUse = boat.first()["uid"]
                            if (uidToUse != null) {
                                val row = mapOf("uid" to uuidToUse, "base_status" to statusToMap)
                                DataBase.singleton().update("assets", row.toMutableMap(), false)
                            }
                        }

                    }

                    Efa2DilboMappingPolicy.SKIP,
                    Efa2DilboMappingPolicy.SKIP_TABLE -> {
                        // do nothing
                    }
                }
            }
        }
    }

    /**
     * Remove the year part of a book name and replace it by default if the remainder is empty.
     * @param bookName the book name to be normalised.
     * @param bookListName the book list name to be used as a default.
     * @return the normalised book name.
     */
    fun normalizeBookName(bookName: String, bookListName: String): String
    {
        // normalise name
        val normalised = bookName.trim().replace("_", " ")
        // find a year String
        val yearStart = normalised.indexOf("2")
        // return if no year String was matched
        if ((yearStart < 0) || (normalised.length < (yearStart + 4)))
            return bookListName
        // get the year
        val yearStr = normalised.substring(yearStart, 4)
        val year = try {
            yearStr.toInt()
        } catch (_: Exception) {
            // return on failure
            return bookListName
        }
        return if (year in 2000..<2999) {
            // use a default, if no name was given except the year
            if (normalised.replace(yearStr, "").length < 2)
                I18n.singleton().t("Main logbook")
            // or the name, if it has at least two letters
            else normalised.replace(yearStr, "")
        }
        else bookListName
    }

    /**
     * Find a matching boat variant in the boat variants catalogue. Return the variant, if coxing, rigging and places match.
     * Return null else.
     */
    fun matchBoatVariant(rigging: String, coxing: String, places: Int): Item? {
        val boatVariantsCatalogue = Config.singleton().getItem(".catalogs.boat_variants")
        for (other in boatVariantsCatalogue.children) {
            val equalRigging = (rigging == other.getChild("rigging")?.valueStr())
            val equalCoxing = (coxing == other.getChild("coxing")?.valueStr())
            val equalPlaces = (places.toString() == other.getChild("places")?.valueStr())
            // equality in seating is not required, because it does not contain different information
            if (equalRigging && equalCoxing && equalPlaces) return other
        }
        return null
    }

    /**
     * Compile a set of boat variants as are available in this boat record and append it o the configuration.
     * @param efa2boatsRecord the efa2boats record
     * @return the boat variant names.
     */
    fun compileBoatVariants(efa2boatsRecord: MutableMap<String, String>): List<String>
    {
        val variantIndices = efa2boatsRecord["TypeVariant"]?.split(";") ?: listOf()
        val bvNames = mutableListOf<String>()
        val language = Config.singleton().language()
        for (v in variantIndices.indices) {
            // extract the values
            val seating = (efa2boatsRecord["TypeSeats"] ?: "OTHER").split(";")[v]
            val coxing = (efa2boatsRecord["TypeCoxing"] ?: "OTHER").split(";")[v]
            val seatsString = seating.replace(Regex("[^0-9]"),"")
            val seats = try { seatsString.toInt() } catch (_: Exception) { 0 }
            val places = seats + (if (coxing == "COXED") 1 else 0)
            val rigging = (efa2boatsRecord["TypeRigging"] ?: "OTHER").split(";")[v]
            // match an existing boat variant
            val variant = matchBoatVariant(rigging, coxing, places)
            if (variant != null)
                bvNames.add(variant.name())
            // create a new boat variant
            else {
                val bvName = "${seating}_${coxing}_$rigging"
                bvNames.add(bvName)
                val boatVariantsCatalogue = Config.singleton().getItem(".catalogs.boat_variants")
                if (boatVariantsCatalogue != Config.singleton().invalidItem) {
                    val definition: MutableMap<String, String> = mutableMapOf(Pair("_name", bvName), Pair(PropertyName.VALUE_TYPE.name, "template"),
                        Pair(PropertyName.VALUE_REFERENCE.name, ".templates.boat_variant"))
                    boatVariantsCatalogue.putChild(definition,"Config/tenant/catalogues")
                    // added structure is never part of the Config/packaged file set but added to the appropriate Config/added file.
                    val variant = boatVariantsCatalogue.getChild(bvName)
                    // set the variant label
                    variant?.parseProperty(PropertyName.ITEM_LABEL.name, bvName, language)
                    // set the variant template items
                    variant?.getChild("coxing")?.parseProperty(PropertyName.ITEM_VALUE.name, coxing, language)
                    variant?.getChild("seating")?.parseProperty(PropertyName.ITEM_VALUE.name, seating, language)
                    variant?.getChild("places")?.parseProperty(PropertyName.ITEM_VALUE.name, places.toString(), language)
                    variant?.getChild("rigging")?.parseProperty(PropertyName.ITEM_VALUE.name, rigging, language)
                }
            }
        }
        return bvNames
    }

    /**
     * Compile all available boat subtypes from the boats within the efa configuration.
     * @param efa2boatsRecord the efa2boats record
     * @param assetSubtypesItem the item to which the subtypes are added.
     * @return the first boat subtype name.
     */
    fun compileBoatSubtypes(efa2boatsRecord: MutableMap<String, String>, assetSubtypesItem: Item? = null): String
    {
        // extract the first variants construction
        val subtypeName = (efa2boatsRecord["TypeType"] ?: "OTHER").split(";")[0]
        if (assetSubtypesItem != null) {
            if (assetSubtypesItem.hasChild(subtypeName)) {
                val definition: MutableMap<String, String> =
                    mutableMapOf(Pair("_name", subtypeName), Pair(PropertyName.VALUE_TYPE.name, "none"))
                assetSubtypesItem.putChild(definition, "Config/tenant/catalogues")
                // added structure is never part of the Config/packaged file set but added to the appropriate Config/added file.
            }
        }
        return subtypeName
    }


    class EfaDataTable(val xmlTag: XmlTag, val tableName: String, val efaBackupParser: EfaBackupParser) {
        val header: MutableMap<String, String> = mutableMapOf()
        val efa2RecordsIndex: MutableMap<String, MutableMap<String, String>> = mutableMapOf()
        val objects: MutableList<MutableMap<String, String>> = mutableListOf()
        val uuid2uid : MutableMap<String, String> = mutableMapOf()


        init {
            read()
        }

        /**
         * merge another logbook table into the exiting one
         */
        fun mergeLogbooks(otherLogbookTable: EfaDataTable) {
            for (uid in otherLogbookTable.efa2RecordsIndex.keys) {
                val otherRecord = otherLogbookTable.efa2RecordsIndex[uid]
                if (otherRecord != null)
                    efa2RecordsIndex[uid] = otherRecord
            }
        }

        fun read() {
            var hTag: XmlTag? = null
            var dTag: XmlTag? = null
            for (topLevelTag in xmlTag.children) {
                if (topLevelTag.tagID() == "header") hTag = topLevelTag
                else if (topLevelTag.tagID() == "data") dTag = topLevelTag
                else {
                    val anyObject : MutableMap<String, String> = mutableMapOf()
                    // set all fields, fill them with empty Strings
                    for (subTag in topLevelTag.children)
                        anyObject[subTag.tagID()] = subTag.getOpenTagText()
                    objects.add(anyObject)
                }
            }

            val headerTag: XmlTag? = hTag
            val dataTag: XmlTag? = dTag
            if (headerTag == null || dataTag == null) return

            for (headerSubTag in headerTag.children)
                    header[headerSubTag.tagID()] = headerSubTag.getOpenTagText()

            for (dataSubTag in dataTag.children) {
                val fieldsThis = efaBackupParser.efaDataFields[header["type"]] ?: emptyList()
                val isRecord = dataSubTag.tagID() == "record"
                if (isRecord) {
                    val record : MutableMap<String, String> = mutableMapOf()
                    // set all fields, fill them with empty Strings
                    for (fieldThis in fieldsThis)
                        record[fieldThis] = ""
                    for (recordSubTag in dataSubTag.children)
                        record[recordSubTag.tagID()] = recordSubTag.getOpenTagText()
                    // The uid is needed for indexing
                    val uid = Ids.generateUid(6)
                    record["uid"] = uid
                    efa2RecordsIndex[uid] = record
                    val uuid = if ((record["Id"] != null) && Ids.isUuid(record["Id"])) record["Id"] ?: Ids.NIL_UUID else Ids.NIL_UUID
                    val name = if ((record["Name"] != null) && record["Name"]?.isNotEmpty() ?: false) record["Name"] ?: "[no name]"
                        else {
                            if (((record["FirstName"] != null) && record["FirstName"]?.isNotEmpty() ?: false) &&
                                ((record["LastName"] != null) && record["LastName"]?.isNotEmpty() ?: false))
                                    record["FirstName"] + " " + record["LastName"]
                            else "[no name]"
                    }
                    Indices.singleton().add(uid, uuid, "0", this.tableName, name)
                    if (uuid != Ids.NIL_UUID)
                        uuid2uid[uuid] = uid
                }
            }
        }
    }

}