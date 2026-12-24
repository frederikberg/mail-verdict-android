package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.ContractJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

/** What this phone shows of the calendar, chosen here and nowhere else: declined events, and the phone's own Birthdays. */
@Serializable
data class CalendarPhoneChoices(
    @SerialName("shows_declined") val showsDeclined: Boolean = false,
    @SerialName("shows_birthdays") val showsBirthdays: Boolean = true,
    @SerialName("shows_week_numbers") val showsWeekNumbers: Boolean = true,
) {
    companion object {
        /** The choices in `phone.json` under the calendar's directory, so they leave with it on sign-out; the defaults when there are none. */
        suspend fun read(root: File): CalendarPhoneChoices =
            withContext(Dispatchers.IO) {
                runCatching {
                    ContractJson.decodeFromString(serializer(), File(root, FILE).readText())
                }.getOrDefault(CalendarPhoneChoices())
            }

        suspend fun write(
            root: File,
            choices: CalendarPhoneChoices,
        ) {
            withContext(Dispatchers.IO) {
                runCatching {
                    root.mkdirs()
                    val temporary = File(root, "$FILE.tmp")
                    temporary.writeText(ContractJson.encodeToString(serializer(), choices))
                    temporary.renameTo(File(root, FILE))
                }
            }
        }

        private const val FILE = "phone.json"
    }
}
