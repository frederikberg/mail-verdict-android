# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/),
and this project adheres to [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added

- The calendar and contacts, not reachable yet outside a fixture run: they are offered only when the server lists
  `calendar_contacts` in `features` of who is signed in (beside the build's switch and a calendar server); an older
  server keeps the mail app as it is, and the last answer is kept for the next start. On a phone on its side the bar
  becomes a rail at the start and the calendar's chrome gives way to its content: no invitations band (the menu's
  button and the Calendar tab carry the count), no week strip over Day, 3 Days, Week and Month, no month strip, two
  lanes a week in Month. The selected day, the week strip, the title and the List's place are one state: a day
  selected anywhere (Show in calendar, a day kept when the app was closed by the system, another view, Today) moves
  the List to it, an added or revealed event selects its day with its day's heading above it where both fit, and a
  first month arriving is drawn at the selected day at once, never at another day's rows. The quick sheet reads the
  calendars before it could say there is none, so an event from a mail or a person adds as the first thing the app
  does, and says when the calendars cannot be read; its chips wrap so each is whole, its menus tick the current
  value, an add on a short window with the keyboard up still says "Added", and a slot pressed and closed without
  words leaves nothing for the next sheet. The event form's Guests page sits below the status bar; Custom repeat
  shows the rule it starts from at once and writes its last day as every other date. The whole row of a switch in
  Calendar settings toggles it.
- Fixture runs answer what was sent: a new or changed contact, an answer's time and the person's own guest row, an
  overlap after the overlapped event moved, a calendar hidden or changed when the calendars are read again, address
  suggestions narrowed to what was typed, and event search over every fixture event, also after the app was closed
  by the system. Search without a server reads the phone's saved months before it answers.
- The calendar's lists and settings after their first review, not reachable yet outside a fixture run: Search is a
  magnifier in the calendar's bar and a rounded search field, with a sign while new words are searched over the last
  hits, the weekday in every date, the phone's Birthdays among the hits and the words searched again after the app
  was closed by the system; the last searches can be cleared. The "..." menu says how many invitations wait. The
  invitations list says what "Not now" did with Undo until closed, shows a sign while it is first read and while an
  answer is prepared, "Open mail" is outlined, a row set aside has "Bring back". Calendar settings, the calendars list,
  the quick sheet and the form give one answer to where new events go, and picking the setting's calendar again goes
  back to it; the notification switches have their own header; a refusal keeps the section's explanation. A tap on a
  calendar's circle shows at once and goes back with a sentence when the server refuses; a refusal on these pages is
  said by the next calendar screen; a name typed on a calendar's page is saved on leaving it; the calendars sit on a
  card per server with how events are drawn at the end. Calendar settings and Notifications settings, each opened from
  the other, go back to it instead of opening it again.
- The calendar's lists and settings, not reachable yet outside a fixture run: one list of everything that waits for an
  answer (invitations to answer in place through the reply confirmation, changes and cancellations the organizer
  mailed, invitations that reached no calendar), opened from the line above the calendar, its menu, an event's page
  that holds an organizer's change, and an invitation notification for an invitation in no calendar; "Not now" with
  Undo, "Set all aside" and "Bring all back", its count the line's and the tab's. Search over every calendar and
  year, upcoming before past, offline over the months saved on the phone. Calendar settings: what new events start
  with, this phone's notification switches, declined events, the calendars and the calendar servers. The calendars,
  shown or hidden on every device, each with a page for its name, colour, reminders and invitations, New calendar
  and the calendars not shown; and Birthdays from the contacts on the phone, shown or hidden on this phone, in the List, the grids and Month
  after every calendar's events of the day.
- Reminders and invitations as notifications, not reachable yet outside a fixture run: a phone that said yes to
  "Should this phone remind you of events?" gets each event's reminder at its time, also without reception and
  after a restart, once whether its own alarm or the server's push came first, with Join or Directions and Remind
  in 10 min; an invitation notifies in place of its mail, dated, with Accept and Decline where it is in a
  calendar. Event reminders and Invitations are two switches for this phone, in Calendar settings, and an event's
  page says when this phone will not show its reminders.
- Day, 3 Days, Week and Month views of the calendar, not reachable yet outside a fixture run, chosen from a view
  menu that names the view on screen and remembered on the phone; switching keeps the selected day, and a day opened
  from Week or Month keeps the chosen view with one way back. The grids show now, overlapping events side by side and
  an event over midnight cut per day; their all-day area lists every all-day event (several days first, longest
  first, then by calendar and title), three rows and a half before it scrolls, its height changing only when the
  page turns. A long press on an event lifts it to drag it to another time or day in quarter-hour steps with a tick
  each, the new times in the hour column, the page turning when held at an edge; a series or an event with guests
  asks the one question first, and a move that mailed nobody can be undone. A long press on empty time, or on a day
  of the month, opens the quick sheet there. The month view shows four titles a day and how many more.
- A custom reminder in the event form: a number of minutes, hours, days or weeks before, or for an all-day event a
  number of days before at a time, written out before it is added.
- Creating and changing events, not reachable yet outside a fixture run: the calendar's create button, "New event
  with …" on a person's page, "New event from this mail" in the reader's menu and a New event launcher shortcut open
  a sheet that reads one typed line ("Lunch with Lena tomorrow 12:30 at Pizzeria Roma", in English or German), shows
  the event that will be saved with each reading taken back by its ×, and adds it with Return while staying open
  for the next one, with Undo; chips set the day, time, length, calendar, reminder, repeat and guests. More opens the
  full form (repeat with a custom rule, reminders, guests, place, Busy or Free, notes); an own event's page has Edit,
  Duplicate and Delete. What was typed is kept as a draft through closing the sheet, the app ending, a refusal or no
  connection; an event without guests made offline waits on the phone. Nothing is mailed unasked: one question
  before invitations, updates or cancellations go out, or before a change reaches every event of a series, says to
  whom and from which address, and what the server reports it mailed is what the message after says.
- Contacts, not reachable yet outside a fixture run: the address book refreshes by what changed since the last
  read, shows the people last mailed with, and contacts are added and edited with first and last name, labelled
  numbers and addresses in five fields, birthday, groups and photo, keeping a draft of what was typed; several
  contacts can be mailed, grouped or deleted at once.
- Calendar List, not reachable yet outside a fixture run: it opens on the new day after a night left open, says
  when a refresh failed and how old the copy is, writes day and month names in English whatever the phone's
  language, and puts times above titles at the largest text sizes.
- A bar at the bottom switching between Mail, Calendar and Contacts, not reachable yet outside a fixture run: it
  shows on Mailboxes, a mail list, Orders and the two other areas' first screens, leaves while several things are
  selected, and each area opens where it was left; the Calendar tab carries today's date and the number of
  invitations waiting, and pressed again on the calendar jumps to today; the calendar sits under the bar without a
  back arrow, and at large text its offline note keeps to its short form beside the rows being read; without a
  calendar server Mailboxes has one row instead that leads to setting one up (or can be put away), and Settings
  lists the calendar servers with Sync now and Change password.
- Contacts: a person's "…" menu adds them to a group or copies them to another address book; a group tapped on a
  person's page opens that group's list, and Back returns to the person; pull down to refresh the list.
- An event's page, not reachable yet outside a fixture run: opened from a row of the List at once with what the
  phone holds, it says what state the event is in (offline copy, cancelled, made on this phone or refused, last
  change not kept, answer not sent, what an invitation overlaps, declined, changed in a series, read-only), hands
  the event to the meeting, the maps app, the composer, the mail it came from and its own link, and lists the
  reminders, who invited and the guests with their answers, and the notes with tappable links, addresses and
  numbers.
- Answering an invitation from its page, not reachable yet outside a fixture run: Accept, Tentative and Decline open
  a reply confirmation that names the event, what it overlaps, whom it tells and from which address, this event or
  the whole series, the reminder the person will get, a note and the invitation mail to mark read; Send reply and
  "without telling the organizer" stay in sight, nothing is mailed before them, and a refused send keeps the note.
  Under the answer bar the reply's state names the organizer, with Send again for a reply not sent and Send one
  where none was; a declined event stays in the List, struck through, until the calendar is left. A guest changes
  their reminders, Busy or Free and the event's calendar without mailing anyone.
- The calendar reads its months as day ranges, keeps the server's reminder names and times, each calendar's
  reminder switch, an event's link and the mail it came from, and the invitations line shows the server's own
  count of what waits for the person (absent until the server has answered).
- People one tap away from mail, not reachable yet outside a fixture run: a sender or recipient in a mail offers
  their page, a new message and copying the address; a phone number in a mail can be called, messaged or added to
  a contact; a recipient in the composer and a contact, event or calendar server in an assistant chat open their
  pages; an invitation's event details open the event's page; the reader's menu asks the assistant to add the
  sender to the contacts; a person's page lists their next events and opens their mail and all mail with them;
  a launcher shortcut opens a new contact. A contact can be saved with only a phone number.

### Changed

- Calendar, both phones alike: a day header 14 to 69 days away counts whole weeks ("in 8 weeks" for 57 days), and
  from 70 days months rounded to the nearest, never "in 1 month"; a weekday typed alone on that weekday with a time
  still ahead ("wed 15:00" on a Wednesday at two) is today, and with a time already past or no time a week later.
- Calendar: a "Week numbers" switch in Calendar settings (on by default) hides them from the strips, Week and Month on
  this phone; the invitations list's reply confirmation says when this phone will not ring the reminder, as the event
  page's does; the fixture's Todos events lose the tick in their titles.
- An event's page puts its calendar, title and time first and its status cards after them, one paragraph each with
  its action at the end; says several things about one answer as one card; gives the organizer no answer and leaves
  them out of the guest count, the person's own row first; offers Directions, and a tappable place, only where
  there is somewhere to go; and fills Join only until the meeting is over.
- Answering an invitation asks which events the answer is for only in the reply confirmation, where it is sent, so
  the answer bar never claims what an answer covered; the bar shows the three answers side by side where their words
  fit the width and text size, else one button. The reply confirmation and the reminders' list close with an X and
  confirm with the filled button at their bottom, keep what was set in them through a rotation, and close once the
  server took the change, saying a refusal in themselves; anything else refused on the page is said there until
  closed. The organizer of the person's own meeting stands under "Organized by", apart from the guests the count
  heads; a guest's calendar chip opens Move to another calendar; "Show in calendar" on an event opened from a
  person's page opens the Calendar area.
- Calendar List: while the selected day's month is not on the phone the title names that month, as the strip does;
  an event whose name needs the room takes its pill under it; the offline note keeps "Offline" when it is short and
  counts events not sent yet as "unsent". The quick sheet's preview breaks between day and time without a leading
  "·", and the form's place starts where the other rows' words do.
- Mailboxes' create button reads Compose, as a mail list's does, and the bar's labels stop growing at the size the
  calendar's header does.

### Fixed

- Calendar: the bar's month and year stay on one line on a narrow phone at a larger text size, the month taking its
  short name where the full one does not fit; "Show in calendar" brings the event into view even when a month arrives
  in the same moment, which could leave the List where it had been left; in Day and 3 Days a block too short for one
  whole line of its title shows none, and one too narrow for a short word sets its title word by word, as Week does;
  the quick sheet preview's clock and pin sit beside their lines.
- Contacts: a phone number too long for its line at a large text size breaks between its groups of digits, never
  before its last digit.
- Avatar initials read on their pale circle in every colour, in light and dark: a darker tone of their colour in the
  light theme, a lighter one in the dark, at least 4.5:1 (the yellow and green ones read at under 2:1 before). This
  changes every avatar without a photo, the mail list's included.

- Calendar: a message with Undo (after a move, a quick add, a change on an event's page) offers Undo for ten seconds
  from what it takes back (longer where the system's accessibility timeout asks), and not on a calendar screen opened
  after that, so an event added over a mail offers no stale Undo; it was taken down a frame after it showed. A message
  cut short by its screen leaving (a rotation, another screen, the phone asleep) is said again by the next screen in
  front, for the time its Undo has left; a refusal stays until closed and is not replaced by a sentence that goes by
  itself. A lift that cannot happen says so briefly instead of staying until closed. Every write (a save and its question, an add, Undo, a delete, a move,
  Busy or Free) lands whatever happens to the screen, and the screen shown then closes the form or the page, so a
  rotation never leaves a saved event offering Save again.
- Calendar on a short window (a phone on its side, the keyboard up): the quick sheet keeps the line being typed and
  its add button in sight, giving up the chips first; the reply confirmation's buttons end its scrolling form when
  they would leave it no room; the reminders' list scrolls. The event form and the contact form no longer slide under
  the status bar when the keyboard opens.
- Calendar: "Show in calendar" brings the event's row into view; the List keeps its place when months land above it,
  however many; the day chosen comes back after the app was ended, the same day. The quick sheet's More stands at the
  end of its chips, closing the form opened from it returns to the sheet with its line, its marks for taking a
  reading back are round buttons a thumb hits, and a length picked in the time dialog is taken with OK, not at once.
  A custom reminder's number is typed, on a page of the form's own; "Save and send" is the filled button; the form
  comes back to where it was after Guests or Custom; the remove mark stands on the right in the form and in the
  reminders' list. A refusal that is only a status ("Not Found") is said in words.
- Calendar grids: Today brings now back from any other page; another day opens an hour above its first timed event
  (07:00 without one) at a whole hour; a short event keeps its title; Week sets titles from whole words and ends at a
  word longer than a line; a finger just beside a short event still takes it; all-day events are quiet tinted rows
  with their calendar's edge under a hairline, and a long press on one says they are moved from their page; Today's
  arrow points where today is; Month names the first day of a month ("1 Jan"); the move question names the event.
- Notifications: a switch turned off on this phone is off at once, also while the server has not been told; each
  switch warns about its own channel of the phone's settings; the first-open question survives a rotation; an
  invitation notification offers Accept and Decline only.
- Times and phone numbers wrap as a whole; the round create button is the small one at the largest text sizes;
  "not sent yet" has a cloud mark of its own; what waits for the person (amber) has a thin outline and "No answer" an
  envelope; the reply confirmation, the form and the quick sheet say when this phone will not ring a reminder; an
  answer card holds only what waits, declined events keep their own grey line; hidden Birthdays no longer show for a
  moment at a start; the contact form's add marks follow the phone's colours.

- Contact form: a label or group name typed in place is part of the form as it is typed, so Save takes it and
  closing asks before throwing it away; before, it was kept only once confirmed with the keyboard's Done.
- A fixture run's calendar starts at 14:02 on the day the run starts and moves on from there, as the iPhone
  app's does, so its story (one event running, the next within the hour) is the same late in the evening; it
  had been placed around the real time, which listed the running event on two days near midnight.
- A credential renewed by a request still in flight when the session ended was stored again after the sign-out
  had removed it, so the next start could sign in by itself.
- Calendar List: nothing above the List changes height while the reader scrolls (the open month always has six
  week rows, a month the server could not finish says so in a grey line under its name, and lines arriving by
  themselves wait until the List rests); a free day in such a month reads "Nothing known for this day yet"; an
  event waiting on the phone is drawn at full strength; the title names the month of the rows on screen; a pull
  on the week strip opens the month and a push closes it; the day's title and a title at large text wrap instead of
  leaving an empty band or breaking "in 24 months"; week numbers follow the phone's region; a month being read
  shows a spinner; an unanswered invitation's pill reads "No answer"; the offline capsule keeps the waiting count
  beside Today; a day turning while the finger moves the List leaves the reader where they are.
- Contacts: a birthday stored without its year in Apple's form (the year 1604) shows no age; the list's counts
  wait for the whole book before they show; a search says it is still looking through the mail instead of
  showing "no contact" first; a refresh that fails says which copy is shown instead of the server's words.
- Contact form: a line removed with the red minus (a number, an address, a website, the birthday, the photo)
  stays in its place struck through with Undo; Discard on a restored draft can be undone until the person types
  again; Add on one person no longer opens, or overwrites, the unfinished contact of another; why Save is off,
  and a save that did not go through, are said under the bar wherever the person is in the form; a contact
  that is only a number says what to add; an edit that changes nothing closes without asking the server;
  day, month and year look like the form's other fields; the address book's own groups show with their lock.
- Contacts: adding several to a group, a person to a group, and an address to a contact each offer Undo;
  "All mail with" counts messages in words; the person page has no events section until it can act, labels
  are all in lower case, and the name shows in the bar once scrolled away; a group's list mails everyone in
  it; a selection says how many of the selected the list does not show; chip counts are lighter than names.
- People from mail, not reachable yet outside a fixture run: "All mail with" is a line per address the person's
  mail came from, each with its own count, since the search takes one address; a number or address a contact
  already had is said as such instead of "Added"; a phone number in a mail is shown and added as the mail writes
  it, and a contact's number names them and opens their page; "Year unknown" switched off gives the stored year
  back; the person's page over the composer leaves Mail out instead of greying it, and mail from a person's page
  goes out from the account of the newest mail with them; the connections show only to a person with a calendar
  server. At the largest text the page's mail keeps its subjects, the birthday pill shrinks to its cake, the faces
  show first names whole and the offline capsule stays one line; a refused save names the address book, the form
  says what a contact without a name will be called, and a group of fewer than twelve has no letter headings.
- Contacts and people from mail, not reachable yet outside a fixture run: a line removed from the form keeps its
  Undo through a rotation or the app being ended, and a save under way when the phone turns is waited for rather
  than offered again; the chosen group chip is scrolled into view and the title counts what the list shows ("10
  of 318"); a group on a person's page opened over the composer is named, not opened; the person's buttons, Add
  buttons, the form's labels, the birthday's fields and the postal code beside the city go one under the other
  exactly when their words would not fit, at any width and text size; under "Mail with Lena" each address is its
  own line over its count, broken only after its "@" or before a dot; Add phone (mail, address, website) puts the
  cursor in the new line and the search key puts the keyboard away; a refusal stays until it is closed; "Add to a
  contact…" writes once however often it is tapped; links, addresses and numbers in notes are tappable; a person
  the server could not be asked about says so with Try again, and so does mail that could not be read; Mail tapped
  before the person's mail was read waits a moment for the account to send from; the reader's links and the New
  contact shortcut appear as soon as a calendar server is known; a mail is a "mail" (New mail to …, 30 mails) and
  "message" a text message; only Show is in the accent colour; a copied address is confirmed by the system from
  Android 13; a title stored apart from the name ("Dr.") is no longer where the list files it; a hand-off no app
  takes says so; an offline list says how old it is once, in the capsule; the form's minus and plus are both
  filled.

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
