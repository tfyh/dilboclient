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
import org.tfyh.control.Logger
import org.tfyh.data.DataBase
import org.tfyh.data.NoZoneDateTime
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The dilbo backup creation class.
 */
class DilboBackupCreator {
    val logger = Logger.singleton()
    suspend fun create(path: String) {
        withContext(Dispatchers.IO) {
            val backupName = "backup" + NoZoneDateTime.nowAsString().replace(":", "")
            logger.info("DilboBackupCreator.create()", "Creating: $backupName")
            val f = File("$path${File.separator}$backupName.zip")
            val out = ZipOutputStream(FileOutputStream(f))
            val e = ZipEntry(backupName)
            out.putNextEntry(e)
            val backupAsString = DataBase.secondary().createBackup()
            val data: ByteArray = backupAsString.encodeToByteArray()
            out.write(data, 0, data.size)
            out.closeEntry()
            out.close()
            logger.info("DilboBackupCreator.create()","${f.absolutePath} written.")
            logger.resetConsole()
        }
    }
}