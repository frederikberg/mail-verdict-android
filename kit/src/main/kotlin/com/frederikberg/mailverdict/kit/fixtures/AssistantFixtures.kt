package com.frederikberg.mailverdict.kit.fixtures

/**
 * Canned answers for the assistant: a list of chats, and one chat holding an item of every kind the
 * contract names plus one of a kind it does not, written with the sentences the server's own API
 * description uses as examples. Mail, names and dates are invented.
 */
object AssistantFixtures {
    const val CHAT = "00000000-0000-4000-8000-0000000007c1"
    const val SETUP_CHAT = "00000000-0000-4000-8000-0000000007c2"
    const val RULE_CHAT = "00000000-0000-4000-8000-0000000007c3"
    const val CONTACT = "00000000-0000-4000-8000-0000000007d1"
    const val EVENT = "00000000-0000-4000-8000-0000000007e1"
    private const val MAIL = "00000000-0000-4000-8000-000000000001"
    private const val INBOX = "00000000-0000-4000-8000-0000000001f1"

    private fun item(
        id: String,
        kind: String,
        fallback: String,
        fields: String,
        version: Int = 3,
    ): String {
        // The id's last digits are the item's place in the transcript.
        val seq = id.toInt() - 1000
        return """{"id":"00000000-0000-4000-8000-00000000$id","chat_id":"$CHAT","seq":$seq,
            |"version":$version,"run_id":null,"created_at":"2026-12-10T13:02:00+00:00",
            |"updated_at":"2026-12-10T13:02:00+00:00","fallback_text":"$fallback","kind":"$kind",$fields}
            """.trimMargin()
    }

    private const val CLIMBING_CHIP =
        """{"kind":"mail","id":"$MAIL","label":"Climbing on Saturday?","detail":"Lena Hofmann",
           "account_id":"${Fixtures.PRIVATE_ACCOUNT}","folder_id":"$INBOX","date":"2026-12-10T08:07:00+00:00"}"""

    private const val BOOK_CLUB_CHIP =
        """{"kind":"thread","id":"$MAIL","label":"Book club: next date","detail":"Mira",
           "account_id":"${Fixtures.PRIVATE_ACCOUNT}"}"""

    private const val EVENT_CHIP =
        """{"kind":"event","id":"$EVENT","label":"Climbing with Lena","detail":"Sat 12 Dec, 10:00, in Personal",
           "collection_id":"00000000-0000-4000-8000-0000000007f1","starts_at":"2026-12-12T09:00:00+00:00",
           "ends_at":"2026-12-12T12:00:00+00:00","all_day":false,"color":"#2E7D32"}"""

    private const val DEALS_CHIP =
        """{"kind":"mail","id":"00000000-0000-4000-8000-000000001046","label":"Week 49 deals","detail":"Shop",
           "account_id":"${Fixtures.PRIVATE_ACCOUNT}","folder_id":"$INBOX"}"""

    private const val SALE_CHIP =
        """{"kind":"mail","id":"00000000-0000-4000-8000-000000001047","label":"Winter sale","detail":"Shop",
           "account_id":"${Fixtures.PRIVATE_ACCOUNT}","folder_id":"$INBOX"}"""

    private const val CONTACT_CHIP =
        """{"kind":"contact","id":"$CONTACT","label":"Tom Rivers","address":"tom@rivers-family.example"}"""

    private val items: List<String> by lazy {
        listOf(
            item(
                "1001",
                "user_message",
                "What still needs an answer from me? Put Saturday's climbing in my calendar and file the hosting invoice.",
                """"text":"What still needs an answer from me? Put Saturday's climbing in my calendar and file the hosting invoice.",
                |"attachments":[{"id":"00000000-0000-4000-8000-000000001019","filename":"hosting-invoice.pdf",
                | "content_type":"application/pdf","size_bytes":48000}],"chips":[]
                """.trimMargin(),
            ),
            item(
                "1002",
                "activity",
                "Looked at 14 mails and your calendar",
                """"state":"done","summary":"Looked at 14 mails and your calendar","steps":[
                |{"id":"s1","sentence":"Searched your mail for unanswered questions","state":"done","chips":[],"external":false},
                |{"id":"s2","sentence":"Checked Saturday in your calendar","state":"done","chips":[],"external":false},
                |{"id":"s3","sentence":"Looked up the climbing hall's opening hours on the web","state":"done","chips":[],"external":true},
                |{"id":"s4","sentence":"Searched your mail by meaning for the invoice","state":"failed","chips":[],"external":false,
                | "error":"Searching by meaning isn't available on this server right now; search by words instead."}]
                """.trimMargin(),
            ),
            item(
                "1003",
                "assistant_text",
                "Two mails wait for your answer.",
                """"text":"Two mails wait for your answer:\n\n- [[chip:0]] Lena asks if you are in; the hall opens at **10**.\n- [[chip:1]] Mira suggests *Thursday the 17th* at hers.\n\nSaturday morning was free, so I added the climbing. See the [hall's page](https://climbing.example/hours).",
                |"chips":[$CLIMBING_CHIP,$BOOK_CLUB_CHIP],"sources":[$CLIMBING_CHIP,$BOOK_CLUB_CHIP],"streaming":false
                """.trimMargin(),
            ),
            item(
                "1004",
                "receipt",
                "Created an event and moved a mail",
                """"rows":[
                |{"id":"00000000-0000-4000-8000-000000001041","icon":"event","sentence":"Created the event Climbing with Lena",
                | "chips":[$EVENT_CHIP],"status":"ok","can_undo":true,"at":"2026-12-10T13:02:00+00:00"},
                |{"id":"00000000-0000-4000-8000-000000001042","icon":"move","sentence":"Moved Invoice 4411 to Receipts",
                | "chips":[],"status":"ok","can_undo":true,"at":"2026-12-10T13:02:00+00:00"},
                |{"id":"00000000-0000-4000-8000-000000001043","icon":"tag","sentence":"Could not tag Invoice 4411 with Tax 2026",
                | "chips":[],"status":"failed","error":"The mail server refused the tag.","can_undo":false,"at":"2026-12-10T13:02:00+00:00"},
                |{"id":"00000000-0000-4000-8000-000000001044","icon":"move","sentence":"Moved “Week 49 deals” to Newsletters",
                | "chips":[$DEALS_CHIP],"status":"ok","can_undo":true,"at":"2026-12-10T13:02:00+00:00","call_id":"call-file"},
                |{"id":"00000000-0000-4000-8000-000000001045","icon":"move","sentence":"Moved “Winter sale” to Newsletters",
                | "chips":[$SALE_CHIP],"status":"ok","can_undo":true,"at":"2026-12-10T13:02:00+00:00","call_id":"call-file"}]
                """.trimMargin(),
            ),
            item(
                "1005",
                "confirmation",
                "3 changes wait for a yes",
                """"state":"open","title":"Waiting for you · 3 changes","selectable":true,"warnings":[],
                |"rows":[
                |{"id":"00000000-0000-4000-8000-000000001051","sentence":"Move 23 mails to Archive","total_count":23,
                | "chips":[$CLIMBING_CHIP],"changes":[]},
                |{"id":"00000000-0000-4000-8000-000000001052","sentence":"Star Climbing on Saturday?","chips":[$CLIMBING_CHIP],"changes":[]},
                |{"id":"00000000-0000-4000-8000-000000001053","sentence":"Move the climbing to Friday","chips":[$EVENT_CHIP],
                | "changes":[{"label":"Time","before":"Thu 14:00","after":"Fri 10:00"}]}],
                |"actions":[{"id":"approve","label":"Do all 3","style":"primary"},
                |{"id":"approve_selected","label":"Do the ticked ones","style":"secondary"},
                |{"id":"decline","label":"None","style":"secondary"}],
                |"answer":null,"expires_at":"2026-12-11T13:02:00+00:00"
                """.trimMargin(),
                version = 4,
            ),
            item(
                "1006",
                "send_preview",
                "A mail to Tom waits to be sent",
                """"state":"open","account_id":"${Fixtures.PRIVATE_ACCOUNT}","draft_message_id":"00000000-0000-4000-8000-000000001060",
                |"from_identity":{"identity_id":"00000000-0000-4000-8000-0000000004a1","account_id":"${Fixtures.PRIVATE_ACCOUNT}",
                | "address":"alex@example.com","name":"Alex Example"},
                |"from_options":[{"identity_id":"00000000-0000-4000-8000-0000000004a1","account_id":"${Fixtures.PRIVATE_ACCOUNT}",
                | "address":"alex@example.com","name":"Alex Example"},
                | {"identity_id":"00000000-0000-4000-8000-0000000004a2","account_id":"${Fixtures.PRIVATE_ACCOUNT}",
                | "address":"alex@team.example.com","name":"Alex Example"}],
                |"to":[{"address":"tom@rivers-family.example","name":"Tom Rivers","known":false}],"cc":[],"bcc":[],
                |"subject":"Fwd: Your ticket: Aachen to Utrecht, 14 Dec",
                |"body_text":"Hi Tom, here is the ticket for Monday. Seat 54, coach 7, change in Venlo.\n\nSee you at Aachen Hbf at 8!\nAlex",
                |"attachments":[{"id":null,"filename":"ticket.pdf","content_type":"application/pdf","size_bytes":182000}],
                |"warnings":[{"code":"unknown_recipient","level":"caution",
                | "text":"Not in your contacts, and you have never written to this address."}],
                |"actions":[{"id":"send","label":"Send","style":"primary"},{"id":"edit","label":"Edit","style":"secondary"},
                | {"id":"keep","label":"Keep as draft","style":"secondary"}],
                |"answer":null
                """.trimMargin(),
                version = 5,
            ),
            item(
                "1007",
                "rule_proposal",
                "A new rule waits for Accept",
                """"state":"open","title":"New rule · waiting for you",
                |"rules":[{"stage_id":"release-notes","name":"Release Notes to Newsletters","change":"added",
                | "sentence_before":null,"sentence_after":"If sender is news@releases.example, move to Newsletters and mark read",
                | "text_before":null,"text_after":"{}","diff":[]}],
                |"accounts":[{"kind":"account","id":"${Fixtures.PRIVATE_ACCOUNT}","label":"Private","address":"alex@example.com"}],
                |"test":{"sample_size":100,"matched_before":0,"matched_after":6,"examples":[$CLIMBING_CHIP],"catches_origin":true},
                |"warnings":[{"code":"too_broad","level":"danger","stage_id":"release-notes",
                | "text":"It would have caught 6 of your last 100 mails."}],
                |"actions":[{"id":"accept","label":"Accept","style":"primary"},{"id":"decline","label":"Decline","style":"secondary"}],
                |"answer":null
                """.trimMargin(),
                version = 6,
            ),
            item(
                "1008",
                "secret_request",
                "The assistant needs the app password",
                """"state":"open","prompt":"Enter the app password you just made","field_label":"App password",
                |"secret_name":"password","help_url":"https://myaccount.example.com/apppasswords","help_label":"How to make one",
                |"actions":[{"id":"cancel","label":"Cancel","style":"secondary"}]
                """.trimMargin(),
            ),
            item(
                "1009",
                "connection_test",
                "Tested the sign-in",
                """"state":"passed","title":"Connection test",
                |"rows":[{"id":"incoming","label":"Incoming mail","status":"ok","text":"signed in","host":"imap.example.com"},
                |{"id":"outgoing","label":"Outgoing mail","status":"unchecked","text":"Checked when you send your first mail",
                | "host":"smtp.example.com"},
                |{"id":"folders","label":"Folders","status":"ok","text":"12 folders found"}],
                |"account":{"kind":"account","id":"${Fixtures.PRIVATE_ACCOUNT}","label":"Private","address":"alex@example.com"},
                |"folders_synced":3,"folders_total":12
                """.trimMargin(),
            ),
            item(
                "1010",
                "summary_divider",
                "Earlier messages were summarised",
                """"text":"Earlier messages summarised for the assistant","note":"Everything above stays here for you.",
                |"summary":"Alex asked about open questions in their mail; two climbing and book club mails wait."
                """.trimMargin(),
            ),
            item(
                "1011",
                "weather_card",
                "A card this app does not know yet, shown as its fallback line",
                """"temperature":4""",
            ),
            item(
                "1012",
                "notice",
                "The run paused after 25 steps",
                """"code":"step_limit","level":"warning","text":"The assistant has taken 25 steps. Go on?",
                |"actions":[{"id":"continue","label":"Continue","style":"primary"},{"id":"stop","label":"Stop","style":"secondary"}],
                |"answer":null
                """.trimMargin(),
            ),
        )
    }

    private fun chat(
        id: String,
        title: String,
        preview: String,
        kind: String,
        status: String,
        updated: String,
        waitingItem: String? = null,
    ) = """{"id":"$id","title":"$title","title_is_auto":true,"preview":"$preview","starter_kind":"$kind",
        |"status":"$status","waiting_item_id":${waitingItem?.let { "\"$it\"" }},"version":6,
        |"created_at":"2026-12-10T09:00:00+00:00","updated_at":"$updated"}
        """.trimMargin()

    private val chats: List<String> =
        listOf(
            chat(
                CHAT,
                "Loose ends this week",
                "Saturday morning was free, so I added the climbing.",
                "blank",
                "waiting",
                "2026-12-10T13:02:00+00:00",
                waitingItem = "00000000-0000-4000-8000-000000001005",
            ),
            chat(RULE_CHAT, "Release notes to Newsletters", "Rule saved.", "rule", "idle", "2026-12-10T10:40:00+00:00"),
            chat(
                SETUP_CHAT,
                "Set up Gmail",
                "Your account works. I named it Gmail.",
                "setup_mail",
                "idle",
                "2026-12-09T08:47:00+00:00",
            ),
        )

    private val detail =
        """{"id":"$CHAT","title":"Loose ends this week","title_is_auto":true,
        |"preview":"Saturday morning was free, so I added the climbing.",
        |"starter":{"kind":"blank"},"starter_kind":"blank","status":"waiting",
        |"waiting_item_id":"00000000-0000-4000-8000-000000001005","version":6,"origin":null,
        |"secrets":[{"name":"password","state":"refused","created_at":"2026-12-10T12:50:00+00:00",
        | "expires_at":"2026-12-10T13:50:00+00:00"}],
        |"context_tokens":21000,"compact_at_tokens":100000,
        |"created_at":"2026-12-10T09:00:00+00:00","updated_at":"2026-12-10T13:02:00+00:00"}
        """.trimMargin()

    /** The chat holding an item of every kind, as `GET .../items` answers it. */
    val itemsPage: String by lazy { """{"items":[${items.joinToString(",")}],"version":6,"has_more":false}""" }

    val routes: Map<String, String> by lazy {
        mapOf(
            "GET /api/assistant" to
                """{"available":true,"unavailable_reason":null,"provider":"Example AI","provider_notice_pending":false,"web_lookup":true,
                |"allowance":{"limited":true,"used_fraction":0.34,"exhausted":false,"resets_at":"2027-01-01T00:00:00+00:00","used_eur":1.27},
                |"own_key":{"configured":false,"applies":true,"hint":null,"used_eur":null},
                |"waiting_chats":1,"attachment_content_types":["image/png","image/jpeg","application/pdf"],
                |"max_attachment_bytes":10000000}
                """.trimMargin(),
            "POST /api/assistant/chats/list" to """{"chats":[${chats.joinToString(",")}],"next_cursor":null}""",
            "GET /api/assistant/chats/$CHAT" to detail,
            "GET /api/assistant/chats/$CHAT/items" to itemsPage,
            "GET /api/assistant/notes" to
                """{"body":"The Personal calendar is mine; Family is shared with Sam.",
                |"assistant_body":"You file invoices under Receipts.\nYou answer climbing mails within a day.",
                |"updated_at":"2026-12-01T10:00:00+00:00"}
                """.trimMargin(),
            "GET /api/settings/assistant" to
                """{"ask_before_changes":false,"show_technical_details":false,"provider_notice_acknowledged_provider":"Example AI"}""",
            "GET /api/calendar/events/$EVENT" to
                """{"object_id":"$EVENT","recurrence_id":null,"calendar_id":"00000000-0000-4000-8000-0000000007f1",
                |"uid":"climbing-1@example.com","summary":"Climbing with Lena","dtstart":"2026-12-12T09:00:00+00:00",
                |"dtend":"2026-12-12T12:00:00+00:00","tz":"Europe/Berlin","all_day":false,"location":"Climbing hall, Aachen",
                |"description":"Lunch afterwards at the place by the river.","status":"CONFIRMED","sequence":0,"rrule":null,
                |"organizer":{"email":"lena@example.com","cn":"Lena Hofmann"},"attendees":[],"partstat":null,
                |"is_recurring":false,"is_exception":false,"pending":false,"sync_error":null,"own_reply":null,
                |"source_message_id":null,"read_only":false,"reminders":[],"transparency":"opaque"}
                """.trimMargin(),
            "GET /api/contacts/$CONTACT" to
                """{"id":"$CONTACT","addressbook_id":"00000000-0000-4000-8000-0000000007a1","addressbook_name":"Contacts",
                |"read_only":false,"summary":"Tom Rivers","emails":[{"email":"tom@rivers-family.example","type":"home"}],
                |"organization":null,"title":null,"phones":[{"number":"+49 241 555 0100","type":"cell"}],
                |"addresses":[{"text":"Lindenstraße 4, 52062 Aachen","label":"home"}],"birthday":"1990-04-12","urls":[],
                |"notes":null,"categories":["Family"],"photo":null}
                """.trimMargin(),
        )
    }
}
