package com.frederikberg.mailverdict.kit.fixtures

/**
 * Canned calendar invitations for the reader. The two invitations sit in
 * the Receipts folder of the private account: one not in a calendar yet, one already added and
 * waiting for an answer.
 */
object ReaderFixtures {
    const val RECEIPTS = "00000000-0000-4000-8000-0000000001f6"
    const val CALENDAR = "00000000-0000-4000-8000-0000000007c1"
    const val IDENTITY = "00000000-0000-4000-8000-0000000004a1"
    val UNLINKED_ID = id(1)
    val IMPORTED_ID = id(2)
    private const val EVENT = "00000000-0000-4000-8000-0000000007e2"

    private fun id(n: Int) = "00000000-0000-4000-8000-0000000070" + n.toString().padStart(2, '0')

    private class Invite(
        val n: Int,
        val subject: String,
        val receivedAt: String,
        val seen: Boolean,
    ) {
        val summary: String get() =
            """
            {"id":"${id(
                n,
            )}","account_id":"${Fixtures.PRIVATE_ACCOUNT}","folder_id":"$RECEIPTS","thread_id":"${id(n + 50)}",
             "subject":"$subject","from_addr":"Olga Organizer <olga@example.com>","to_addrs":["alex@example.com"],
             "received_at":"$receivedAt","is_seen":$seen,"is_flagged":false,"is_answered":false,"is_draft":false,
             "snippet":"You have been invited.","mirrored_at":"$receivedAt","has_attachments":true,"verdict_is_spam":null}
            """.trimIndent()

        val detail: String get() =
            """
            {"id":"${id(
                n,
            )}","account_id":"${Fixtures.PRIVATE_ACCOUNT}","folder_id":"$RECEIPTS","thread_id":"${id(n + 50)}",
             "message_id":"<invite-$n@example.com>","is_draft":false,"subject":"$subject",
             "from_addr":"Olga Organizer <olga@example.com>","to_addrs":["Alex Example <alex@example.com>"],
             "received_at":"$receivedAt","created_at":"$receivedAt","is_seen":$seen,"is_flagged":false,
             "snippet":"You have been invited.","body_text":"You have been invited. Questions? Call +49 241 123456.",
             "body_html":null,"has_blocked_images":false,
             "attachments":[{"id":"${id(
                n + 80,
            )}","filename":"invite.ics","content_type":"text/calendar","size_bytes":1200}]}
            """.trimIndent()
    }

    private val unlinked = Invite(1, "Invitation: Design review", "2026-11-14T07:40:00+00:00", seen = false)
    private val imported = Invite(2, "Invitation: Team offsite", "2026-11-13T16:05:00+00:00", seen = true)

    private fun invitation(
        invite: Invite,
        status: String,
        summary: String,
        calendar: String?,
        objectId: String?,
    ): String {
        val message = id(invite.n)
        val calendarId = calendar?.let { "\"$it\"" } ?: "null"
        val eventId = objectId?.let { "\"$it\"" } ?: "null"
        return """
            {"message_id":"$message","method":"REQUEST","status":"$status","uid":"uid-${invite.n}","summary":"$summary",
             "dtstart":"2026-11-20T09:00:00+00:00","dtend":"2026-11-20T10:30:00+00:00","all_day":false,
             "location":"Room 4 · https://meet.google.com/abc-defg-hij",
             "organizer":{"email":"olga@example.com","cn":"Olga Organizer"},
             "attendees":[{"email":"alex@example.com","cn":"Alex Example","partstat":"needs-action","role":"req-participant"},
                          {"email":"ada@example.com","cn":"Ada Lovelace","partstat":"accepted","role":"req-participant"}],
             "own_address":"alex@example.com","sequence":0,"calendar_id":$calendarId,"calendar_name":null,
             "object_id":$eventId,"error":null,"own_reply":null,"from_addr":"olga@example.com"}
            """.trimIndent()
    }

    private val event =
        """
        {"object_id":"$EVENT","recurrence_id":null,"calendar_id":"$CALENDAR","uid":"uid-2","summary":"Team offsite",
         "dtstart":"2026-11-20T09:00:00+00:00","dtend":"2026-11-20T10:30:00+00:00","tz":"Europe/Berlin","all_day":false,
         "location":"Room 4 · https://meet.google.com/abc-defg-hij","description":"Agenda: https://example.com/agenda",
         "status":"confirmed","sequence":0,"rrule":"FREQ=MONTHLY;BYDAY=3FR",
         "organizer":{"email":"olga@example.com","cn":"Olga Organizer"},
         "attendees":[{"email":"alex@example.com","cn":"Alex Example","partstat":"needs-action","role":"req-participant"},
                      {"email":"ada@example.com","cn":"Ada Lovelace","partstat":"accepted","role":"req-participant"}],
         "partstat":"needs-action","is_recurring":true,"is_exception":false,"pending":false,"sync_error":null,
         "own_reply":null,"source_message_id":"${id(2)}","read_only":false,"reminders":[],"transparency":"opaque"}
        """.trimIndent()

    private val calendars =
        """
        [{"id":"$CALENDAR","dav_account_id":"00000000-0000-4000-8000-0000000007d1","dav_account_name":"Calendar",
          "display_name":"Personal","color":"#22c55e","color_override":null,"is_visible":true,"is_enabled":true,
          "read_only":false,"identity_id":"$IDENTITY","intake":"import","supported_components":["VEVENT"],
          "holds_events":true,"sync_error":null,"initial_sync_done":true,"total_count":42,
          "default_reminder_minutes":null,"reminders_enabled":null,"resolved_default_reminder_minutes":null}]
        """.trimIndent()

    val routes: Map<String, String> =
        buildMap {
            put(
                "GET /api/accounts/${Fixtures.PRIVATE_ACCOUNT}/messages?folder_id=$RECEIPTS",
                """{"messages":[${unlinked.summary},${imported.summary}],"has_more":false,"as_of":"2026-11-14T09:00:00+00:00"}""",
            )
            for (invite in listOf(unlinked, imported)) {
                put("GET /api/messages/${id(invite.n)}/thread", """{"messages":[${invite.detail}]}""")
                put("GET /api/messages/${id(invite.n)}", invite.detail)
                put(
                    "POST /api/messages/${id(invite.n)}/action",
                    """{"message_id":"${id(invite.n)}","action":"mark_read","success":true,"applied":true}""",
                )
            }
            put("GET /api/calendar/invitations/${id(1)}", invitation(unlinked, "unlinked", "Design review", null, null))
            put(
                "POST /api/calendar/invitations/${id(1)}/import",
                invitation(unlinked, "imported", "Design review", CALENDAR, EVENT),
            )
            put(
                "GET /api/calendar/invitations/${id(2)}",
                invitation(imported, "imported", "Team offsite", CALENDAR, EVENT),
            )
            put("GET /api/calendars", calendars)
            put("GET /api/calendar/events/$EVENT", event)
            put(
                "POST /api/calendar/events/$EVENT/respond",
                event.replace(
                    "\"partstat\":\"needs-action\",\"is_recurring\"",
                    "\"partstat\":\"accepted\",\"is_recurring\"",
                ),
            )
        }
}
