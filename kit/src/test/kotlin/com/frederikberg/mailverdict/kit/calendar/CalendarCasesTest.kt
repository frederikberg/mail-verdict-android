package com.frederikberg.mailverdict.kit.calendar

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/**
 * Runs the calendar logic against `calendar-cases/`, the case files the iPhone app's `MailVerdictKit`
 * tests load too, byte for byte: agreement with them is what keeps the two apps computing the same
 * thing from the same input. A change to a case is made in both repositories.
 */
class CalendarCasesTest {
    /**
     * The SHA-256 of each case file. The iPhone app's `CalendarCasesTests` holds the same values, so a case
     * changed in one repository and not the other fails a test in both.
     */
    private val caseFileDigests =
        mapOf(
            "block-titles" to "9529217f202db6753f2ab79c5d721857b02f89db47ff96d1c47667bc61a26f4c",
            "day-list" to "5af912f89f97bc8c4e4b3ee56628e4be886347ca87505df936fd6cbea44d4054",
            "grid-layout" to "409961bb790f204e5184ef213cecf28061f4461c630f0ffad24c711e3224b0e6",
            "line-parser" to "50ce3c6ba3721637dc56e44c31bf326e485cf94d9ed53d6ff5b0742c9a4b97bb",
            "repeat-rules" to "b1c124c52235aee7462b68e31d7451e172d33abc066d697cd2abbd0812ab332e",
            "time-rules" to "92cdc1f1bb6ad0a19d181825019932074bb0a9b397545e16e9771d72c9f60e28",
        )

    @Test
    fun caseFilesAreTheSharedOnes() {
        val directory = java.io.File(javaClass.getResource("/calendar-cases")!!.toURI())
        assertEquals(
            caseFileDigests.keys,
            directory
                .list()!!
                .filter {
                    it.endsWith(".json")
                }.map { it.removeSuffix(".json") }
                .toSet(),
        )
        for ((name, digest) in caseFileDigests) {
            val bytes = javaClass.getResource("/calendar-cases/$name.json")!!.readBytes()
            val actual =
                java.security.MessageDigest
                    .getInstance(
                        "SHA-256",
                    ).digest(bytes)
                    .joinToString("") { "%02x".format(it) }
            assertEquals("$name.json differs from the shared case file", digest, actual)
        }
    }

    private fun load(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/calendar-cases/$name.json")!!.readText()).jsonObject

    private fun cases(
        file: JsonObject,
        key: String,
    ): List<JsonObject> {
        val list = file.getValue(key).jsonArray.map { it.jsonObject }
        assertFalse("'$key' has no cases", list.isEmpty())
        return list
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)
            ?.takeIf {
                it !is JsonNull
            }?.contentOrNull

    private fun JsonObject.string(key: String): String = text(key)!!

    private fun JsonObject.name(): String = string("name")

    private fun instant(text: String): Instant =
        java.time.OffsetDateTime
            .parse(text)
            .toInstant()

    private fun wall(text: String): LocalDateTime = LocalDateTime.parse(text)

    private fun minutes(text: String): Int = text.split(":").let { it[0].toInt() * 60 + it[1].toInt() }

    private fun weekday(code: String): DayOfWeek = RepeatRule.weekday(code)!!

    private fun wallText(wall: LocalDateTime): String =
        "%04d-%02d-%02dT%02d:%02d".format(
            wall.year,
            wall.monthValue,
            wall.dayOfMonth,
            wall.hour,
            wall.minute,
        )

    private fun occurrences(events: JsonElement?): List<CalendarOccurrence> =
        events!!.jsonArray.map {
            val event = it.jsonObject
            CalendarOccurrence(
                EventKey(event.string("objectId"), event.text("recurrenceId")),
                instant(event.string("start")),
                instant(event.string("end")),
                event.getValue("allDay").jsonPrimitive.booleanOrNull!!,
            )
        }

    private fun describe(entry: CalendarDayEntry): String {
        val segment =
            when (val s = entry.segment) {
                CalendarDayEntry.Segment.Timed -> "timed"
                CalendarDayEntry.Segment.Starts -> "starts"
                CalendarDayEntry.Segment.Ends -> "ends"
                is CalendarDayEntry.Segment.Continues -> "continues ${s.index}/${s.count}"
                is CalendarDayEntry.Segment.AllDay -> "allDay ${s.index}/${s.count}"
            }
        return "${entry.occurrence.key} $segment"
    }

    private fun strings(element: JsonElement?): List<String> = element!!.jsonArray.map { it.jsonPrimitive.content }

    // Line parser

    @Test
    fun lineParserCases() {
        val file = load("line-parser")
        val base = file.getValue("context").jsonObject
        for (case in cases(file, "cases")) {
            val name = case.name()
            val line = case.string("line")
            val values = JsonObject(base + (case["context"]?.jsonObject ?: JsonObject(emptyMap())))
            val context =
                EventLineContext(
                    now = instant(values.string("now")),
                    zone = ZoneId.of(values.string("zone")),
                    selectedDay = values.text("selectedDay")?.let(LocalDate::parse),
                    defaultDurationMinutes = values.getValue("defaultDurationMinutes").jsonPrimitive.int,
                    calendars =
                        values.getValue("calendars").jsonArray.map {
                            EventLineContext.CalendarName(it.jsonObject.string("id"), it.jsonObject.string("name"))
                        },
                )
            val result = EventLineParser.parse(line, context, case["keep"]?.let(::strings).orEmpty())
            val expect = case.getValue("expect").jsonObject

            assertEquals(name, expect.text("title"), result.title)
            when (val time = result.time) {
                is EventLineResult.When.AllDay -> {
                    assertEquals(name, "true", expect.text("allDay"))
                    assertEquals(name, expect.text("start"), time.first.toString())
                    assertEquals(name, expect.text("end"), time.last.toString())
                }
                is EventLineResult.When.Timed -> {
                    assertEquals(name, "false", expect.text("allDay"))
                    assertEquals(name, expect.text("start"), wallText(time.start))
                    assertEquals(name, expect.text("end"), wallText(time.end))
                }
            }
            assertEquals(name, expect.text("place"), result.place)
            assertEquals(name, expect.text("calendar"), result.calendarId)
            assertEquals(name, expect["duration"]?.jsonPrimitive?.intOrNull, result.durationMinutes)
            assertEquals(
                name,
                expect.text("rrule"),
                result.repeatRule?.rrule(result.time is EventLineResult.When.AllDay, context.zone),
            )
            assertEquals(name, expect.text("dayFromContext") == "true", result.dayFromContext)
            assertEquals(name, expect.text("earlierToday") == "true", result.earlierToday)
            assertEquals(
                name,
                expect
                    .getValue(
                        "readings",
                    ).jsonArray
                    .map { "${it.jsonObject.string("kind")}: ${it.jsonObject.string("text")}" },
                result.readings.map { "${it.kind.name.lowercase()}: ${line.substring(it.start, it.end)}" },
            )
        }
    }

    // Repeat rules

    private fun rule(json: JsonObject): RepeatRule {
        val monthly =
            (json["monthly"] as? JsonObject)?.let {
                it["day"]?.jsonPrimitive?.int?.let { day -> RepeatRule.Monthly.Day(day) }
                    ?: RepeatRule.Monthly.Weekday(it.getValue("nth").jsonPrimitive.int, weekday(it.string("weekday")))
            }
        val endJson = json["end"] as? JsonObject
        val end =
            when {
                endJson?.text("until") != null -> RepeatRule.End.Until(LocalDate.parse(endJson.string("until")))
                endJson?.get("count") != null -> RepeatRule.End.Count(endJson.getValue("count").jsonPrimitive.int)
                else -> RepeatRule.End.Never
            }
        return RepeatRule(
            RepeatRule.Frequency.valueOf(json.string("freq")),
            json.getValue("interval").jsonPrimitive.int,
            strings(json["weekdays"]).map { weekday(it) },
            monthly,
            end,
        )
    }

    @Test
    fun repeatRuleCases() {
        val file = load("repeat-rules")
        for (case in cases(file, "rules")) {
            val name = case.name()
            val zone = ZoneId.of(case.string("zone"))
            val rrule = case.string("rrule")
            val parsed = RepeatRule.parse(rrule, zone)
            val json = case["rule"] as? JsonObject
            if (json != null) {
                val rule = rule(json)
                assertEquals(name, rule, parsed)
                assertEquals(name, case.text("rebuilt") ?: rrule, rule.rrule(case.text("allDay") == "true", zone))
            } else {
                assertNull(name, parsed)
            }
            assertEquals(
                name,
                case.text("sentence"),
                RecurrenceSentence.describe(rrule, instant(case.string("start")), zone),
            )
        }
        for (case in cases(file, "presets")) {
            val expected =
                case.getValue("expect").jsonArray.map {
                    RepeatRule.Preset(it.jsonObject.string("label"), it.jsonObject.string("rrule"))
                }
            assertEquals(case.name(), expected, RepeatRule.presets(LocalDate.parse(case.string("day"))))
        }
    }

    // Days

    @Test
    fun bucketCases() {
        for (case in cases(load("day-list"), "bucket")) {
            val days = CalendarDays.bucket(occurrences(case["events"]), ZoneId.of(case.string("zone")))
            val expected = case.getValue("expect").jsonObject.mapValues { strings(it.value) }
            assertEquals(
                case.name(),
                expected,
                days.entries.associate { (day, entries) ->
                    day.toString() to
                        entries.map(::describe)
                },
            )
        }
    }

    @Test
    fun listCases() {
        for (case in cases(load("day-list"), "list")) {
            val zone = ZoneId.of(case.string("zone"))
            val items =
                CalendarDays.listItems(
                    days = CalendarDays.bucket(occurrences(case["events"]), zone),
                    loadedMonths = strings(case["loadedMonths"]).map(YearMonth::parse).toSet(),
                    from = YearMonth.parse(case.string("firstMonth")),
                    through = YearMonth.parse(case.string("lastMonth")),
                    today = LocalDate.ofInstant(instant(case.string("now")), zone),
                    selectedDay = case.text("selectedDay")?.let(LocalDate::parse),
                )
            val actual =
                items.map {
                    when (it) {
                        is CalendarListItem.Month -> "month ${it.month}"
                        is CalendarListItem.NotLoaded -> "notLoaded ${it.month}"
                        is CalendarListItem.Entry -> "entry ${describe(it.entry)}"
                        is CalendarListItem.Day ->
                            "day ${it.day} ${if (it.fromToday >= 0) "+" else ""}${it.fromToday}" +
                                if (it.isEmpty) " empty" else ""
                    }
                }
            assertEquals(case.name(), strings(case["expect"]), actual)
        }
    }

    @Test
    fun todayCases() {
        val file = load("day-list")
        for (case in cases(file, "today")) {
            val name = case.name()
            val zone = ZoneId.of(case.string("zone"))
            val now = instant(case.string("now"))
            val entries =
                CalendarDays
                    .bucket(
                        occurrences(case["events"]),
                        zone,
                    )[LocalDate.ofInstant(now, zone)]
                    .orEmpty()
            val marks = CalendarDays.todayMarks(entries, now)
            val expect = case.getValue("expect").jsonObject
            assertEquals(name, strings(expect["order"]), entries.map { it.occurrence.key.toString() })
            val marked =
                marks.marks.entries.associate { (key, mark) ->
                    key.toString() to
                        when (mark) {
                            TodayMarks.Mark.Finished -> "finished"
                            is TodayMarks.Mark.Running -> "running ${mark.minutesLeft}"
                            is TodayMarks.Mark.Next -> "next ${mark.minutesUntil}"
                        }
                }
            assertEquals(name, expect.getValue("marks").jsonObject.mapValues { it.value.jsonPrimitive.content }, marked)
            assertEquals(name, expect.getValue("nowLine").jsonPrimitive.int, marks.nowLineIndex)
            val pills =
                marks.marks.entries
                    .mapNotNull { (key, mark) ->
                        CalendarRelativeText.pill(mark)?.let {
                            key.toString() to
                                it
                        }
                    }.toMap()
            assertEquals(name, expect.getValue("pills").jsonObject.mapValues { it.value.jsonPrimitive.content }, pills)
        }
        for (case in cases(file, "dayHeaders")) {
            assertEquals(case.string("text"), CalendarRelativeText.dayHeader(case.getValue("offset").jsonPrimitive.int))
        }
        for (case in cases(file, "durations")) {
            assertEquals(case.string("text"), CalendarRelativeText.duration(case.getValue("minutes").jsonPrimitive.int))
        }
    }

    // Grid

    @Test
    fun blockTitleCases() {
        for (case in cases(load("block-titles"), "cases")) {
            val title = case.string("title")
            val letters = case.getValue("letters").jsonPrimitive.int
            val lines = case.getValue("lines").jsonPrimitive.int
            val set =
                CalendarBlockTitle.setting(
                    title,
                    letters,
                    lines,
                    ellipsis = case.getValue("ellipsis").jsonPrimitive.booleanOrNull!!,
                )
            val name = "$title / $letters letters / $lines lines"
            assertEquals(name, strings(case["expect"]), set.lines)
            assertEquals(name, case.getValue("whole").jsonPrimitive.booleanOrNull!!, set.isWhole)
        }
    }

    @Test
    fun columnCases() {
        for (case in cases(load("grid-layout"), "columns")) {
            val items =
                case.getValue("items").jsonArray.map {
                    val item = it.jsonObject
                    CalendarGridLayout.TimedItem(
                        EventKey(item.string("key"), null),
                        minutes(item.string("start")),
                        minutes(item.string("end")),
                    )
                }
            val placements = CalendarGridLayout.columns(items, case.getValue("minimumMinutes").jsonPrimitive.int)
            val actual =
                items.map {
                    val p = placements.getValue(it.key)
                    "${it.key} ${p.column}/${p.columns}" + if (p.expandable) " expand" else ""
                }
            assertEquals(case.name(), strings(case["expect"]).sorted(), actual.sorted())
        }
    }

    @Test
    fun laneCases() {
        for (case in cases(load("grid-layout"), "lanes")) {
            val name = case.name()
            val items =
                case.getValue("items").jsonArray.map {
                    val item = it.jsonObject
                    CalendarGridLayout.SpanItem(
                        EventKey(item.string("key"), null),
                        LocalDate.parse(item.string("first")),
                        LocalDate.parse(item.string("last")),
                        item.text("allDay") == "true",
                        item.text("start")?.let(::minutes) ?: 0,
                    )
                }
            val lanes =
                CalendarGridLayout.lanes(
                    items,
                    LocalDate.parse(case.string("firstDay")),
                    LocalDate.parse(case.string("lastDay")),
                    case.getValue("maxRows").jsonPrimitive.int,
                )
            val expect = case.getValue("expect").jsonObject
            val actual =
                items.associate {
                    it.key.objectId to
                        if (it.key in lanes.hidden) "hidden" else lanes.lanes[it.key].toString()
                }
            assertEquals(name, expect.getValue("lanes").jsonObject.mapValues { it.value.jsonPrimitive.content }, actual)
            assertEquals(
                name,
                expect.getValue("hidden").jsonObject.mapValues { it.value.jsonPrimitive.int },
                lanes.hiddenPerDay.entries.associate { it.key.toString() to it.value },
            )
        }
    }

    // Time rules

    @Test
    fun timeRuleCases() {
        val file = load("time-rules")
        for (case in cases(file, "wallToInstant")) {
            assertEquals(
                case.name(),
                case.string("instant"),
                CalendarTimeRules.utcText(
                    CalendarTimeRules.instant(wall(case.string("wall")), ZoneId.of(case.string("zone"))),
                ),
            )
        }
        for (case in cases(file, "instantToWall")) {
            assertEquals(
                case.name(),
                case.string("wall"),
                wallText(CalendarTimeRules.wallClock(instant(case.string("instant")), ZoneId.of(case.string("zone")))),
            )
        }
        for ((key, isCreate) in listOf("create" to true, "edit" to false)) {
            for (case in cases(file, key)) {
                val times =
                    if (case.text("first") != null) {
                        CalendarTimeRules.allDay(
                            LocalDate.parse(case.string("first")),
                            LocalDate.parse(case.string("last")),
                        )
                    } else {
                        val start = wall(case.string("start"))
                        val end = wall(case.string("end"))
                        val zone = ZoneId.of(case.string("zone"))
                        if (isCreate) {
                            CalendarTimeRules.createTimed(
                                start,
                                end,
                                zone,
                            )
                        } else {
                            CalendarTimeRules.editTimed(start, end, zone)
                        }
                    }
                val expect = case.getValue("expect").jsonObject
                assertEquals(case.name(), expect.text("dtstart"), times.dtstart)
                assertEquals(case.name(), expect.text("dtend"), times.dtend)
                assertEquals(case.name(), expect.text("tz"), times.tz)
            }
        }
        for (case in cases(file, "allDayDays")) {
            val (first, last) =
                CalendarTimeRules.allDayDays(
                    instant(case.string("dtstart")),
                    instant(case.string("dtend")),
                )
            assertEquals(case.name(), case.string("first"), first.toString())
            assertEquals(case.name(), case.string("last"), last.toString())
        }
    }
}
