package com.frederikberg.mailverdict.kit.fixtures

/** Canned answers for the spam review queue and the setup screens: invented senders, keys and exceptions. */
object SetupFixtures {
    private const val JUNK = "00000000-0000-4000-8000-0000000001f7"

    private fun spamItem(
        number: Int,
        folderId: String,
        isJunk: Boolean,
        from: String,
        subject: String,
        reasoning: String,
        envelopeSender: String? = null,
    ) = """
        {"message_id":"00000000-0000-4000-8000-00000000b0$number","account_id":"${Fixtures.PRIVATE_ACCOUNT}",
         "folder_id":"$folderId","is_junk":$isJunk,"subject":"$subject","from_addr":"$from",
         "envelope_sender":${envelopeSender?.let { "\"$it\"" }},"received_at":"2026-11-19T07:4$number:00+00:00",
         "snippet":null,"verdict_id":"00000000-0000-4000-8000-00000000c0$number","model_used":"example-model",
         "reasoning":"$reasoning","verdict_created_at":"2026-11-19T07:4$number:30+00:00"}
        """.trimIndent()

    private val spamItems =
        listOf(
            spamItem(
                1,
                MailFixtures.INBOX,
                false,
                "Prize Desk <win@lucky-draw.example>",
                "You have been selected",
                "Unsolicited prize offer asking for personal details.",
                envelopeSender = "bounce@mailer.example",
            ),
            spamItem(
                2,
                JUNK,
                true,
                "Ana Ortiz <ana@partner.example>",
                "Re: invoice 4411",
                "Looks like a reply in an existing thread, but the link target does not match the sender's domain.",
            ),
            spamItem(
                3,
                MailFixtures.INBOX,
                false,
                "deals@shop.example",
                "Last chance: 70% off",
                "Bulk promotion from a sender the person never wrote to.",
            ),
        )

    private fun accessKey(
        subject: String,
        label: String?,
        access: String,
        scopes: String,
        signInId: String?,
        revokedAt: String? = null,
        calendarWriteIds: String = "null",
        lastRefusalAt: String? = null,
    ) = """
        {"subject":"$subject","label":${label?.let { "\"$it\"" }},"user_id":"00000000-0000-4000-8000-0000000000e1",
         "user_display_name":"Alex Example","access":"$access","scopes":$scopes,
         "calendar_write_ids":$calendarWriteIds,"addressbook_write_ids":null,
         "created_at":"2026-10-01T08:00:00+00:00","sign_in_id":${signInId?.let { "\"$it\"" }},
         "first_seen_at":${signInId?.let { "\"2026-10-02T08:00:00+00:00\"" }},
         "last_seen_at":${signInId?.let { "\"2026-11-19T18:30:00+00:00\"" }},
         "revoked_at":${revokedAt?.let { "\"$it\"" }},"last_refusal_at":${lastRefusalAt?.let { "\"$it\"" }}}
        """.trimIndent()

    val routes: Map<String, String> =
        mapOf(
            "GET /api/verdicts/spam-review" to
                """{"items":[${spamItems.joinToString(",")}],"has_more":false,"next_cursor":null}""",
            "GET /api/me/access-keys" to
                "[${accessKey("agent-1", "Calendar assistant", "scoped", """["calendar:write","contacts:read"]""", "k1", calendarWriteIds = """["00000000-0000-4000-8000-0000000000d1"]""", lastRefusalAt = "2026-11-18T10:00:00+00:00")}," +
                "${accessKey("script-2", null, "full", "[]", "k2")}," +
                "${accessKey("old-3", "Backup script", "scoped", """["calendar:read"]""", "k3", revokedAt = "2026-11-10T09:00:00+00:00")}]",
            "GET /api/account-order" to
                """{"order":["${Fixtures.WORK_ACCOUNT}","${Fixtures.PRIVATE_ACCOUNT}"]}""",
            "GET /api/accounts/${Fixtures.PRIVATE_ACCOUNT}/image-exceptions" to
                """[{"id":"00000000-0000-4000-8000-0000000004a1","type":"domain","value":"newsletter.example","created_at":"2026-11-02T08:00:00+00:00"},
                |{"id":"00000000-0000-4000-8000-0000000004a2","type":"sender","value":"billing@shop.example","created_at":"2026-11-12T08:00:00+00:00"}]
                """.trimMargin(),
        ) +
            // Every ruling is accepted, so the queue's rows can be worked through.
            (1..spamItems.size).associate { number ->
                val id = "00000000-0000-4000-8000-00000000b0$number"
                "POST /api/mails/$id/feedback" to """{"success":true,"message_id":"$id","is_spam":true}"""
            }
}
