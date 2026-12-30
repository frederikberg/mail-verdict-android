# Development

## Setup

- JDK 21.
- The Android SDK with platform 37 and its build-tools; `ANDROID_HOME` points at it, or
  `local.properties` (gitignored) carries `sdk.dir=<path>`. Gradle installs a missing platform
  once the licences are accepted.
- Nothing else: the Gradle wrapper pins Gradle, and every dependency resolves from Google's Maven
  repository and Maven Central.

## Modules

| Module | Kind | Holds |
|---|---|---|
| `:contract` | JVM | The `@Serializable` models of the server's API and the one JSON configuration (`ContractJson`). No behaviour. |
| `:kit` | JVM | Everything the screens need that is not Android: networking, stores, formatting, and the fixture interceptor that serves canned JSON. |
| `:app` | Android | Compose screens, `AppGraph` (the constructor wiring), the activity, the theme, and the debug source set. |

The split keeps logic where a plain JUnit test reaches it in seconds. A view is thin enough when no
bug in it could be caught by a unit test; the two things that need Android itself (token storage,
the browser leg of sign-in) are interfaces in `:kit` with the real implementation in `:app`.

## Authentication and live updates

The server sits behind a login proxy, so a refused request means one of three things, and
`ApiError` tells them apart: a `401` or a bare non-JSON `403` (the proxy rejecting the token) is a
rejected credential; a `403` with a JSON `detail` is the app refusing that one request and leaves the
person signed in; the `detail` `user_disabled` ends the session, and so does a `401` with the `detail`
`device_revoked` or `device_unrecognised` (the server removed this phone from its list of devices, or does not know it), which is not renewed first
since a new token would belong to the same phone. Every request carries `X-Device-Name`
(`DeviceName` sanitises it to at most 64 characters; `DeviceNames` in `:app` picks it).

- A signed-in session is an `AuthMode.Oidc` token set. Nothing is renewed ahead of time except a
  token whose provider stated a lifetime; the normal trigger is a refusal. `TokenRefresher` renews single-flight (the provider rotates refresh tokens, so two
  simultaneous renewals would leave one caller holding a retired token) and stores the new set
  before using it. A rejected refresh token ends the session; an unreachable provider does not.
- `ApiClient` renews and resends a refused request once. `SseClient` does the same for the event
  stream, reconnecting with the last event id so the server replays what was missed (or answers
  `resync`), backing off with jitter, and treating a stream silent for three ping intervals as dead.
- `LiveEventHub` turns each event into a `LiveInvalidation` (the table lives in
  `LiveInvalidation.from`), holding mail bursts for 500 ms so a store refreshes once.
- Beside the sign-in every request carries this phone's device session; *Unlocking the server* has that part.
- Two things need Android and are interfaces in `:kit`: `TokenStore` (where the credential
  survives a restart) and `Connectivity` (the device's network path).

## Signing in and the session

`SessionController` (in `:kit`) owns whether the app has a credential and what is built on it: one
`ApiClient`, one live stream and one `MeStore` per sign-in, closed and replaced on the next. It is
the only place that decides between the signed-out and signed-in screens.

- **Browser sign-in.** The person types the server address; the app reads `GET /api/auth/config`,
  discovers the provider, and opens the authorization address in a Chrome Custom Tab. The provider
  redirects to `mailverdict://auth/callback`, which `RedirectActivity` hands to the controller. The
  controller checks scheme, host and path against the redirect it asked for, then `SignInFlow`
  checks `state` before the code is exchanged. A sign-in the process did not survive (killed
  during the browser leg) reports that it did not complete.
- **Where the credential lives.** `SealedFileTokenStore` writes it to `files/auth.bin`, sealed with
  AES-GCM under a key held in the AndroidKeyStore (`AndroidKeystoreKey`). A file that cannot be
  opened (altered, or its key gone) reads as signed out. The server address is not a secret and is
  kept in `AppPreferences` next to the theme and which overview sections are collapsed.
- **Ending the session.** A credential the server refuses for good (after the renewal in *Authentication and
  live updates*) or a disabled user clears the stored credential and shows the sign-in screen with a notice;
  signing out does the same without one and then, best effort and bounded (`SessionController.releaseDevice`,
  `revokeAtProvider`), cleans up with the credential still in memory: the phone's push subscription is deleted
  (`PushControl.ownSubscriptionRemoval`), the device session is ended (`POST /api/unlock/sign-out`), then the
  sign-in itself with `POST /api/me/sign-ins/current/revoke`, which a phone without a device session may ask
  too, and the provider is asked to revoke the sign-in (the `revocation_endpoint` of its discovery document,
  RFC 7009) so the stored refresh token stops working. Offline, the phone still signs out at once and its
  sign-in is left for the server's list. A `device_revoked` notice says the device was signed out.

The Robolectric tests cover the screens and the redirect plumbing; the real Keystore and the Custom
Tab need a device or emulator. A stand-in server for the emulator only needs `GET /api/auth/config`,
an OIDC discovery document, an authorize page that links to the redirect, and a token endpoint
(plus a revocation endpoint, if sign-out is to be seen revoking);
debug builds accept cleartext to `127.0.0.1`, so `adb reverse` is enough to reach one.

## Unlocking the server

A person's mail on the server is encrypted with keys that open only through something the person holds, and the server
loses them when everything restarts at once. The contract is the server's `docs/unlock.md`; the logic here is `:kit`'s
`unlock/`, the screens `:app`'s `security/`.

- **What the phone holds** is a `DeviceKey` per person: a way-in id, a 32-byte secret made here and the current device
  session. `SealedFileDeviceKeyStore` keeps them in `files/device-keys.bin` under an AndroidKeyStore key of its own, by
  server. It is written before the secret is sent anywhere, with the stage it has reached, so a lost answer is asked for
  again with the same way in. A keystore that does not answer throws; it is never read as holding nothing. Signing out
  puts the way in aside, and signing in again needs no screen. The app's files are in no backup and are not copied to a
  new phone (`data_extraction_rules.xml`).
- **Sealing.** `SecretSealing` seals the secret to the key service's transport key with HPKE: X-Wing through Conscrypt,
  whose native code ships in the APK, or X25519 alone through Tink where that code does not load.
- **`DeviceAccess`** adds the session to every request and answers the two refusals in front of the app:
  `403 device_required` takes a new session, `423 locked` unlocks, and the request goes out once more. One unlocking
  serves every request that waits. A read waits a second for it and then fails like an unreachable server, so the saved
  copy shows; a write waits to the end. `SseClient` does the same for the stream. A new handler for either refusal
  belongs there and nowhere else.
- **Only a JSON `403 {"detail":"refused"}` ends a way in.** A login proxy's bare 403, a 503 or no answer leave it.
- **`DeviceSetupStore`** is what stands between the sign-in and the mailbox (`SessionState.SettingUp`): most of the time
  it unlocks and is gone. A phone removed from another device lands there without being signed out, and keeps its saved
  mail; a different mailbox behind the same sign-in starts with nothing kept.
- **`WaysInStore`** runs on every return to the front: it unlocks a server that would like the keys, shows once a month
  that the way in still opens, and asks about devices waiting to be let in. `CatchingUpWatch` decides when the line
  "Catching up since 03:02" shows and goes.
- **Pushes.** A locked server cannot seal an alert, so its wake is the one push that is not encrypted (`UnlockWake`). Any
  `background` push may be its first step, so each unlocks first.
- **The Mail Key** is never written to saved instance state, a log or a cache file, and a window that shows or takes it
  carries `FLAG_SECURE` (not in fixture mode).
- `SecurityScreensTest` renders every scene. The fingerprint prompt, the password manager, the code scanner and printing
  need a device.

## AI providers

The server sends mail to an AI provider only once its person agreed to the address. `:kit`'s `ai/` holds the answers
(`GET`/`PUT /me/ai-providers`, one `AiProvidersStore` per connection, read again on `ai_providers.changed` and
`settings.changed`) and the words; `:app`'s `ai/` asks: above the mail (overview, mail list, first open) and where the
assistant would answer. Security has the switches, and the Mail Key screen of somebody setting themselves up has one
switch for all of them, stored with *Continue*. While a question is open the card about ways back in waits.

## Checks

```bash
./gradlew ktlintCheck                      # style; ktlintFormat fixes what it can
./gradlew :contract:test :kit:test         # JVM tests, seconds
./gradlew :app:recordRoborazziDebug        # every :app unit test, and writes the screenshots
./gradlew :app:lintDebug :app:assembleDebug
tooling/test-release-scripts.sh            # the release scripts against broken input
```

Pull requests run all of these (`.github/workflows/ci.yml`) behind one aggregate check, `CI ok`.

`:app` unit tests run on the JVM under Robolectric with native graphics. The screenshot tests
write their PNGs under `app/build/outputs/roborazzi/`, but only from the record task;
`testDebugUnitTest` alone passes without writing them. Screenshots are recorded for a reader to
look at, not compared against a baseline. `tooling/screenshots.sh` re-records them and copies them
to `docs/images/`.

## The mail list and the reader

The list's stores live in `:kit` (`maillist/`, `reader/`, `cache/`), its screens in `:app`
(`maillist/`, `reader/`). What the list guarantees is tested on the real screen in
`MailListScrollTest`: the row at the top of the viewport and its offset survive rows arriving or
leaving above it, every row lays out at the one height it was given however long its text, a
different list (another filter, grouping or jump to the newest mail) starts at the top, and a
return from the reader restores the place by row identity. A reader resting at the very top of a
list that starts at the newest message sees new mail arrive there; anyone further down is told how
many rows landed above.

The reader pages through the list it was opened from (`ReaderListSource`, `ReaderPagingStore`): a swipe
or the top bar's arrows settle on the neighbouring message, the list loads further pages as the reader
nears its end, and only the message settled on is marked read. A message opened from search or from an
order has no list behind it and is read on its own. A calendar invitation in a message is a card
(`kit/calendar`) that answers through the invitation routes of the server.

Opening a conversation unfolds its unread mails of the list's own folders (`ReaderReadPolicy`); each counts as read
once it was on the screen, never by being in the conversation. Where the conversation has several mails in the folder,
an action says whether it takes one mail or all of them (`UiAction.ofConversation`, `TriageRequests.forConversation`),
and so does the line with its Undo.

A reader page loads under one rule (`ReaderRequestPolicy`): inline attachments of the server are
fetched by the app with its credential, remote content is blocked until the person asks for
images, and then only images pass. Page script is off.

An HTML body is asked for in its adaptive form (`appearance=adaptive`) when the system web view is
Chromium 123 or newer, the first with CSS `light-dark()` (`ReaderAppearance`). The server pairs every
colour the sender declared with a dark counterpart, and the page only sets `--mv-flow` to `light` or
`dark` (`ReaderDocument`): dark when the app's theme is dark and *Dark theme also darkens mail* is on,
or when the reader's menu chose it for that one message (`SchemeChoices`, per message on the device).
A body answered as written (`body_appearance: plain`, an older web view, or a copy saved before the
field existed) is drawn on white exactly as the sender wrote it.

Every action on a message goes through `ActionQueue` (`kit/actions`): one intent per action, kept
in a file under the app's files directory (one per server, removed on sign-out), delivered one request
at a time per account and in order for any one message. An intent's id is its idempotency key, so
every retry is the same request to the server; a move names the folder the message was seen in, so
it never follows a message somewhere else. What a list or the reader shows is the server's data with
the outstanding intents applied (`IntentProjection`). Tests drive the queue in virtual time against
`FakeTransport`.

The offline cache keeps the overview (unified views, accounts and folders) as last read, the newest page of
each list visited and each conversation opened under
the app's cache directory, one directory per server, and is emptied on sign-out. Fixture mode keeps
nothing. A cold start with the server unreachable shows the saved overview under the load error, whatever its age.

## Writing mail

The composer's logic is `:kit`'s `compose/`, its screens `:app`'s `compose/`. `ComposeReply` derives
recipients, subject, threading headers and the quote of a reply, reply all or forward with the rules
of the server's web app (`ui/src/lib/reply.ts`), and its tests are that file's tests case for case.
The body is a rich-text editor, a platform `EditText` whose formatting lives in `:kit`
(`ComposeEditorText`); Aa above the keyboard opens the format panel. The message goes out as the HTML
the iPhone app writes, with a markdown-flavoured `body_text`, and the `> `-quoted original under it in
both, so a draft saved by either app or the web composer reopens in the others with its quote. A draft is
read back through the quote route and split into text and quote again; a body left unchanged goes out as
the HTML it came in as. Pasted and keyboard-inserted images are inline attachments, named by
`inline_attachment_content_ids`; picked files stay ordinary attachments. A reopened draft reads the quote
route with `keep_inline_images`, so its body keeps the `cid:` images naming its own attachments; those
attachments (matched by `content_id`) come back as the body's inline images, every other file as an
ordinary attachment. Files go as the multipart form of `POST /outbox`.

`ComposerStore` holds one composer from its intent to its submit: leaving with unsaved changes saves
a draft, or keeps the mail on the phone while the server cannot be reached, and deleting asks first.
Every second while something is unsaved a copy goes to a folder of that mail's own, under a directory
per server and person in the app's files (`UnsentMailFolders`; kept on sign-out, nothing in fixture
mode). It leaves only when the mail is sent, saved as a draft or deleted on purpose; Mailboxes lists
what is left (`UnsentMailStore`), and answering the same mail again goes on with it. A send the server
holds for its undo window lands in `UndoSendStore`, which the capsule over the navigation shows until the window passes; Undo cancels it
and reopens the composer with what it held. Tests drive both in virtual time.

A message the server could not send or save, or may have sent, is told of above the mail and in the alerts
(`UnsentNotice`), both with *Open*. `UnsentReopen` fetches it (`GET /outbox/{id}` and its attachments)
and writes it as a kept mail, so the composer treats it like any other; it goes out under a new
idempotency key, and leaving it keeps it on the phone instead of saving a draft. A kept mail with the
server message's id stands for its notice. A mail whose send was never answered takes that id when the
server's entry has the same account, To and subject. Sending or saving it records the id
(`UnsentMailStore.answered`), and the app acknowledges the entries of those ids. Before a mail that may
have arrived is sent, or one whose entry is gone because another device dealt with it, the person is asked.

A request repeated under a key the server knows creates nothing, so its answer is read before it is called a success
(`OutboxCreateResult.unaccepted`): a message given up, taken back on another device, or holding an earlier version
(`repeated: different`) leaves the text in the composer under a new key. After an earlier version went out, sending
asks first, since it is a second message. A mail whose answer is missing, or whose earlier version went out, stays on
the phone when the composer is left, instead of becoming a draft. The share screen's draft reads its answer the same
way.

## The assistant

The assistant's stores are in `:kit` (`assistant/`), its screens in `:app` (`assistant/`).
`tooling/sync-contract.sh` also vendors `sse-payloads.json`, against which the assistant's event models
are checked.

- Files picked for a message are held by `AssistantChatStore` and uploaded into the chat when the message
  is sent, then named in its `attachment_ids`; a chat not opened yet is created first, without the text,
  and the screen moves to it once the message is in. A refusal keeps the text and the files.
- A receipt is shown by `ReceiptLines`: consecutive rows sharing a `call_id` and an outcome fold into one
  line; a failed row never folds.
- Add a mail account opens a `setup_mail` chat from the address alone, which the assistant starts on;
  calendars and contacts are a `setup_dav` chat opened by the person's first message.

## Accounts, rules and settings

The stores are in `:kit` (`accounts/`, `rules/`, `settings/`), the screens in `:app` under
the same names, each as a `Route` (a store wired to the screen) and a stateless `Screen`. The mailbox
overview ends in an Accounts row, and Settings holds the rows for Rules, Mail settings, Unified views,
Account order, Security and Access keys, and for an administrator an Administration section.

- **Add account.** With the assistant, the address alone opens its setup chat (*The assistant*). A person
  with no mail account is asked for that address on the overview itself (`FirstOpenScreen`, which shares
  its field with the setup screen); where the assistant cannot set accounts up, a button opens the form
  instead. The form:
  `AccountPresets` carries the Gmail and iCloud presets of the web (servers, how the
  IMAP name follows from the address, the app-password pages) and `AccountForm` turns the form into
  the `POST /api/accounts` body: a preset asks only for an address and an app password, any other
  server for the full connection. A refusal from the server is shown under the button with the
  typed text kept; passwords are never written into saved instance state.
- **Accounts and identities.** The list shows each account with its state and last sync; the detail
  switches sync, spam detection and orders, changes the emoji, syncs now, deletes, and lists the
  account's sending identities (add, make default, remove). The edit form changes everything the web's
  edit form does except the IMAP host, port and user, which the server fixes at creation.
  `PATCH /accounts/{id}` clears a retention or the glacier sweep only from an explicit `null`, which
  `AccountUpdateRequest.days` writes on the wire.
- **Rules.** A rule is a stage of the person's pipeline document. The list is grouped like the web's
  (Spam, Filing, Forwarding, Orders & tickets), each rule one sentence (`RuleSummaries.describe`, the web's
  `describeRule` with its test cases), with a switch, move up and down inside its group, delete behind
  a confirmation, the folder warnings from `GET /pipeline/health`, pause and resume of the whole list,
  and the history with restore. Per-account spam and orders switches sit above the list. Writing or
  editing a rule and the test dialogs are on the web; Describe a rule opens an
  assistant chat. Pausing sends the whole
  document back, since `PUT /pipeline` reads an omitted stage list as empty.
- **Mail settings.** The settings every person has their own value of (`UserSettingsCatalog`: filing,
  notifications, undo send, orders) are written the moment they change and put back if the server
  refuses. A user-scoped key the server returns that no field names is shown as a plain control, from
  `GET /settings/schema`. The orders filter, a block of JSON, is edited on the web.
- **Administration.** The categories `orders`, `ai`, `assistant`, `semantic`, `retry` and `pipeline`
  (`AdminSettingsCategory`), listed in Settings for `MeResponse.isAdmin` only; the screen itself also
  refuses a person who is not one. Each is a generic form (`AdminSettingsForm`): the keys the server
  returns, labelled ones in the web's order and the rest alphabetically, typed by their JSON literal
  (`1` and `1.0` stay different), minus what the server computes (the `ai` key status, the semantic
  index's `active_*`). A change is one `PUT /settings/{category}` with that key alone; the answer is the
  category as it now reads and replaces what shows. A provider key (`ai` only) is write-only and the answer
  carries `{provider}_api_key_configured` and `_hint`. The orders category also returns the person's own
  keys, which the form shows as well.
- **Unified views and account order.** `UnifiedSetupStore` and `AccountOrderStore` (`:kit`, `settings/`), the
  screens in `:app` under `setup/`. A view's icon, rename and delete are `PATCH`/`DELETE /unified/views`, its
  place in the sidebar `PUT /unified/folder-order` (by view name), and a folder's views
  `PATCH /folders/{id}/prefs` with the folder's whole set; the store reads the set inside a lock, so two quick
  taps never save from the same stale one. The account order is `PUT /account-order`, the order the server
  lists accounts in. Rows reorder by dragging a handle (`ui/ReorderableList.kt`, shared with the folder order),
  saved once on release, with move up and down as accessibility actions.
- **Security** is *Unlocking the server*'s page; `GET /unlock/devices` is the one list of phones and browsers.
- **Folders and image exceptions.** Both open from an account's page. Folders: `GET`/`PUT
  /accounts/{id}/folder-order` and `PATCH /folders/{id}/prefs` (`is_visible`, `pipeline_enabled`); each
  change is shown at once and put back when the server refuses. Image exceptions: `GET` and `DELETE
  /accounts/{id}/image-exceptions`; they are added from the reader.
- **Access keys.** `GET /me/access-keys`, kept current by `access_key.changed`. Signing one out ends its
  sign-in (`POST /me/sign-ins/{id}/revoke`); attaching a key and changing its scopes are on the web.

## Search, alerts and notifications

Search keeps its logic in `:kit` (`search/`): `SearchStore` debounces typing, cancels what a newer
query supersedes, asks twice in semantic mode (the text list shows until the answer by meaning
replaces it) and falls back to the text list when the server answers `503` to a semantic query. An answer
with `catching_up` is said beside the results and asked again until the server is through; it never reads as
"nothing matches". `search_unavailable` is asked again the same way, and what was found before stays. Without the
person's agreement to its provider, search by meaning is not asked at all.

A question that carries typed words, an address, a name or a cursor made of them is a `POST` with a JSON body
(`contract/ListRequests.kt`, `contract/Search.kt`), sent with `isRead = true`: it changes nothing, so it keeps a
read's retries. Fixtures match its fields like query parameters (`FixtureInterceptor`).
`SearchBackend` is the seam the store's timing tests run against in virtual time.

Notifications reach the phone one of two ways, decided once at start by `PushBackendChoice`: through
Google's push service when the build carries a Firebase configuration and Google Play services answer,
through a UnifiedPush distributor otherwise. Both are a `PushControl` the screens read, so the settings
screen and the alert list do not know which one they have. A phone moved from the helper-app path to
Google's has its old subscription removed on the first start, and notifications stay on.

Google's push service (`NativePushController`, `:kit`, `push/`) is the registration the iPhone app uses:

- Turning notifications on takes the install's push token to the push relay (`PushRelayClient`,
  `POST /v1/register` with the app name `mailverdict` and platform `fcm`), which answers with a sealed,
  expiring ticket. The ticket and a 32-byte content key generated on the phone go to the server
  (`POST /api/alerts/subscriptions/native`, under an installation id also generated here). The server
  seals each alert with the key and posts it to the relay under the ticket; the relay forwards it as a
  data-only message, so the app always builds the notification itself.
- `PushEnvelope` opens the sealed blob (AES-256-GCM, the installation id bound as authenticated data);
  `PushEnvelopeTest` opens the server's own test vector. The record holding the key and the token
  (`NativePushRecord`) lives in a file sealed under the AndroidKeyStore, like the sign-in.
- A registration is made again, without the person, when Google issues a new token
  (`MailVerdictFcmService.onNewToken`), when the ticket has less than 30 days left, and when the server
  no longer lists it. Only turning notifications off, or signing out, ends it; either drops the token.
- A `background` push is the server asking the phone to withdraw notifications of alerts read
  elsewhere: `staleAlertIds` asks `POST /api/alerts/lookup` which of the shown ones are gone or
  dismissed, and `resolved` ids inside an alert withdraw theirs directly.
- The app also withdraws stale banners itself: `withdrawOnAlertChanges` runs the same lookup whenever
  the live stream reports an alert change or a resync while signed in, and `MainActivity.onStart` runs
  it each time the app comes to the front. A phone on the helper-app path (Web Push) registers with
  `read_sync`, so the server also sends it a `read-sync` message, `{"type": "read-sync", "resolved":
  [alert ids]}`, which withdraws the named notifications and shows nothing.
- Google's service starts only when notifications are turned on (`firebase_messaging_auto_init_enabled`
  is off in the manifest), so a phone that never does contacts nobody.

Calendar reminders and invitations (`:kit` `push/`: `ReminderPlan`, `ReminderScheduler`,
`ReminderArrival`, `CalendarBanners`, `CalendarNotificationSettings`; `:app` `push/CalendarNotifications`,
`CalendarNotifier`) exist only in a build whose calendar switch is on, and act only while the calendar shows:

- The phone keeps its own alarm for each reminder of the next 48 hours (nearest 40) that the events route
  marks `reminds`, named by the server's reminder id, so it fires without reception. The alarms are kept in
  `files/reminders/pending.json` beside `AlarmManager` (which cannot list them), set to the minute where exact
  alarms are allowed, and set again after a restart, an app update or a zone change by `ReminderBootReceiver`;
  `ReminderRefreshJob` reads the calendar again every few hours. The receivers and the job are declared off in
  the manifest and turned on only by the calendar's notifications.
- A reminder posts under its reminder id (notification id 2), whether its alarm or the server's push got there
  first; `files/reminders/shown.json` lists what has shown, written when something posts, so a late push or a
  late alarm for the same firing posts nothing. A reminder id in a push's `resolved` withdraws the alarm and the
  notification. An invitation posts under its alert id in place of its mail's alert.
- The two device switches (Event reminders, asked once when the calendar first opens; Invitations, on from the
  start) are kept per server on the phone; the subscription's `reminders_enabled`, `invitations_enabled` and
  `time_zone` (a region id, never a fixed offset) follow by `PATCH`, field by field where they differ.

The alert list's System tab holds every non-mail alert and the writes PostIMAP gave up on
(`GET /api/notifications?unacknowledged_only=true`, merged by `AlertsStore`). Acknowledging goes to the
row's own account (`POST /api/accounts/{id}/notifications/{n}/ack`, or `ack-all` per account for
Dismiss all), and the server announces both a new row and an acknowledgement as `notification.new`,
which refreshes the lists and the bell. The bell's number stays the server's own count
(`GET /api/alerts/badge`), which includes these rows. With a registered phone the count is that
subscription's; when the server answers 404 or 403 for it the subscription is gone, so the bell shows
the unscoped count and the push control registers the phone again. A `501` from the list means the connected PostIMAP
is older than 1.3.0 and the tab shows alerts only.

The Firebase project configuration is not in the repository. A build that has `app/google-services.json`
applies the Google services plugin and uses Google's push service where it can; one without compiles and
runs with the helper-app path only, which is what contributors and pull-request checks build. The release
workflow writes the file from the `GOOGLE_SERVICES_JSON` secret.

The helper-app path (`PushController`) registers the distributor's Web Push endpoint, the server sends
standard Web Push to it:

- `PushController` is the state machine: it reads the server's VAPID key, asks the distributor for an
  endpoint (`UnifiedPush.register` with the key), and posts the endpoint to
  `POST /api/alerts/subscriptions`. `PushRegistrar` keeps what the server holds in step with what
  the phone has, and a subscription the server no longer lists is registered again on the next start.
- `MailVerdictPushService` (`:app`, `push/`) receives the distributor's calls in a process that may
  have been started just for them, and `PushNotifier` turns the decrypted payload
  (`{title, body, url, tag}`) into a notification on the mail or system channel. A tap opens the
  message through the same place resolver the mail list uses; an alert that names none leads where its link says (a
  calendar day, the contacts, the accounts, the mailboxes for the line about many new mails), and to the alert list
  for a link the app does not know. A notification for a message also carries Mark as read: `MarkReadReceiver` sends one
  `mark_read` action with the stored sign-in, without opening the app, and takes the notification
  away once the server answered; when it cannot, a toast says the mail is still unread.
- Signing out unregisters from the distributor, forgets the subscription and deletes it on the server
  while the sign-in still works.

The server sends Web Push only to public addresses (it refuses an endpoint that is or resolves to a
loopback or private address, at registration and again at send time), so the helper-app path cannot be
seen against a server and a distributor on one machine: it needs a distributor whose endpoint is public
(an ntfy server on the internet) and a server that can reach it. A debug build without
`google-services.json` takes this path on any emulator, Google Play services or not. Seeing Google's path
needs a build with the configuration, a device with Google Play services (a `google_apis` emulator image
counts), and a server whose `push` config lists a relay that has a Firebase key.

## Against a scratch server

A debug build signs in to a development stack of the server, `scripts/devstack.py` in the
[mail-verdict](https://github.com/frederikberg/mail-verdict) repository, through its own browser sign-in: the
stack runs a token issuer whose authorize page offers its two users, and seeds a mailbox with mail and an
invitation, calendars and contacts.

```bash
python scripts/devstack.py --port 18310 --issuer-port 18311   # in a mail-verdict checkout
adb reverse tcp:18310 tcp:18310
adb reverse tcp:18311 tcp:18311
```

Sign in with `http://127.0.0.1:18310`; debug builds accept cleartext there. `--without-features` makes the
server list no `features`, as one older than the calendar and contacts areas. Every start of the stack makes
new issuer keys and a new database, so the phone is signed out and what was made on the stack before is
gone; steps that restart it go last. The stack has no push (above), and the emulator's airplane mode leaves
`adb reverse` up, so the app reads as offline while its requests still reach the stack.

## Opened from outside the app

`launch/ExternalLaunch` maps the activity's launch intent to a `LaunchTarget` and `DeepLinks` holds it
until the signed-in navigation shows it (a target offered while signed out waits for the sign-in; a
recreated activity does not offer its intent again): a notification tap, a `mailto:` link (`SENDTO` or
`VIEW`, with the `EXTRA_EMAIL`/`CC`/`BCC`/`SUBJECT`/`TEXT` extras a sending app may add, merged by
`MailtoLink.filledFrom`) opening the composer, and three actions open from the launcher's long press
(`res/xml/shortcuts.xml`) and Quick Settings tiles (`LaunchTileService`): New message, Open tickets (the
tickets still open on the timeline at today) and New assistant chat (a blank chat with the keyboard up,
over the chat list). The shortcut actions are written in `shortcuts.xml` and in `ExternalLaunch`;
`ExternalLaunchTest` reads the XML against the code.

Files shared from another app open `share/ShareActivity` (`SEND` and `SEND_MULTIPLE`, any type), which runs
in the sharing app's task and finishes back into it. `SharedItemReader` copies every shared item into the
app's cache first, because the read grant ends with the activity; it refuses anything but another app's
`content:` URI, and a non-image over the server's file limit is left out before it is copied. The kit's
`ShareStore` sends from a scope that outlives the screen: each file to `POST /orders/files`, or all of them
as one draft through `POST /outbox` with one idempotency key per share. `ShareImageFit` re-encodes images
by `ShareImagePlan` (JPEG for Orders, scaled down when large; HEIC to JPEG for a draft) on Android
9 and later; below that an image goes out as it is. A share with no sign-in asks to open the app. A failure
while the screen is not started goes to `ShareFailureNotifier` on the System channel, whose tap reopens
`ShareActivity` on the same share (`ACTION_REOPEN`) while its store still lives, else the app.

## The bar: Mail, Calendar and Contacts

Whether the app offers Calendar and Contacts at all is `CalendarContactsSwitch.areasAreOffered` (`kit/dav`): the
build's switch (on in a release) together with the server listing `calendar_contacts` in `features` of
`GET /api/me`; a fixture run has both. With the switch off, `AppNavigation` builds the mail app's graph alone and asks the
server for nothing new. With it on, the graph holds three nested graphs, one per area, and `kit/shell`'s `Shell`
decides the rest: the bar shows on an area's root, a mail list and Orders, only for a person with a calendar
server and never while several things are selected; a tab opens its area with the stack it was left with
(`openArea`, the navigation's saved back stacks), the tab on show goes back to its root and then to its top (in
Calendar, to today); a
notification, a shortcut or a link opens in Mail and there exactly as without the bar; Back from Calendar or
Contacts returns to Mail. The Calendar tab's number is the calendar store's own invitation count, the one the
List's line shows. The Mail tab carries a dot without a number, in the same amber, while something waits behind the
bell on Mailboxes: the bell's own count (`GET /api/alerts/badge`, read by `AlertsStore`) above zero, handed to the
shell (`Shell.followBell`) and kept for the next start, so the dot is there from the first frame after a restart;
before the server has ever answered, and after a sign-out, there is no dot. `CalendarServersStore` reads `GET /dav-accounts` for the bar and for the servers'
section (`shell/CalendarServersSection`), and the last server removed puts the person back on Mail. Without a
server, Mailboxes has a "Calendar and contacts: Set up" row leading to `AreasSetupScreen`, which "Not interested"
puts away on the phone; the page stays reachable from Settings. What the shell remembers (the area for a cold
start, the last known answer about servers, the row put away, the first-time announcement, the bell's last count) is a small
preferences file of its own, cleared when a fixture run starts afresh.

## The calendar

The calendar is kept on the phone by month (`kit/calendar`, `CalendarStore`): it opens from a copy in the app's
files directory (one per server, removed on sign-out, nothing in fixture mode) and reads again quietly. The copy is
read as the app comes to the front (`CalendarStore.start`), so the calendar's first frame has its rows and its
invitations line, and a month the List asked for before the copy was read shows the copy while that read is out. Months
are read in ranges of three around the reader, as far as 24 months either side of the day the List is centred
on; a day is shown with its events, as free, or as not known (loading, not saved on the phone, failed), never
as free when its month is not known. A `calendar.object` event reads again only the months it touches (a series
reads every known month), and a reconnect or resync reads every known month again. Events created offline wait
in a queue with a uid of their own, so a send repeated after a lost answer creates one event; one the server
refuses stays with its reason. What the List guarantees while it scrolls is measured in `CalendarScrollTest`:
every row lays out at the height it was given before layout, a range landing above the reader leaves the row
they read where it was, the selected day follows only the reader's own scrolling, and nothing above the List
changes height while the reader's finger moves it. Row heights come from the text size and are known before
layout: the time column is as wide as the widest time the phone writes, where that would take too much of the
width the times move onto a line above the title, and words that can wrap (a day's title, a title at large text, a
month the server could not finish) are counted in lines at the row's own width. Nothing above the List depends on
where the reader is: the open month always has six week rows, and what belongs to one month is a row of the List
under that month's name. Day and month names are English, the screen's language; the clock style, the first day
of the week and the week numbers follow the phone's region (ISO where weeks start on Monday), and the week numbers
show unless turned off on the phone in Calendar settings. A fixture run reaches the calendar from the
bar; its events (`EventFixtures`) tell the same story as the iPhone app's fixtures, placed
around the moment of launch, so a screen id shows the same events on both phones.

Months are asked for as spans of days (`start` to an exclusive `end`, at most 100 days, `CalendarRanges`) and the
answer is split back into the months its events touch; a span the server could not finish marks every month of it.
The invitations line shows the server's count (`GET /calendar/invitations/count`), read when the calendar opens or
refreshes and again on `calendar.invitations` and `calendar.object`, since an answer given in another calendar app
reaches the server only as an event change; until the server has answered once the line is absent. The last count
is kept with the calendar's copy. Without one, the count is asked first and a month read landing before it waits for
it (three seconds at most), so the line comes with the first rows; a first count that still answers after the rows
are drawn shows its line at the List's next jump, never over rows being read.

An event's page (`EventPageStore`, `EventPage` in `kit/calendar`) is opened from a List row and shows at once what
the calendar store holds, then reads the event alone (`GET /calendar/events/{id}` with the phone's zone): a newer copy
goes into the List as well, a 404 says the event was deleted and takes it out of the List. What the page shows for
the person's part in the event and its state is worked out in the kit, from the same cases as the iPhone kit's page
model, so both phones draw one page alike. Its fixture events (`EventFixtures.routes(..., pageEvents = true)`) are the
iPhone's for its `c6-*` and `c7-*` pictures.

Answering and the person's own side (`EventOwnSideStore`, `EventReplyConfirmation` in `kit/calendar`) write through
`POST /calendar/events/{id}/respond` and `PATCH /calendar/events/{id}`: an answer is mailed only from the reply
confirmation's Send reply, carries the reminder chosen there, and goes to the occurrence or the series; reminders,
Busy or Free and the calendar are sent alone, as the whole series for a series, which the server mails nobody about.
Which events an answer is for is chosen in the confirmation alone. The confirmation and the reminders' list stay open
until the server took the change and say a refusal in themselves; both, and an answer on its way, belong to the page's
stores in `CalendarEditing` (`:app`), the connection's, so a rotation finds them as they were. The note is kept per
event for as long as the app runs.

The invitations list (`InvitationsStore`, `kit/calendar`) reads `GET /calendar/invitations` and keeps a copy beside the
calendar's; its count, the number of rows it draws, is handed to the calendar after every change, so the line above the
List, the tab's badge and the list agree. "Not now" and its Undo go through `POST /calendar/invitations/set-aside` and
move the row at once; a read that left before a write is never applied over it; an answer given from a row uses the
event page's own answering and takes the row away until the next read. Search (`EventSearchStore`) asks
`POST /calendar/events/search` after a pause in the typing, drops answers for older text, and offline searches the months
the phone holds, saying so; both add the phone's own Birthdays, which no server holds; the sections count only a list
holding every hit. The last searches are kept beside the calendar's copy, so they go at sign-out. Calendar settings write the new-event defaults one key at a time (`PUT /settings/calendar`) and hold
this phone's notification switches; where new events go is the one answer the quick sheet uses
(`CalendarState.newEventDefaults`), and picking the calendar the setting names forgets the phone's own last pick. The
calendars list and a calendar's page write one `PATCH /calendars/{id}` key each, shown at once and put back with a
sentence when refused. Birthdays are drawn by the phone from the contacts it holds (`BirthdayCalendar`), shown or hidden
on this phone, as are declined events and week numbers (`phone.json` beside the calendar's copy). Above the time grids
(on the day name's line) and in the strips (in the row of dots under the number) a birthday is a cake rather than a row
of the all-day area, its target clear of the day's number; Day on a short window, which has no strip, keeps the row.

Creating and changing events is the kit's `QuickEventStore` (the quick sheet), `EventFormStore` (the full form) and
`EventQuestion` (the one question before mail goes out or a whole series changes), with the iPhone kit's cases in
`EventEditingTest`. The sheet reads its line with `EventLineParser` and shows what it understood before anything is
saved; a chip's pick wins over the line for its kind until a newer reading is typed. Both keep a draft
(`EventDrafts`: under the calendar's directory, removed on sign-out, in memory in a fixture run): a new event's is the
whole form with the uid its create goes out under, an edit's only the changed fields and a fingerprint of the event, laid
over the event as it is now when the form opens again. Every write sends `notify`, false unless the question showed the
mail switch and it was on, and the words after it are read from the answer's `mailed`. A create without guests that
cannot reach the server is queued; one with guests is kept as a draft. Deleting an event outside a series that mails
nobody asks nothing: the event leaves every view (`CalendarState.heldDeletes`) and the delete goes to the server once the
Undo's time is over, or at once when the app leaves the front (Undo ends there). It is kept with the calendar's copy
(`held-deletes.json`) from the moment it is made, so an app ended inside the Undo time sends it at its next start; a
server that cannot be reached then keeps it waiting for the next connection, and an event the server already deleted
counts as done. The sheet and the forms live in
`CalendarEditing` (`:app`), the connection's, so a rotation finds them as they were, and every write runs on the
connection's scope, its outcome read from state by whichever screen shows when it lands; the sheet is one host over every
screen (`QuickEventSheetHost`), the form a destination (`EventEditorDestination`). A fixture run keeps its calendar
writes and answers in memory over the canned answers (`FixtureCalendarWrites`), so the screen after a write shows it.

Day, 3 Days, Week and the month view are drawn from `CalendarGridInput` (the store's months by the List's draw rules, with
the queue and the moves under way) by `CalendarGridBuilder` and `CalendarMonthBuilder` in `kit/calendar`, with the
iPhone kit's cases in `CalendarGridTest`. A timed block's title is set by `CalendarBlockTitle` in every grid: word
wrapping in the whole lines the block holds, a word wider than a line cut at its last whole letter, a one-word title
running on, no hyphen, an ellipsis only from 96 dp; its cases are `calendar-cases/block-titles.json`, shared with the
iPhone. The view chosen is kept on the phone (`CalendarViewChoice`); the selected day is
the store's whatever the view, and a day opened from Week, 3 Days or Month keeps the chosen view and has one way back. A
grid is a pager over a fixed day index with one vertical offset for every page; its all-day area shows up to three lanes
and a half and scrolls the rest, its height changing only when a page is turned. Moving an event by dragging it is
`CalendarDrag` (quarter-hour steps under the finger), `CalendarLift` (what lifts, and why not) and `CalendarMoveStore`
(the drop, the one question, Undo by the server's revert or by the previous times); a move mails nobody unless the
question showed the mail switch and it was on. The month view is a list of equal-height week rows over two hundred
years, so nothing is inserted above the reader. These views read the months they show wherever they lie
(`CalendarStore.show`); the List keeps its 24-month edge. `EventFixtures.routes(..., allDayStack = <first day of the
week>)` adds the iPhone's three days full of all-day events for the grids' pictures.

## Fixture mode

A debug build started with the launch flag serves canned data from `:kit`'s `Fixtures` instead of
reaching a server:

```bash
adb shell am start -n com.frederikberg.mailverdict/.MainActivity --ez fixture_mode true
```

Release builds ignore the flag. Its answers to a write are what a server would answer (a new contact is the one
sent and can be changed again, a calendar change stays when the calendars are read again), kept in memory for the
run. A run started afresh begins with a clean shell (the bar's first-time announcement, the area last open); the
same run brought back after the system ended its process keeps where it was, as a phone does.

A fixture run's calendar has a clock of its own (`FixtureClock`): it starts at 14:02 on the day the run starts,
in the phone's zone, as the iPhone app's fixture runs do, and moves on in real time. That minute is the moment of
launch the calendar's fixtures are placed around, so the List tells the same story at any hour.

The fixtures include two calendar invitations in the private account's Receipts folder (one not in a
calendar, one waiting for an answer), and orders and tickets (`OrderFixtures`): an activity list, a
ticket timeline and one ticket with a code. Fixture mode serves JSON only, so a code's image is not
served and the code shows its failure mark.

Calendar and contacts have their own fixtures (`EventFixtures`, `ContactFixtures`): five calendars on one
calendar server, events of every kind the calendar draws (a series, an invitation to answer, a cancelled
event, an event in another time zone, a read-only calendar's day) and an address book with groups,
birthdays, a read-only shared book, a contact with a photo, one with a very long name and one known only by
its number. Their days are counted from the day the app starts and their times
read in the phone's zone, so a screen shows the same week whenever it is looked at; a test passes its own
day and zone to `Fixtures.calendarAndContactRoutes`. A person's mail and events are answered for the address asked
(Lena Hofmann's two addresses have theirs, anyone else none), while a search typed into the search screen still
answers with the inbox. A write answers a canned result. The calendar and
contacts destinations are mounted only while `CalendarContactsSwitch.ON` is true or in a fixture run, and the
bar and every way into them follow the server's answer; a fixture run reaches them from the bar (the fixture has two calendar servers).

## Contacts

The address book is kept whole on the phone (`kit/contacts`): `ContactStore` opens from a copy in the app's
files directory (one per server, removed on sign-out, nothing in fixture mode). The first time it reads every
page of `GET /contacts`, which pages by a key (the shown name and the id), so a contact deleted mid-read shifts
nothing; the first page carries the book's size for the progress line and a sync token. An interrupted read goes
on from its last page. After a whole read, and on every later refresh, `GET /contacts/changes?since=` brings what
changed and what was removed since the token; a `410` (or a token the server never issued) reads the whole book
again. `contact.object` events change single contacts; a burst, an address book change or a resync refresh.
Sections, the group chips and search over every field (phones by their digits) are worked out on the phone
(`ContactBook`). What the list guarantees while it scrolls is measured in `ContactsScrollTest`: every row keeps
one height, contacts arriving above the reader move nothing, and a return lands on the contact that was at the
top. A contact's photo is cached by its version, so a changed picture is fetched again.

The contact form is a page of its own (`ContactEditorRoute`), its logic in the kit: `ContactForm` turns a contact
into the form (a name stored as one string opens split at its last space) and the form into the request, which
sends the name and address in parts and, for an edit, only the fields the person changed, so every other line of
the card stays as another app wrote it. `ContactEditor` keeps a draft of every change (`ContactDrafts`: a new
contact's draft is the whole form; an edit's holds the changed fields and a fingerprint of the contact and is
laid over the contact as it is now) under the address book's directory, and removes it once the server accepted
the save or the person discarded it. `ContactSelection` carries the actions on several contacts and their words.

People are reached from the mail screens through one rule, `Connections` (`kit/contacts`), which answers where a
sender or recipient, a contact, an event or a calendar server leads, and answers nothing while the calendar and
contacts areas are not reachable (offered, and the person has a calendar server), so a mail screen then looks and
acts as it did before: in the reader a tapped sender or recipient opens a menu (their page, a new message, copy the
address, copy every recipient), a phone number in a message opens one too (call, message, and their page for a
contact's number or add to a contact for any other, the number shown and added as the mail writes it) and an
invitation's event details open the event's page; in the composer a recipient's long-press menu shows their page;
in an assistant chat an event, contact or calendar server chip opens its page. A person's page lists their next
events (`PersonEvents`, `POST /calendar/events/search` with each of their addresses as `attendee`) and opens their
latest mails in the reader, paging through the search from or to the address each was found under; the search
takes one address, so "All mail with ..." is a line per address with mail, each with that address's count. The New
contact launcher shortcut is published at runtime (`AreaShortcuts`) only while the contacts area is there.

The work account's Projects folder holds one message per adaptive body the server exports in
`docs/api-contract/appearance-fixtures.json`, vendored beside the contract snapshot and packaged into
`:kit`; opening them in both themes is how the adaptive reader is checked on a real web view, which
Roborazzi does not draw.

## Debug server

A debug build listens on `127.0.0.1:8765` for `/health`, `/state` and `/logs?level=WARN`, and
`/calendar/select?day=2028-10-16` selects a day in the calendar, which moves the List and the views to it however
far away it is.

```bash
adb forward tcp:8765 tcp:8765
curl localhost:8765/state
```

The server and its in-memory log live in `app/src/debug/` and are not part of a release build.
Debug builds also accept cleartext HTTP to `127.0.0.1` and `localhost`, so a development server
reached through `adb reverse` works without TLS.

## The API contract

The server publishes `docs/api-contract/openapi.json` and `sse-events.json`. A snapshot of both
is vendored under `contract/src/test/resources/api-contract/`, together with the commit it was
taken from (`SYNCED_AT`). `ContractTest` checks that every model's fields exist in its schema and
that every required property is modelled; a model not registered in that test is not checked.

```bash
tooling/sync-contract.sh <mail-verdict-sha>
```

is the only writer of the snapshot.

## Releasing

The version is `appVersionName` in `gradle.properties`; the app's `versionCode` is derived from it
(`major * 10000 + minor * 100 + patch`), so every upgrade is accepted by Android.

1. Move the `[Unreleased]` entries of `CHANGELOG.md` into a dated `[X.Y.Z]` section and set
   `appVersionName` to `X.Y.Z`. `tooling/check_release_versions.sh vX.Y.Z` verifies both.
2. Merge that through a pull request once `CI ok` is green.
3. Tag the merge commit, `git tag -a vX.Y.Z -m "Release vX.Y.Z" && git push origin vX.Y.Z`.

The tag runs `.github/workflows/release.yml`: it re-checks the versions, builds the release APK
signed with the keystore held in the repository's Actions secrets, verifies the signature and the
version inside the APK, and publishes a GitHub Release whose notes are the changelog section. A tag
containing `-` is marked as a pre-release.

The same tag then delivers the build to the channels whose credentials the repository holds; a channel
without its credential is skipped with a notice on the run, and the GitHub Release is published before
any of them, so a Firebase or Play outage never holds back the APK:

| Channel | Needs | Delivers |
|---|---|---|
| GitHub Release | nothing beyond the keystore | the signed APK, for Obtainium and direct installs |
| Firebase configuration | secret `GOOGLE_SERVICES_JSON` | `app/google-services.json` is written for the build, so it has Google push; without it the build has the helper-app path only |
| Firebase App Distribution | secret `FIREBASE_SERVICE_ACCOUNT_JSON` (a service account with the *Firebase App Distribution Admin* role), variable `FIREBASE_TESTER_GROUPS` (group aliases, comma-separated) | the APK to those testers, with the release notes |
| Google Play internal testing | secret `PLAY_SERVICE_ACCOUNT_JSON` (a Play Developer API service account with release rights), optional variable `PLAY_RELEASE_STATUS` | the app bundle to the internal track |

The release keystore is the Play *upload* key: Play App Signing holds the key users' devices see, and
the bundle is signed with the upload key only. The first bundle of a new Play app is uploaded by hand
in the Play Console before the API can see the app, and until the app has been published once its
releases are drafts (`PLAY_RELEASE_STATUS=draft`). The manifest asks for `USE_EXACT_ALARM` (the calendar's
reminders), which Play allows only to calendar and alarm apps through a permissions declaration: the Play Console asks
for it when the first bundle carrying the permission is released, and its review can take weeks, so it is filed before
any Play upload is planned. What's-new text is the changelog section as plain
bullets cut to Play's 500 characters (`tooling/play_release_notes.sh`).

A release build needs `RELEASE_KEYSTORE_FILE` (a path) and `RELEASE_KEYSTORE_PASSWORD` in the
environment and fails without them rather than producing an unsigned APK. The key alias is
`release`. Debug builds sign with the SDK's debug key.

Updates install over an existing install only when the signature is the same and `versionCode` is
higher, so the keystore is never regenerated casually: a new key means uninstalling the app first.
