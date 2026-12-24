package barsikbarbosik.midisquirrel

import android.content.Context
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

object SettingsManager {

    private fun getConfigsDirectory(context: Context): File {
        val directory = context.getExternalFilesDir(null)
        val storageDir = directory ?: context.filesDir
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
        return storageDir
    }

    fun saveSettings(context: Context, config: MidiConfig) {
        val json = Json { encodeDefaults = true }
        val jsonString = json.encodeToString(config)
        val configsDir = getConfigsDirectory(context)
        val file = File(configsDir, ConfigFiles.fileNameFor(config.configName))
        file.writeText(jsonString)
    }

    /** Deletes the saved config [configName]; false if there was no such file. */
    fun deleteConfig(context: Context, configName: String): Boolean {
        val dir = getConfigsDirectory(context)
        val file = configFiles(dir).firstOrNull { it.second == configName }?.first
            ?: File(dir, ConfigFiles.fileNameFor(configName)).takeIf { it.exists() }
            ?: return false
        return file.delete()
    }

    /** The file holding config [configName] (by the name inside it, else by its file name). */
    fun fileNameOf(context: Context, configName: String): String =
        configFiles(getConfigsDirectory(context)).firstOrNull { it.second == configName }?.first?.name
            ?: ConfigFiles.fileNameFor(configName)

    private fun configFiles(dir: File): List<Pair<File, String>> =
        dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json") }
            ?.mapNotNull { file ->
                try {
                    val json = file.readText()
                    if (json.isNotEmpty()) file to Json.decodeFromString<MidiConfig>(json).configName else null
                } catch (e: SerializationException) {
                    null
                } catch (e: IllegalArgumentException) {
                    null
                }
            }
            ?.sortedBy { it.second.lowercase() }
            ?: emptyList()

    fun loadSettings(context: Context, fileName: String): MidiConfig {
        val configsDir = getConfigsDirectory(context)
        val file = File(configsDir, fileName)
        return if (file.exists()) {
            val json = file.readText()
            if (json.isEmpty()) {
                return defaultConfig(context, fileName.removeSuffix(".json"))
            }
            try {
                PageLayout.normalize(Json.decodeFromString<MidiConfig>(json))
            } catch (e: SerializationException) {
                e.printStackTrace()
                defaultConfig(context, fileName.removeSuffix(".json"))
            }
        } else {
            defaultConfig(context, fileName.removeSuffix(".json"))
        }
    }

    fun getAvailableConfigs(context: Context): List<String> =
        configFiles(getConfigsDirectory(context)).map { it.second }.distinct()

    private fun defaultConfig(context: Context, configName: String): MidiConfig {
        // a phone's grid is tall and narrow; TV boxes start at 540 dp and keep the wide one
        val phone = context.resources.configuration.smallestScreenWidthDp < PHONE_BELOW_WIDTH_DP
        val columns = if (phone) PHONE_COLUMNS else DEFAULT_COLUMNS
        val rows = if (phone) PHONE_ROWS else DEFAULT_ROWS
        return MidiConfig(
            configName = configName,
            pages = listOf(defaultControlPage(1, columns, rows)),
            columns = columns,
            rows = rows
        )
    }
}
