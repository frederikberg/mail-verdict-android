package com.frederikberg.mailverdict.kit.fixtures

/** The Security page of a person with a phone, two browsers and one agent, in the shapes the server answers. */
object UnlockFixtures {
    private const val USER = "00000000-0000-4000-8000-0000000000e1"
    private const val PHONE = "00000000-0000-4000-8000-0000000007a1"
    private const val LAPTOP = "00000000-0000-4000-8000-0000000007a2"

    private fun device(
        id: String,
        kind: String,
        label: String,
        more: String,
    ) = """{"id":"$id","kind":"$kind","label":"$label","set_up":true,"signed_in":true,"visit":false,"current":false,
        "created_at":"2026-10-02T08:00:00+00:00","last_used_at":"2026-11-13T07:02:00+00:00","proven_at":null,
        "expires_at":null${if (more.isEmpty()) "" else ",$more"}}"""

    val routes: Map<String, String> =
        mapOf(
            "GET /api/unlock/state" to
                """{"user_id":"$USER","person":"set_up","locked":false,"wanted":false,"locked_since":null,
                "device":{"opener_id":"$PHONE","kind":"phone","label":"Alex's Pixel","visit":false,"expires_at":null,
                "proof_due":false},
                "ways_in":{"devices":3,"mail_key":"proven","agent_keys":1,"proven":4,"custody":false},"parked":[]}""",
            "GET /api/unlock/approvals" to "[]",
            "GET /api/unlock/devices" to
                listOf(
                    device(LAPTOP, "browser", "Firefox on the laptop", ""),
                    device(PHONE, "phone", "Alex's Pixel", """"current":true"""),
                    device(
                        "00000000-0000-4000-8000-0000000007a3",
                        "browser",
                        "Library computer",
                        """"visit":true,"expires_at":"2026-11-14T18:30:00+00:00"""",
                    ),
                ).joinToString(",", "[", "]"),
            "GET /api/unlock/agent-keys" to
                """[{"id":"00000000-0000-4000-8000-0000000007b1","subject":"agent-1","label":"Calendar assistant",
                "can_unlock":true,"created_at":"2026-10-02T08:00:00+00:00","last_used_at":null}]""",
            "GET /api/unlock/history" to
                """[{"at":"2026-11-12T02:02:00+00:00","cause":"cold_start","kind":"browser","opener_id":"$LAPTOP",
                "locked_since":"2026-11-12T02:00:00+00:00"}]""",
            "GET /api/unlock/operator-view" to
                """{"summary":"Whoever runs this server can see that you have mail, when it comes and how much of it there is. What it says is encrypted.",
                "now":null,
                "parts":[
                {"id":"mail","title":"Your mail",
                 "locked":"Senders, recipients, subjects, text and attachments.",
                 "seen":"How many mails you have, when each one arrived, and how large it is.",
                 "details":[{"about":"Each mail","visible":["When it arrived.","How large it is."]}],
                 "compares":true,"can_open":[]},
                {"id":"every","title":"Every entry","locked":null,"seen":"When it was made and last changed.",
                 "details":[],"compares":false,"can_open":[]}],
                "compares_means":"Two entries can be told to be equal without being read.",
                "can_open_means":"The server opens these by itself:",
                "beyond":["They could put a changed version of MailVerdict on the server.","They could read the server's memory while it works for you."]}""",
        )
}
