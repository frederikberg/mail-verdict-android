package com.frederikberg.mailverdict.kit.settings

/**
 * Labels and order of the fields of the server-wide categories, as the web's settings page words them. Several
 * categories share a key with the same meaning (`provider`, `model`, `max_attempts`), so this is one map for all.
 */
object AdminSettingsLabels {
    private val labels: LinkedHashMap<String, String> =
        linkedMapOf(
            "provider" to "Provider",
            "model" to "Model",
            "base_url" to "Server address (custom provider only)",
            "reasoning_effort" to "Reasoning effort",
            "max_tokens" to "Max tokens",
            "call_timeout_seconds" to "Model call timeout (seconds)",
            "decide_provider" to "Order matching: provider",
            "decide_model" to "Order matching: model",
            "decide_base_url" to "Order matching: server address (custom provider only)",
            "decide_reasoning_effort" to "Order matching: reasoning effort",
            "decide_max_tokens" to "Order matching: max tokens",
            "write_provider" to "Order text: provider",
            "write_model" to "Order text: model",
            "write_base_url" to "Order text: server address (custom provider only)",
            "write_reasoning_effort" to "Order text: reasoning effort",
            "write_max_tokens" to "Order text: max tokens",
            "read_provider" to "Image reading: provider",
            "read_model" to "Image reading: model (takes images; empty = OCR only)",
            "read_base_url" to "Image reading: server address (custom provider only)",
            "read_reasoning_effort" to "Image reading: reasoning effort",
            "read_max_tokens" to "Image reading: max tokens",
            "read_below_confidence" to "Image reading: when OCR confidence is below (0-100)",
            "max_retries" to "Max retries",
            "base_delay_seconds" to "Base retry delay (seconds)",
            "max_delay_seconds" to "Max retry delay (seconds)",
            "exponential_base" to "Retry backoff multiplier",
            "lease_seconds" to "Worker lease (seconds)",
            "poll_interval_seconds" to "Poll interval (seconds)",
            "max_attempts" to "Max attempts",
            "unavailable_probe_seconds" to "Retry after unavailable (seconds)",
            "live_max_age_days" to "Ignore mail older than (days)",
            "enabled" to "Enabled",
            "content_chars" to "Characters embedded per message",
            "batch_size" to "Backfill batch size",
            "neighbor_k" to "Similar past messages consulted",
            "neighbor_min_similarity" to "Minimum similarity",
            "query_instructions" to "Search query instruction per embedding model",
            "default_event_duration_minutes" to "Default event duration (minutes)",
            "default_reminder_minutes" to "Default reminder (minutes)",
            "undo_send_seconds" to "Undo window after Send (seconds)",
            "mark_read_on_file_to_archive_or_junk" to "Mark read when filed to Archive or Junk",
            "bell_badge_counts_new_mail" to "Bell badge counts new mail",
            "show_folder_totals" to "Show total message counts",
            "notify_wait_seconds" to "Wait before notifying (seconds)",
            "failed_retry_rounds" to "Later retries of a failed embedding before it is skipped",
            "failed_retry_base_seconds" to "Wait before the first later retry (seconds)",
            "failed_retry_max_seconds" to "Wait between later retries, at most (seconds)",
            "default_monthly_allowance_tokens" to "Tokens a month per person, unless set for them (0: no limit)",
            "max_steps_per_run" to "Steps before it asks whether to go on",
            "compact_at_tokens" to "Chat size at which earlier messages are summarised (tokens)",
            "bulk_confirm_threshold" to "Changes of one kind in one run above which it always asks (0: never)",
            "setup_exempt_runs_per_day" to "Free replies a day per person in chats that set up an account",
            "confirmation_expiry_hours" to "Hours an unanswered question stays open",
            "secret_lifetime_hours" to "Hours a password typed into a chat is kept if no account uses it",
            "web_lookup_enabled" to "Web lookup",
            "language" to "Language of titles and summaries",
            "filter" to "First filter (patterns)",
        )

    /** The keys the table names, in the order a form draws them. */
    val order: List<String> = labels.keys.toList()

    /** The table's label for [key], else the key read as a sentence: `notify_wait_seconds` becomes "Notify wait seconds". */
    fun label(key: String): String = labels[key] ?: UserSettingsCatalog.humanize(key)
}
