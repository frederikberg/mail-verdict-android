# MailVerdict for Android

[![CI](https://github.com/frederikberg/mail-verdict-android/actions/workflows/ci.yml/badge.svg)](https://github.com/frederikberg/mail-verdict-android/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/frederikberg/mail-verdict-android)](https://github.com/frederikberg/mail-verdict-android/releases)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

Native Android client for [MailVerdict](https://github.com/frederikberg/mail-verdict), a
self-hosted mail client with an AI spam layer. Your mail, folders and the spam verdicts of your own
server in a phone-sized app: a message list with sender avatars that holds still while mail arrives,
a reader that pages from message to message and answers calendar invitations, swipes and a selection
for triage, a composer with formatting and inline images for new mail, replies, forwards and drafts,
a wallet of orders and tickets with codes that open offline, chats with the server's assistant,
notifications with or without Google services, and the screens for accounts, rules, settings and
signed-in devices.

<p align="center"><img src="docs/images/maillist.png" alt="An inbox of mixed mail: a conversation with an attachment, a flagged newsletter, a message marked as spam, one with no subject" width="40%"></p>

## Why

- **The list does not jump.** Rows have one fixed height and are anchored by message id, so mail
  arriving above you, a page loading, or a trip into the reader and back never moves what you are
  reading. A test measures this on the real screen.
- **Actions are never lost.** Archive, delete, move, read and star show at once and go through a
  queue that is kept on the phone, sends in order, retries, waits while you are offline and never
  moves a message that is no longer where you saw it. Undo moves it back.
- **Mail you read can be read again offline.** The newest page of each list and every conversation
  you opened are kept on the phone and removed on sign-out.
- **Replies go to the right people.** Reply, Reply all and Forward address, quote and thread a
  message the way the web app does, a message you sent included, and a send can be taken back
  while the server's undo window lasts.
- **Remote content is blocked until you ask.** Message HTML runs with script off, and nothing but
  the server's own attachments and, once you tap Show images, images is fetched.

<table>
<tr>
<td width="33%"><img src="docs/images/mailboxes.png" alt="The mailbox overview: unified views, then each account's folders with unread counts"></td>
<td width="33%"><img src="docs/images/reader-conversation.png" alt="A conversation, newest message first, the opened message expanded with its attachment"></td>
<td width="33%"><img src="docs/images/maillist-selection-menu.png" alt="Two messages selected, with Delete and the menu of the other actions"></td>
</tr>
<tr>
<td width="33%"><img src="docs/images/compose-reply.png" alt="A reply addressed to the sender, with the quoted original under the text"></td>
</tr>
</table>

## How it fits together

```
phone app  ──REST + live events──▶  MailVerdict server  ──database──▶  PostIMAP  ──IMAP/SMTP──▶  mail server
```

The app never speaks IMAP or SMTP; the MailVerdict server does that for it, and the web UI of the
server is the reference for what the app ports. Signing in uses the server's identity provider in a
Chrome Custom Tab, and the session is sealed with a key that never leaves the phone's Keystore.

## What you need

A running MailVerdict server (see its README) that offers sign-in to apps; the assistant needs
MailVerdict 10.0.0 or newer. Android 8.0 or newer.

Notifications reach the phone one of two ways, chosen at start:

- With Google Play services, through Google's push service and the MailVerdict push relay, the same
  relay the iPhone app uses. Nothing to install. Google and the relay carry only an alert sealed with
  a key that exists on the phone and on your server, so neither can read it.
- Without Google services, through a [UnifiedPush](https://unifiedpush.org) distributor app on the
  phone, such as [ntfy](https://ntfy.sh) or Sunup: the app registers with it, and the server's own Web
  Push messages reach the phone through it. With neither, the app updates while it is open.

A build made without the project's Firebase configuration (`app/google-services.json`, which is not in
the repository) has the second path only; `docs/development.md` explains the difference.

## Install

Download the APK of the latest [release](https://github.com/frederikberg/mail-verdict-android/releases)
and open it, or add the repository to [Obtainium](https://obtainium.imranr.dev/) to get updates.
Updates install over an existing copy because every release is signed with the same key.

Open the app, type the address of your server and sign in. Signing out also removes the phone's sign-in
and notification subscription on the server and revokes the sign-in at the identity provider. The server
lists the phone by its device name, so a single phone can also be signed out from there.

## Building

JDK 21 and the Android SDK are all it takes; `docs/development.md` has the setup, the commands for
each kind of check, and how the modules fit together.

```bash
./gradlew :app:assembleDebug
```

A debug build started with `--ez fixture_mode true` shows canned data instead of reaching a server.

## Known limitations

- Folders can be created and deleted on the server, never renamed or re-nested; the app follows.
- A reopened draft's inline images come back as attachments, not in the body: the server does not
  return them inline.
- The reader pages through the list it was opened from, also when opened from a notification. A message
  opened from search or from an order is read on its own.
- No calendar or contacts screens: a calendar invitation inside a message is answered and added to a
  calendar from its card. No widgets, no share sheet.
- Select All covers a whole folder; in a unified view it selects the loaded messages only. Moves across
  accounts in one selection are not supported.
- The assistant needs a server that offers it. Chat messages cannot carry attachments yet, and calendar
  and contacts servers are set up on the web.
- Find in message highlights a match in an HTML message but does not scroll to it; plain-text messages
  scroll to the match.
- Orders & Tickets cannot move a mail to another order or merge two orders.
- A phone using a UnifiedPush helper app keeps a notification of mail read elsewhere until the app is
  opened: the server withdraws those through Google's push service only.
- The app is not in Google Play.

## Docs

- [docs/development.md](docs/development.md): setup, modules, tests, fixture mode, the debug
  server, the API contract snapshot, push, and how a release is cut.

## Not affiliated

Not affiliated with or endorsed by Google, ntfy or the maintainers of Obtainium; their names belong
to their owners.

## License

[MIT](LICENSE)
