# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/),
and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [0.13.1] - 2027-01-02

### Changed

- Built with AndroidX Core 1.20 and Fragment 1.9.

## [0.13.0] - 2026-12-31

### Added

- This phone has its own way into your mailbox. After a restart that locked the server it unlocks it by itself: when the
  app opens, on a silent push, or from a notification that then says how it went.
- First set-up with your Mail Key: saved in your password manager, as a PDF with a code to scan, or printed.
- A new phone is let in from another device by two digits, or by the Mail Key, filled in from the password manager or
  scanned. Letting another device in asks for your fingerprint, your face or the screen lock.
- Settings, Security: your ways back in, your devices, the Mail Key, agent keys, who unlocked the server after a restart,
  and what the operator can see. A lost device is removed with all locks changed.
- While the server catches up, lists show what is saved on the phone and say so: "Mail since 03:02 is still
  arriving".
- New mail that came in during such a pause is announced in one line per account, and a device that asks to be let in
  raises a notification.
- A search says when the server is still reading your mail, and is asked again by itself until it is through.
- Mail goes to the server's AI provider only once you said yes: one question above the mail, one switch at set-up and
  a switch per provider in Security. After a no, the assistant and search by meaning say they are off.
- Settings, Security, *Change all locks*, for when somebody may have got hold of a copy of the server or of a key.
- Mail you began and did not send is listed on Mailboxes by name, replies and forwards too, until you send, save or
  remove it. A reply you began is there again when you press Reply. It belongs to you, not to the phone: nobody else
  who signs in here sees it, and signing out leaves it for your next sign-in.
- A mail can be written, and a mail answered, without a connection, and stays on the phone.
- A conversation can be archived, moved or deleted as a whole from an open mail; where it has several mails, *Archive*
  and *Delete* in the bar ask which is meant.
- An invitation can be accepted from the mail before it is in a calendar: the calendar is asked for on the way.
- A mail changed after a send that got no answer is not called sent: the app says that an earlier version went out,
  keeps your changes and asks before it sends them as a second message. A mail taken back on another device is kept
  too.
- A calendar or contacts server that refuses or does not answer is told in the alerts, and a tap leads to the day, the
  contacts or the accounts. The line for many new mails opens the mailboxes.
- A message that was not sent, or may have been, opens again from its notice with its text and files. One that
  may have been sent is only sent again after a question.
- Search is on every mail list, and what was not sent is said above the mail until it is put away.
- A Mail Key counts as kept once you fill it in, wherever you put it, and the field shows what is typed if you want it to.
  A key you saved is your key, also when the app is closed before *Continue*; where a new one is shown, it is said that the
  one before opens nothing.

### Changed

- The app needs MailVerdict 11 on the server. What you search for, and the
  addresses you look up, travel in the body of a request, not in its address.
- Signed-in devices is part of Security: one list of phones and browsers, and removing one ends its sign-in too.
- A message that may have been sent although no answer came back is no longer called failed.
- A send answered with a message the server had given up is no longer reported as sent.
- Why the mail server did not do something is said in words.
- The alerts say that a change is still shown only where one is, and not for mail that was not sent.
- A folder opened while empty shows its first mail when it arrives.
- Sent and Drafts name the recipients, and a conversation's row counts the whole conversation.
- A mail the archive could not put back is opened from its alert, which shows its whole text and notifies with the
  other system alerts.
- At large text an address in To stands whole. A count of one is singular, *Sync now* says it is working, and a
  calendar server's error no longer quotes its protocol words.
- The dot on the Mail tab is the bell's red, and a search says one thing at a time about searching by meaning.
- An event is offered only the calendars of its own calendar account to move to.
- Signing out ends this phone's sign-in on the server in one request.
- In a new mail *Next* leads from field to field, a tap on a field's name writes in it, and a draft opened again has the
  cursor after its text. The keyboard goes with *Send*, so *Undo* is in sight.
- A sign-in that ran out keeps what waits for a connection and what is half written.
- Every move of a mail says where it went and can be undone: "Moved to Projects", "This mail moved to Trash".
- A mail moved or deleted elsewhere while it is read stays open, and the app says where it went.
- An open conversation shows all its unread mails unfolded and marked, and a mail counts as read once it was on screen.
- Settings, notes, a half-filled account form and the note to an organizer are saved, or asked about, when you go back.
- A search nobody answers is asked again every few seconds and keeps what it had found.
- *Mark all as read* asks first. That a list is offline or still catching up stands under its title, not on the first
  mail. Sent and Drafts show the recipient, and a long subject is shown whole at a tap.
- Refusing notifications when the calendar asks about reminders is noticed, and an answered device request leaves Alerts.
- Titles in the calendar's grids never break inside a word, and a calendar left open over midnight goes to the new day.
- A mail server that cannot be reached is described in words: "The server imap.example.com was not found."

### Fixed

- A phone that already has its way into your mailbox keeps using it while the server still holds a key for you,
  instead of setting itself up again.
- Security says what is so: a Mail Key nobody checked is "Made, not checked yet", a device that was never let in may
  still get notifications until it is removed, a lost device changes the locks only when removed as "Lost or
  stolen", and the notification services are said to have no key for a message rather than the phone alone having it.
- A message marked unread while it is open no longer shows as read again by itself.

## [0.12.7] - 2026-12-26

### Changed

- The app is built with Kotlin 2.5.0 and Compose 1.13.1, and uses Firebase Messaging 26.0.3.

## [0.12.6] - 2026-12-26

### Fixed

- The number beside Assistant is read again after a longer time without a connection even when the chats were never
  opened, so it no longer counts a chat that was answered on another device in the meantime.

## [0.12.5] - 2026-12-24

### Changed

- A birthday no longer hides at the bottom of a full day's all-day rows: above 3 Days and Week it is a small cake on
  the day name's line, and in the week and month strips a cake in the row of dots under the day's number. A tap opens
  the person, or with several birthdays that day a menu naming each; a tap on the day's number always chooses the day.
  The List and Month keep their birthday rows, and Day on a phone on its side, which has no strip, keeps the row too.
- Event titles in Day, 3 Days and Week follow one rule, the same as on the iPhone: whole words line by line, a word too
  long for a line cut at its last whole letter, a title of one word running on over the block's lines ("Bould /
  ering"), no hyphen, and an ellipsis only in a block wide enough for one. A quarter-hour event in Week shows its
  title, and an all-day event in Week ends on a whole letter.
- Deleting an event that is not part of a series and mails nobody asks nothing and offers Undo; the delete reaches the
  server once the Undo's time is over, or as soon as you leave the app, and a delete the app could not send because it
  was closed goes out the next time it opens, so a deleted event never comes back by itself. Series and events with
  guests still ask.
- "Deleted" and "Saved on this phone, waiting for a connection" name the event and when it is, as "Added" does.
- An event added while offline says "Added" in the quick sheet once it reached the server, and Undo then takes it back
  there; after an add, the next line starts on the day just used.
- A person's page lists their mail as "from Dana" or "to Dana" with its first words, and today's times on the phone's
  12- or 24-hour clock; the invitation card in a mail says its time as the calendar does.
- Without push, reminders say "Reminders may come late on this phone: the server cannot reach it." with Details, on an
  event's page and in Calendar settings, and no longer in the quick sheet and the reply sheet.
- Calendar settings head the servers "Calendar servers", say under them that servers are added and removed on the web,
  and the row above reads "How to connect another server".
- The Calendar tab reads its invitation count with TalkBack ("Calendar, 2 invitations wait").
- Back with the keyboard up in the event form asks about unsaved changes at once, as the contact form does.
- Enter on a hardware keyboard adds the line in the quick sheet.
- In Month a solid bar now always means an event over several days; an all-day event of one day is a tinted chip,
  drawn the way the day and week views draw it.
- An event search hit of a repeating event says how often in a few words ("repeats monthly") instead of a sentence
  over two lines.
- A reminder of an event whose organizer mailed a change ends "the organizer sent a change you have not accepted".
- The notice about events not saved yet says they are sent once the phone is online, or, with reminders off, to open
  MailVerdict to send them.
- With TalkBack on, the Undo after a change stays thirty seconds instead of ten.

### Fixed

- An invitation mailed by its organizer no longer reads "Forwarded by …", and an organizer's change no longer warns
  that the sender differs from the organizer: the two are compared by address and the sender named by name.
- An event stored in UTC no longer shows a second time line "in UTC" or a time-zone row in the form.
- Deleting an event from its page no longer flashes "no longer in your calendars" before the List returns.
- After the app comes back, + and Today stand in place from the first frame instead of dropping into place.
- Contacts whose address book left the server and came back return on the next refresh instead of only after signing
  out and in; Contacts without any address book says so and offers no Add, and a synced calendar server that lists
  nothing says "No calendars or address books found".
- A contact's birthday pickers come into view when they open, and the day, month and year lists open on their value.
- Your own guest row without a name reads "You" over your address; the calendars list names a server once when its
  account has the same name.
- A long address in the reply sheet breaks after its @, and a mail's nameless calendar part is listed as Invitation.ics.
- Recent event searches are removed when you sign out.
- A form opened from the quick sheet with More, then closed unchanged after the system had ended the app, brings the
  quick sheet back with what you typed.
- Turning a calendar notification switch on or off without a connection no longer shows a sentence about the server;
  the switch applies on this phone at once.
- The selected group chip in Contacts shows its count legibly.
- The first-open reminder question centres its buttons' words at large text.
- After the system ended the app, the calendar draws its saved events and the invitations line at once instead of
  loading rows that pushed down under a line arriving seconds later, and Today no longer flashes meanwhile.
- A calendar that was empty and fills again (a server that let MailVerdict back in) opens on the chosen day instead
  of two years back.
- A synced calendar server that lists nothing has a neutral mark instead of the green tick.
- Undo of an event added offline, pressed just as the phone sends it, takes back what the server made.

## [0.12.4] - 2026-12-24

### Added

- The Mail tab at the bottom (and in the rail when the phone is on its side) shows a small amber dot while
  something waits behind the bell on Mailboxes, so new mail or a problem that arrives while you are in Calendar or
  Contacts is not missed. It goes when the bell is cleared, here or on another device, and is back after a restart.
  TalkBack reads the tab as "Mail, new notifications".

## [0.12.3] - 2026-12-24

### Fixed

- In Contacts, the Undo after adding an address or a number to a contact, or after adding people to a group, stays
  through a rotation or a visit to another screen, and its ten seconds count from the change, not from when the
  message shows again.
- An event deleted in the calendar no longer reappears for a moment when an older read of its month arrives late.
- A calendar server's trouble is read from the server's own judgement where the server gives one, so Change
  password and Sync now no longer depend on how the error happens to be worded.

## [0.12.2] - 2026-12-24

### Fixed

- After the system ended the app in the background, the calendar has its bar from the first moment it shows, so
  the create button and Today no longer jump up under your finger a moment later.
- On a first start, before the calendar has been kept on the phone, the line about invitations comes with the first
  rows instead of appearing over them and pushing them down.
- Discarding a form brought back after the app was ended throws away the quick sheet's line before the form closes,
  so a quick sheet opened right away is empty.
- After an event is dragged to a new time, the hours scroll only once the move is made, never when its question was
  cancelled, and only as far as needed to keep the event clear of the message with its Undo, never past its start.

## [0.12.1] - 2026-12-24

### Fixed

- Day view on a phone held on its side names its day in the title ("Thu 24 Dec"), where it has neither the week
  strip nor a day header.
- A calendar server that cannot be reached says so and offers Sync now; Change password is offered only when the
  server says it refused the sign-in or did not show the account.
- Saving an event that was deleted elsewhere says the event is no longer on the server and keeps what you typed in
  the form, instead of the server's "Event not found". The sign-in screen says once that your sign-in has ended and
  never shows the server's code.
- Discard in a form opened from the quick sheet throws away the line it came from too, and says so; the next quick
  sheet opens empty.
- After the system ended the app in the background, the event form comes back with everything typed and says so.
  The calendar puts the day you had chosen in place before it first draws, shows the bar without sliding it in,
  and keeps the invitations line from the last run, so less moves once the server answers. The notes above the
  form no longer sit half under its top bar.
- Dragging an event in Day near the bottom or top scrolls the hours only once your finger rests there, so a drop
  close to the edge lands where it was aimed; the moved event stays clear of the message with its Undo.
- A reminder shown for an event deleted elsewhere is taken back when the calendar is read again.
- The List's title names the chosen day's month also when that day is too near the List's end to reach the top.
- Deleting a contact says "Contact deleted". The form's All day row toggles from its words. On a phone held on its
  side the series question shows both its choices, and the menu's count keeps clear of the screen's edge. The
  Starts and Ends buttons line up, and the card about notifications in the calendar's settings stands under the
  switches, so turning one moves nothing under your finger.

## [0.12.0] - 2026-12-24

### Added

- Calendar and Contacts next to Mail, in a bar at the bottom, for everyone whose server offers them and who has a
  calendar server connected. On any other server the app stays exactly the mail app it was.
- Calendar: a List of what is coming, and Day, 3 Days, Week and Month views. An event is added from a typed line
  ("lunch with Ada tomorrow at 12") or the full form with guests, repeats and reminders, and changed, duplicated,
  moved by dragging it to another time, or deleted. An invitation is answered from the event's page with Accept,
  Tentative or Decline, and the reply says whom it tells and which events it is for. Events search, calendars can
  be shown, hidden and changed, a list of invitations waits for an answer ("Not now" sets one aside), and the
  phone's Birthdays can be drawn from your contacts. The last months read stay on the phone, and an event added
  without a connection waits there until it can be sent.
- Reminders: an event's reminder rings at its minute, also while the phone sleeps or has no connection, and an
  invitation arrives as a notification you can answer from. A phone that does not allow exact alarms may show a
  reminder a few minutes late, and the calendar's settings say so.
- Contacts: the whole address book on the phone, with search, groups, a person's page with its buttons for mail,
  calls and events, and a form to add or change a contact (several phone numbers, addresses, a birthday, a photo,
  a note), a selection to delete or group several at once, and a copy to read offline.
- People from mail: tap a sender or recipient in a mail to open their page, see all mail with them address by
  address, add an address or a phone number from a mail to a contact, or start an event from a mail with "New event
  from this mail". The launcher offers New event and New contact.
- On a phone held on its side the bar becomes a rail at the start and the calendar gives way to its content.

### Changed

- Mailboxes' create button reads Compose, as a mail list's does.
- Avatar initials read on their pale circle in every colour, in light and dark: a darker tone of their colour in the
  light theme, a lighter one in the dark. This changes every avatar without a photo, the mail list's included.

### Fixed

- Leaving a mail by Back or the reader's arrow no longer fades the mail out, which could close the app.
- A credential renewed by a request still in flight when the session ended was stored again after the sign-out
  had removed it, so the next start could sign in by itself.

## [0.11.0] - 2026-12-22

### Added

- Calendar logic in the kit (reading a typed event line, repeat rules, days, grid layout, time rules), checked
  against case files shared with the iPhone app; no screen uses it yet.
- The calendar's List view, reachable only in a fixture run: events kept on the phone by month with a queue for
  events made offline, the week and month strips, and every loading, offline and empty state.
- Settings, Appearance: "Dark theme also darkens mail", on by default. Off, every mail keeps its original
  colours on white in the dark theme.

### Changed

- In the dark theme an HTML mail is drawn in dark from its own design: the server pairs every colour the
  sender wrote with a dark counterpart, light parts of the mail are darkened and dark or vivid parts (a
  coloured header, a button) keep their colours. Mails that came out unreadable before, because a dark
  background was chosen while the mail's own dark-mode rules never applied, read correctly. The reader's
  menu switches one mail with "Show original colours" or "Show in dark", in either theme; choices made
  with the earlier dark and light background switch are not carried over. A mail the server could not
  draw in dark stays white and says "Can't be shown in dark" above its body; a web view older than
  Chromium 123 shows HTML mail as written on white.

### Fixed

- The invitation card no longer offers Accept, Tentative and Decline for an event in a read-only calendar; it
  says the calendar is read-only instead.
- Sign-in, assistant secrets, order file names, compose links and the calendar's day arithmetic no longer call
  Java methods that Android 12 and older lack, which crashed those paths there.

## [0.10.0] - 2026-12-15

### Added

- Own key: a key containing whitespace or a control character is refused with the usual "nothing was stored"
  words, and a check refused for rate says to wait a minute.

### Changed

- The assistant's provider notice follows the server's answer: it shows again after the administrator changes
  the provider, and one device's OK turns it off on the others.

### Fixed

- The overview opens from its saved copy when the server cannot be reached, instead of only "Could not load
  your mailboxes"; the saved lists stay reachable that way.

## [0.9.0] - 2026-12-15

### Added

- Notifications settings: a checklist of folders per account chooses which folders notify this phone, with a
  switch per account and Select all. Until a choice is made, every folder mail arrives in notifies, as before.
- Mailboxes shows each folder's and unified view's message count, dimmed, beside the unread count when the
  "show folder totals" setting is on; Drafts keeps showing its total as its badge.
- Search results show the sender's avatar, with the photo where the contact list has one.
- Spam review, a row on the overview: every message the filter calls spam that nobody has ruled on yet,
  across all accounts and Junk, each with the reason it was flagged and the envelope sender when it differs
  from the From address. Not spam and Spam rule one row, by button or swipe; All good and All spam in the
  menu rule every listed row after asking. A row leaves once the server took its ruling.
- The reader pages from message to message when opened from search results, the spam review or an order's
  mails, as it does from a folder. Ruling a message Not spam or Spam in the reader opened from the spam
  review moves on to the next one.
- A mail notification has a Mark as read button: the mail is read in the background and the
  notification goes; if that fails, a message says the mail is still unread.
- MailVerdict answers `mailto:` links from other apps and browsers: the composer opens with the
  recipients, subject and text the link or the sending app names.
- Launcher shortcuts and Quick Settings tiles for New message, Open tickets (the tickets still open,
  on the timeline at today) and New assistant chat (a blank chat with the keyboard up).
- Folders of an account, from its page: drag a folder by its handle to put the folders in order, show or
  hide each in the sidebar, and switch the AI on or off for a folder (Sent, Drafts, Trash, Junk, Archive
  and All Mail have none). TalkBack gets Move up and Move down on each handle.
- Image exceptions of an account, from its page: the senders and domains whose images load without asking,
  each removable.
- Access keys, from Settings: the agents and scripts that act as the person, what each may do in plain
  words (a full-access key marked in red), and signing one out.
- MailVerdict in the share sheet: files, photos, text and links shared from another app are added to
  Orders, or saved as a draft with the files attached in a chosen account, without opening the app. The
  account used last comes first; a file larger than the server takes is left out and named; a failed
  send can be tried again and sends only what did not arrive. A send that fails after the share screen
  was left posts a notification naming the files that did not arrive; tapping it opens the share again.
- The reader's menu starts the assistant on a mail with Summarise, Draft a reply or Add to calendar; the chat
  opens with that request already sent, so the assistant begins at once.
- A secret typed into a chat can be removed again from the passwords and keys list while no account has used it.
- The assistant's own Anthropic key: Settings, Assistant shows the key's last four characters, adds, replaces
  or removes it, and says why a key was refused. Where the server's assistant runs on another provider no key
  can be added and the allowance shows as usual.
- This month's assistant use is shown in euros beside the allowance (or beside the own key), and says so when
  a model used has no price.
- A notification for an assistant chat that waits for an answer opens that chat, is left out while the chat is
  on screen, and is withdrawn once the chat is answered elsewhere; the System tab's row for it opens the chat.
- Administration, in Settings for an administrator only: the server-wide categories (Orders, Spam Verdicts,
  Assistant Model, Semantic Search, Retry, Pipeline), each a form drawn from what the server sends, written as
  each field changes and put back when the server refuses it. A task's provider is a choice between OpenAI,
  Anthropic, Custom and Fake (no Anthropic for embeddings), and its reasoning effort follows when the new
  provider does not accept it. The API keys of the three providers are saved or cleared under Spam Verdicts;
  a saved key is never shown again.
- Settings > Unified views: create a view, rename it, give it an icon from the palette the web and the iPhone
  offer, delete it (its folders and mail stay), put it in the order the sidebar shows by dragging its handle,
  and choose per folder, from any account, which views show it.
- Settings > Account order: drag an account by its handle; the order is the one every device lists.

### Changed

- A mail chip in the assistant whose mail no longer exists says so in words, and opening a chip of a mail
  deleted since it was drawn reports that instead of doing nothing.
- The assistant tells a person whose own key can no longer be read how to fix it.

### Fixed

- The reader's menu for a message already read now offers Not junk, and Delete forever, when the message sits
  in Junk or Trash; it used to show Move to Junk and Delete until something else redrew it.
- The bell no longer keeps an old number when the server has forgotten this phone's notification
  registration: it shows the server's count and registers the phone again. Any other answer from the
  server shows the server's count too; only an unreachable server leaves the last number.
- Rotating the phone, or Android restoring the app, no longer opens the notification's message again.

## [0.8.0] - 2026-12-12

### Changed

- With no mail account, the overview asks for the email address on its own and continues in the setup
  chat, in place of a line and an Add an account row. Where the assistant cannot set accounts up, a
  button opens the form.

## [0.7.0] - 2026-12-11

### Added

- Chat messages carry files: 📎 beside the message field picks images and PDFs, each shown above the field
  until sent and taken off with a tap; a file in a sent message opens.
- Add a mail account asks only for the address; the chat that opens has the assistant say what the
  provider needs and ask for the password in a key field. Add calendars and contacts instead opens a chat
  in which you say what to add in your own words. Entering the server settings yourself stays.
- A password a server turned down at sign-in says so above the message field; a tap enters it again under
  the same name. The key dialog lists the chat's passwords and keys and what became of each.
- Assistant settings show the assistant's own notes apart from yours, and either part can be changed or
  cleared.
- The rows one call of the assistant changed fold into one line ("Moved 25 mails to Newsletters") with one
  Undo for all of them and Show all to unfold. A step of the assistant's that failed says why.
- A reopened draft keeps its inline images in the body.

### Changed

- After Select All in a list grouped by conversation, unticking a row leaves out its whole conversation;
  the request names the unticked row too, so a conversation the server merges into another meanwhile
  stays out.
- Saving the assistant's notes sends only the part you edited, so a change to the other part made on
  another device is not overwritten.

## [0.6.0] - 2026-12-11

### Added

- The assistant: a row on Mailboxes (its badge counts chats waiting for you) opens your chats with the
  server's assistant. A chat shows what the assistant looked at, its answers with chips for the mails,
  events and contacts it means, a receipt for every change with Undo where possible, and asks before what
  needs a yes (a batch with tick boxes, a mail to send shown whole, a rule proposal with its test and
  warnings). Passwords go into key fields the assistant never sees. Ask before changes is one switch
  under the title; Stop ends a run. It stays current with every other device.
- Describe a rule on the Rules page, and Add a mail account in the assistant's menu, each open a chat
  for it; Assistant settings hold Show technical details, the month's allowance and the notes the
  assistant keeps about you.
- Ask about this mail in the reader's menu opens a chat with that mail attached. Add account opens the
  assistant's setup when the server can keep passwords and the plain account form when it cannot, with the
  server's own notice on top of the form; the setup has a way to the form too. An account in error offers
  Fix with the assistant. Settings has an Assistant row. An order chip opens the order.
- A sent mail's Undo in the assistant's receipt is offered only until the server's undo time. Setting up
  an account costs none of the allowance until its first sign-in test passes, and is limited per day.

### Fixed

- The reader no longer shows a dark or white block over the subject and sender of an HTML message
  after the app starts cold; the web view is clipped to its own bounds.
- The answer buttons on an invitation card show Accept, Tentative and Decline whole on phone widths.

## [0.5.0] - 2026-12-11

### Added

- The composer writes formatted mail. Aa above the keyboard swaps the keyboard for a format panel: bold,
  italic, underline, strikethrough, bulleted, numbered and check lists, quote, code block, indent,
  outdent and clear formatting, each showing whether it is active at the selection; Link adds, edits
  or removes a link. Return on an empty list item leaves the list, Backspace at the start of one takes
  the format off, and a tap on a checklist box ticks it. The message goes out as the same HTML the
  iPhone app writes, with a markdown-flavoured plain-text part, and a reopened draft keeps its
  formatting.
- Pasted or keyboard-inserted images show inside the body and are sent as inline images under their
  content id; a tap on one sizes it (small, medium, large, full width) or removes it. Pasted HTML
  keeps its lists, emphasis and links, and its embedded images become inline images. Undo send gives
  a pasted image back to the body, and the recovery snapshot keeps formatting and images.
- Calendar invitations in the reader: a card with the event's time, place, organizer and calendar
  colour; Accept, Tentative and Decline with a confirmation showing the reply mail before it goes out
  (or "Don't send" to answer only in your own calendar), a note to the organizer, Send Again after a
  reply could not be delivered, Add to Calendar with "Always use this calendar", the review of a
  change or cancellation that claims to come from the organizer, and an event details sheet with the
  join button for a video meeting, the repeat rule as a sentence and the attendees' answers.
- Swiping sideways in the reader moves to the newer or older message of the list it was opened from,
  also from a notification; the arrows in the top bar do the same. Archiving, deleting or moving the
  message moves on to the next one, and only the message settled on is marked read.
- Find in message, with the number of matches and next and previous.
- Dark background / Light background in the reader's menu switches one HTML message's canvas, and the
  choice is kept for that message.
- Phone numbers in a message's text are links that open the dialer with the number filled in; an
  `sms:` link opens the messaging app.
- Orders & Tickets: the wallet of orders and tickets the server bundles from mail, opened from an Orders
  row on the Mailboxes screen. A kind control (All, Orders, Tickets) with Open and Favorites views that
  survive a relaunch, a filter field, and the tickets as a timeline around a Today marker with a Today
  button. Rows swipe from the start to close or reopen and from the end to favorite; a long press
  offers favorite, close, seal, rewrite summary and delete. New orders arriving while the list is
  scrolled wait behind a "New activity" button.
- The order detail: summary, key facts (tracking numbers and links open in the browser, anything else
  copies), documents that open in another app, the order's mails (opening in the reader), adding a file
  or photo (HEIC is sent as JPEG) and deleting one, removing a mail from the order, the kind, and the
  same actions as the list.
- Codes open fullscreen on white at full brightness with the screen kept on; the brightness the window
  had comes back when the code closes.
- Upcoming tickets and their codes are kept on the phone ahead of time, so they open without reception;
  every order opened and the first page of each view are kept too.
- "Look through recent mail…" in the orders menu: a preview of how many mails would be read, then the
  sweep, for an account that collects orders.
- Mark All as Read and Empty Folder… in a folder's menu, and a long press on a folder in Mailboxes offers
  Mark all as read, Empty folder…, New folder inside… and Delete folder…; a long press on an account offers
  New folder…. Emptying and deleting name the count first and cannot be undone.
- The glacier is a target in the Move picker, confirmed first because the message then leaves the mail
  server for good; a move into it offers no Undo.
- Sender avatars on the mail list: the contact's photo where the address book has one for the sender
  (a third party's photo only where the account allows the sender's images), otherwise their initials on
  a colour the same sender always gets, the same as the web and the iPhone app. Rows of a unified view
  carry the account's emoji at the avatar's corner.
- Select All in a folder selects every message in it, loaded or not (every unread one while the unread
  filter is on), shown as "All 1,204 messages"; ticking a row off leaves the rest selected, and an action
  on it is applied by the server after the count is confirmed (moves, delete and junk ask first, and
  none of them can be undone). "Select messages" in the More menu enters selection with nothing ticked.
  A unified view's button stays "Select loaded".

### Changed

- A message with a spam verdict is ruled with Not spam / Spam instead of Confirm / Correct verdict, and does
  not also offer Move to Junk.

### Fixed

- Opening a message from the list marks it read, and the reader's menu actions (archive, delete, move,
  mark unread) reach the server again. Both stopped working in 0.4.1.

## [0.4.1] - 2026-12-05

### Changed

- Dependency updates: Compose BOM 2026.11.01 (Compose 1.13, compiled against API 37.2), lifecycle
  2.11.1, the UnifiedPush connector 3.3.6 (releases its push service after five seconds), AGP 9.5.3
  and Gradle 9.9.3.

## [0.4.0] - 2026-12-05

### Added

- The alerts System tab lists the writes PostIMAP gave up on, a send that never left included, with the
  server's wording (what failed, the message subject, the error, and a note while the app still shows
  the change as applied), the account when there are several, each dismissable and covered by Dismiss
  all. The bell count refreshes when the stream announces a notification.
- A notification of mail read elsewhere is withdrawn when the app comes to the front and when the
  stream reports a dismissal or a resync, not only when Google's push service asks for it. A phone on
  the helper-app path gets this while the app is open and not in the background.
- Recipient suggestions also offer people you have exchanged mail with who are not in your contacts,
  marked "Not in contacts" with the date of the last mail. A long press on a recipient opens Copy,
  Cut, Edit, Move to To, Cc or Bcc, and Remove.
- Mail read elsewhere is withdrawn on the helper-app path when the server says so: the app registers
  for the silent `read-sync` message and removes the notifications it names without showing one.
- Writing mail: a new message from any list's Compose button, Reply, Reply all and Forward under each
  message of a conversation and in the reader's menu, and `mailto:` links in a message. Recipients,
  subject, threading headers and the quote follow the web app's rules, including a message sent from
  one of the account's own addresses being answered to whoever it went to. From offers the account's
  identities, and a reply goes out as the address the message was sent to. Recipients are suggested
  from the server's contacts as you type.
- Drafts: leaving a composer with unsaved changes saves it as a draft on the server, and a message in
  Drafts opens in the composer with its recipients, text, quote and files, replacing itself when
  saved or sent. What is being written is also kept on the phone every second, and offered back if
  the app ended before it was saved; it is removed on sign-out.
- Undo send: a send held by the server's undo window shows a countdown with Undo over every screen,
  and Undo reopens the composer with everything it held.
- Attachments from the system file picker, sent with the message; a forward carries the original's
  files along.
- Accounts: the list of the person's accounts from the mailbox overview, an account's detail (state, last
  sync, sync now, sync, spam and orders switches, emoji, delete) with its sending identities, and an
  edit form. The add-account form fills in the web's Gmail and iCloud presets, or takes any IMAP and
  SMTP server.
- Rules: the person's rules as sentences in the web's groups, with a switch, move up and down, delete,
  folder warnings, pause all rules, the version history with restore, and the per-account spam and
  orders switches.
- Mail settings: the settings each person has their own value of (filing, notifications, undo send,
  orders), written as they change.
- Signed-in devices: the person's phones, browsers and access keys with the current one marked, each
  signed out from the list; signing out the current one is the usual sign-out.

### Changed

- The vendored API contract is synced to MailVerdict 9.3.1.

## [0.3.0] - 2026-11-14

### Changed

- Signing out revokes the phone's own row in the server's list of sign-ins and deletes its push
  subscription before the credential is dropped, best effort and without delaying the sign-out. The
  vendored API contract is synced to MailVerdict 9.0.1.

## [0.2.0] - 2026-11-14

### Added

- A tag also builds the signed app bundle and delivers the build to Firebase App Distribution testers
  and to the Google Play internal testing track, each once its credential is configured; without
  one the step is skipped with a notice. The Firebase project configuration is written from a
  repository secret for the build.
- Every request names the phone in an `X-Device-Name` header (the name set in the phone's settings,
  else manufacturer and model), so the server's list of signed-in devices can show it.
- Signing out also asks the identity provider to revoke the sign-in, so the stored refresh token is
  not good anywhere afterwards. The request is best effort and never delays the sign-out.
- A device the server has removed from its list is signed out with its own message, without a token
  renewal first.
- Notifications through Google's push service where Google Play services exist, over the push relay
  the iPhone app uses and with the same sealed alerts: nothing to install. The helper-app path stays
  for phones without Google services, and a phone that used it is moved over on the first start. A
  build without the Firebase project configuration uses the helper-app path only.
- Notifications of mail read elsewhere are withdrawn when the server says so.

### Removed

- Signing in with a pasted access token. A copy of the app that still holds one signs out on its next
  start.

### Changed

- The vendored API contract is synced to MailVerdict 8.0.0, and folders carry whether mail arriving in
  them goes through the pipeline (`pipeline_enabled`, true when absent).

## [0.1.0] - 2026-11-14

### Added

- Project skeleton: the `:contract`, `:kit` and `:app` modules, a Material 3 shell with dynamic
  colour, a fixture mode that serves canned data, and a debug-only HTTP server for driving a
  debug build.
- Pull-request checks and a tag-triggered release that publishes a signed APK.
- Models for the mail, search, alert, push and outbox parts of the server's API, checked against
  the vendored contract snapshot field by field.
- A REST client with typed errors, request retries for reads, and one place that decides when a
  refused request ends the session.
- Sign-in with the server's identity provider (authorization code with PKCE) and tokens that renew
  themselves: one renewal however many requests are refused at once, and an unreachable provider
  never signs anyone out.
- The live-update stream with reconnects that resume from the last event, a watchdog for a silent
  connection, and an invalidation table that tells each store what an event changed.
- The sign-in screen: the server address, "Sign in" through a Chrome Custom Tab that returns to
  the app on `mailverdict://auth/callback`, and an Advanced mode for a pasted token. A refused
  credential brings the screen back and says so.
- The session lives in the Android Keystore: the token set is sealed with a non-exportable AES-GCM
  key and survives a restart; signing out removes it.
- Navigation, the mailbox overview (unified views, then each account's folders in lead order with
  unread counts, collapsible, refreshed live), an offline capsule, and settings with theme, the
  signed-in user and sign-out.
- The message list for a folder or a unified view: grouped by conversation or flat, an unread
  filter, pull to refresh, live updates, selection by long press, and pages loaded two screens before
  the end. Rows have one fixed height, the place of the row at the top survives rows arriving
  above it, and a different list starts at the top.
- The reader: a conversation newest first with the opened message expanded, HTML bodies in a web
  view with script off and remote images hidden until asked for (inline images are fetched with the
  app's own credential), plain-text bodies drawn natively, attachments opened through the system,
  and the message marked read on opening.
- Triage: mark read or unread, star, archive, delete, move to a folder, move to or out of Junk,
  from a swipe (right archives, left deletes), from a selection of messages, and from the reader's
  menu; deleting for good asks first. Every action shows at once, comes with an Undo where one is
  possible, and goes through a queue that survives a restart, sends in order, retries with backoff,
  waits while offline or while the sign-in is refused, and never moves a message that is no longer
  where the action saw it.
- The newest page of each list visited and every conversation opened are kept on the device and
  shown when the server cannot be reached; signing out removes them.
- Search: text search narrowed by field (subject, from, to, body) and by time window, and search by
  meaning with a "Less likely matches" divider between the two tiers. A server that cannot search by
  meaning gets the text results with a note saying so. Typing is debounced, and results are
  keyed by message so a new query starts at the top.
- Alerts: the list of new-mail alerts and of everything else the server raises, each dismissable one
  by one or all at once, and a bell on the overview with the server's own count.
- Notifications through UnifiedPush, with no Google services: the helper app the person already
  uses delivers the server's Web Push, a tap opens the message in its list, and the notification
  settings screen explains the helper app, turns notifications on and off, mutes the mail or system
  channel, and sends a test notification.
