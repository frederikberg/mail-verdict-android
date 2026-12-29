package com.frederikberg.mailverdict.kit.fixtures

/**
 * Canned orders and tickets: invented merchants, journeys and codes. Days are fixed, so a screenshot
 * taken on another day splits the timeline elsewhere; tests pass their own today.
 */
object OrderFixtures {
    const val TODAY = "2026-11-20"
    const val TRAIN = "00000000-0000-4000-8000-0000000007a1"
    const val CONCERT = "00000000-0000-4000-8000-0000000007a2"
    const val FLIGHT = "00000000-0000-4000-8000-0000000007a3"
    const val MUSEUM = "00000000-0000-4000-8000-0000000007a4"
    const val HEADPHONES = "00000000-0000-4000-8000-0000000007b1"
    const val GROCERIES = "00000000-0000-4000-8000-0000000007b2"
    const val TRAIN_CODE = "00000000-0000-4000-8000-0000000007c1"

    private fun item(
        id: String,
        merchant: String,
        subject: String,
        status: String,
        icon: String,
        kind: String,
        day: String?,
        end: String? = null,
        open: Boolean = true,
        favorite: Boolean = false,
        sealed: Boolean = false,
        mails: Int = 1,
        files: Int = 0,
        preview: String,
        last: String,
    ) = """
        {"id":"$id","merchant":"$merchant","subject":"$subject","status":"$status","title":"$subject",
         "is_open":$open,"icon":"$icon","summary_preview":"$preview",
         "first_mail_at":"2026-11-01T09:00:00+00:00","last_mail_at":"$last","mail_count":$mails,
         "account_ids":["${Fixtures.PRIVATE_ACCOUNT}"],"text_stale":false,"updated_at":"$last",
         "is_favorite":$favorite,"is_sealed":$sealed,"open_set_by":"ai","expected_until":null,
         "kind":"$kind","kind_set_by":"ai","event_start":${day?.let { "\"$it\"" }},
         "event_end":${end?.let { "\"$it\"" }},"timeline_date":${day?.let { "\"$it\"" }},
         "first_activity_at":"2026-11-01T09:00:00+00:00","last_activity_at":"$last","file_count":$files}
        """.trimIndent()

    private val train =
        item(
            TRAIN,
            "Rail Express",
            "Aachen to Berlin, ICE 945",
            "ticket issued",
            "train",
            "ticket",
            "2026-11-22",
            favorite = true,
            preview = "Coach 7, seat 64. Departs 09:12 from Aachen Hbf.",
            last = "2026-11-18T19:40:00+00:00",
        )
    private val concert =
        item(
            CONCERT,
            "Stadthalle",
            "Evening concert, two seats",
            "confirmed",
            "ticket",
            "ticket",
            "2026-12-05",
            preview = "Doors open 19:00, row 12.",
            last = "2026-11-12T10:00:00+00:00",
        )
    private val flight =
        item(
            FLIGHT,
            "North Air",
            "Düsseldorf to Lisbon",
            "checked in",
            "plane",
            "ticket",
            "2026-11-20",
            end = "2026-11-24",
            preview = "Gate closes 06:35. Return on the 24th.",
            last = "2026-11-19T21:15:00+00:00",
        )
    private val museum =
        item(
            MUSEUM,
            "City Museum",
            "Exhibition entry",
            "used",
            "ticket",
            "ticket",
            "2026-11-02",
            open = false,
            preview = "Entry for one adult.",
            last = "2026-11-02T08:00:00+00:00",
        )
    private val headphones =
        item(
            HEADPHONES,
            "Sound Shop",
            "Wireless headphones",
            "shipped",
            "package",
            "order",
            null,
            mails = 3,
            files = 1,
            preview = "Arrives Friday, tracked by parcel service.",
            last = "2026-11-19T14:02:00+00:00",
        )
    private val groceries =
        item(
            GROCERIES,
            "Green Grocer",
            "Weekly delivery",
            "delivered",
            "food",
            "order",
            null,
            open = false,
            sealed = true,
            preview = "Delivered on Monday, receipt attached.",
            last = "2026-11-16T17:30:00+00:00",
        )

    private fun page(vararg items: String) = """{"items":[${items.joinToString(
        ",",
    )}],"has_more":false,"next_cursor":null}"""

    /** One full ticket with a code, facts, a gone mail and an added file. */
    val trainDetail =
        """
        {"id":"$TRAIN","merchant":"Rail Express","subject":"Aachen to Berlin, ICE 945","status":"ticket issued",
         "title":"Aachen to Berlin","is_open":true,"icon":"train",
         "summary_preview":"Coach 7, seat 64. Departs 09:12 from Aachen Hbf.",
         "first_mail_at":"2026-11-10T09:00:00+00:00","last_mail_at":"2026-11-18T19:40:00+00:00","mail_count":2,
         "account_ids":["${Fixtures.PRIVATE_ACCOUNT}"],"text_stale":false,"updated_at":"2026-11-18T19:40:00+00:00",
         "is_favorite":true,"is_sealed":false,"open_set_by":"ai","expected_until":"2026-11-22","kind":"ticket",
         "kind_set_by":"ai","event_start":"2026-11-22","event_end":null,"timeline_date":"2026-11-22",
         "first_activity_at":"2026-11-10T09:00:00+00:00","last_activity_at":"2026-11-18T19:40:00+00:00","file_count":1,
         "summary":"Your **ICE 945** leaves Aachen Hbf at **09:12** on Sunday.\n\n- Coach 7, seat 64\n- Change in Cologne, 4 minutes",
         "facts":[
          {"id":"$TRAIN_CODE","kind":"code","label":"Ticket code","value":"","carrier":null,"tracking_url":null,
           "code":{"format":"Aztec","payload_text":null,"image_url":"/api/orders/$TRAIN/codes/$TRAIN_CODE.png","page":1},
           "document_id":null},
          {"id":"00000000-0000-4000-8000-0000000007c2","kind":"booking_code","label":"Booking","value":"QX7P2M",
           "carrier":null,"tracking_url":null,"code":null,"document_id":null},
          {"id":"00000000-0000-4000-8000-0000000007c3","kind":"seat","label":"Seat","value":"Coach 7, seat 64",
           "carrier":null,"tracking_url":null,"code":null,"document_id":null},
          {"id":"00000000-0000-4000-8000-0000000007c4","kind":"amount","label":"","value":"€ 49.90",
           "carrier":null,"tracking_url":null,"code":null,"document_id":null},
          {"id":"00000000-0000-4000-8000-0000000007c5","kind":"link","label":"Manage booking",
           "value":"https://rail.example/booking/QX7P2M","carrier":null,"tracking_url":null,"code":null,"document_id":null}],
         "mails":[
          {"key":"00000000-0000-4000-8000-0000000007d1","account_id":"${Fixtures.PRIVATE_ACCOUNT}",
           "message_id":"00000000-0000-4000-8000-000000000001","thread_id":null,"location":"mailbox",
           "folder_id":"00000000-0000-4000-8000-0000000001f1","is_seen":true,"subject":"Your booking QX7P2M",
           "from_addr":"Rail Express <tickets@rail.example>","received_at":"2026-11-10T09:00:00+00:00","attached_by":"ai"},
          {"key":"00000000-0000-4000-8000-0000000007d2","account_id":"${Fixtures.PRIVATE_ACCOUNT}",
           "message_id":null,"thread_id":null,"location":"gone","folder_id":null,"is_seen":null,
           "subject":"Seat reservation changed","from_addr":"tickets@rail.example",
           "received_at":"2026-11-18T19:40:00+00:00","attached_by":"ai"}],
         "documents":[
          {"id":"00000000-0000-4000-8000-0000000007e1","source":"mail",
           "message_id":"00000000-0000-4000-8000-000000000001","attachment_id":"00000000-0000-4000-8000-0000000007e9",
           "file_id":null,"filename":"ticket-QX7P2M.pdf","content_type":"application/pdf","size_bytes":184320,
           "received_at":"2026-11-10T09:00:00+00:00","page_count":2,"method":"text","barcode_count":1,
           "download_url":"/api/messages/00000000-0000-4000-8000-000000000001/attachments/00000000-0000-4000-8000-0000000007e9"},
          {"id":"00000000-0000-4000-8000-0000000007e2","source":"file","message_id":null,"attachment_id":null,
           "file_id":"00000000-0000-4000-8000-0000000007f1","filename":"seat-plan.jpg","content_type":"image/jpeg",
           "size_bytes":96000,"received_at":"2026-11-12T12:00:00+00:00","page_count":null,"method":"ocr",
           "barcode_count":0,"download_url":"/api/orders/$TRAIN/files/00000000-0000-4000-8000-0000000007f1"}]}
        """.trimIndent()

    /** The rows of the activity view and of the timeline, as the server answers them. */
    val activityPage: String = page(train, headphones, flight, concert, groceries, museum)
    val ticketPage: String = page(concert, train, flight, museum)

    val routes: Map<String, String> =
        mapOf(
            "POST /api/orders/list" to activityPage,
            "POST /api/orders/list?kind=ticket" to ticketPage,
            "GET /api/orders/$TRAIN" to trainDetail,
            // Stored and waiting to be read, as the server answers every added file at first.
            "POST /api/orders/files" to
                """{"file_id":"00000000-0000-4000-8000-0000000007f9","order_id":null,"status":"pending","last_error":null}""",
        )
}
