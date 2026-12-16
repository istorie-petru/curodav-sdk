# Changelog

All notable changes to this project are documented here, one entry per tagged release.

Every app shares one version, RELEASE.WEB plus a city: 6.5.5.0 Focșani is the sixth release and goes with Curodav web 5.5.0. The city's first letter follows the release number (1 = A), from `release-names.txt`. The releases before 6 were renamed in this scheme; their old numbers are in brackets.

## [8.5.6.5] Histria

Goes with Curodav server 5.6.5 and works with servers from 5.5.0.

Every app:

- Install and update the apps from Droid-ify. Add the repo https://istorie-petru.github.io/curodav-sdk/repo once.
- Connects to a Docker or Tailscale install over plain http://. This works only for home network and Tailscale addresses (private IPs, 100.x, .local, .lan, .ts.net and bare names). Any other address still needs https://. An address typed without http:// or https:// gets the right one, and the address field starts empty.
- No pop-in on opening: your picture and name show in the first frame, in the header and in Settings, and the server version is remembered.
- No storage question on the main thread, so no freezes from it. The phone place needs no question. Downloads and storage learns about a memory card in the background.
- A freeze from before an update is reported under the version that had it, not the new one.

Curodav Sound:

- The Library and song pages open without a delay. Kept songs come from memory instead of one disk check per song, and the song index is read while the window opens.

Curodav Mini and Captures:

- Thumbnails already in memory show at once in Files and Captures.

## [7.5.6.4] Galați

Goes with Curodav server 5.6.4. Crash reports, artists' pictures and the mixes' covers in Sound need a 5.6.4 server; on an older server the apps work without them.

Every app:

- One header on every main page: the search pill, the page's actions and your picture. The picture opens a card with notifications, the app's places, the app switcher, Settings and sign out. No More tab any more.
- Back follows Android's predictive back instead of swiping between tabs.
- Every app keeps its crashes and freezes and sends them to the server log (Settings > Logs on the web).

Curodav Mini:

- The bar is Today, Tasks, Notes, Files. Calmer Today, Tasks, Notes and Files.
- A calm Markdown note editor: a back and ⋯ header, space and tag pills, six keys above the keyboard, an Insert sheet with Markdown hints, and Preview in the menu.

Curodav Plack:

- No more freezes: the download place is found once, not for every book.
- The bar is Home, Library, Tracking. The side edges of the reader turn pages.

Curodav Sound:

- No more freezes: the download place is found once, not for every song. The song you ask for starts even when some are missing.
- Covers made on the web: artists' own pictures on Home, Artists, Search, the artist page and Replay, and the mixes' covers.

Curodav Pineart:

- Follows the Curodav look.
- NSFW mode is strict: NSFW pictures are fetched only in NSFW mode and never written to the phone, naming an NSFW keyword no longer shows its pictures, and the keyword picker offers an NSFW keyword only when typed in full.

Curodav Feeds:

- NSFW links never show, even from an older server. They stay in Pineart's NSFW mode.

## [6.5.5.0] Focșani

Goes with Curodav server 5.5.0. The account look and the server version on About need a server with dev 84ab12f or newer; older servers keep the phone's own look.

Every app:

- One version for all seven apps, with a city name, shown on About with the web version it goes with and the oldest server it works with. About checks GitHub once a day and shows "Update available" with a link to the APK; nothing installs by itself.
- Settings is a hub of pages: the app's own pages, then Appearance, Notifications, Downloads and storage, Sync and data, Privacy and lock, Server and account, About.
- Appearance: the apps follow the theme (Fidelity, Nord, Gruvbox, Red Pine, Black, White), mode and accent of your Curodav account, and the phone can choose its own. Text size and the phone's wallpaper colours too.
- Notifications: Sound, Silent or Off for each kind of notification, and quiet hours that turn every sound off.
- Downloads and storage: books, songs and other downloads go to the phone or to the SD card (no permission asked), with the space used and left, moving everything when the place changes, downloads on Wi-Fi only, space always left free, and emptying the cache.
- The picture in the header opens a small menu: Settings, Statistics, Sign out.
- Privacy: hide the app's screen in recent apps.
- Wide screens (tablets, unfolded phones): a rail instead of the bottom bar. In Plack an item opens in a panel on the right of its list, in Sound an album, artist or playlist does.

## [5.5.5.0] Ephesus (was 1.3.0)

Goes with Curodav server 5.5.0. Captures, Mini's two-way calendar, Plack's films and the notes as files need a 5.5.0 server.

Every app:

- Pairing: the app that reads the pairing code now also hands Purse, Feeds and Captures their own tokens (before, it could not see them on Android 11 and later).
- One search bar in every app, and one Connect, About and Settings screen. Plack and Pineart share one reader frame, and every app draws the same cover while a picture is missing.
- Widgets: one kit with aligned rows, drawn tick boxes and icon buttons, corners that follow the launcher, and a look per widget (app or phone colours, light or dark, solid or see-through) set from the widget on the home screen.
- App icons are fitted by their drawn shape, so they all look the same size.
- APKs with this version: all seven, since the pairing fix is in every app.

Curodav Captures (new, 1.0.0):

- A new app for the pictures and videos you take. Photos is your server's timeline with search chips, a scrubber that jumps through every month, and 2 to 10 pictures per row.
- On this phone shows the phone's own pictures, with backup of the folders you choose (resumable, on Wi-Fi and while charging by default), upload of chosen or shared items, and RAW files.
- Albums (auto albums with rules made on the phone), places, folders, similar pictures, archive and bin. A viewer with zoom and video, and Change date for a selection, with Undo.
- Remove phone copies offers only copies your server confirms holding unchanged, and moves them to Android's trash. An edit made on the phone is kept as a copy or replaces the server's, as you choose.
- Widgets On this day and Newest, and the Captures Contact Sheet under Settings, Statistics.

Curodav Mini:

- The calendar in Android syncs both ways in the background, in the Curodav account, and replaces Radicale and DAVx5. Events added, changed or deleted in the phone's Calendar app go to the server. What the server keeps, such as classes and exam dates, is put back, and repeating events made in Android stay on the phone.
- Notes and Files look alike and show notes as the files they are: spaces and tags are folders of Collections, Notes, and a note file opens in Notes.
- Files opens at Collections, with Home as one folder among the others.
- Habit days and a task's date and tags are edited from the list.
- A Today widget, a rebuilt Notes widget, habit amounts in round steps, and a Month widget that stays one row.
- Writing contacts into Android works again.

Curodav Plack:

- Films and episodes play from the server: Play, Continue watching or Watch again on a film, an Episodes list on a series, and a full-screen player that keeps your place and marks the entry watched.

Curodav Sound:

- A download queue under Settings, Playing: every song waiting or downloading and why it waits, with cancel and "download now", and the songs that failed, to try again.
- Playlists can be kept on the phone, and downloads and the queue follow songs renamed on the server.
- The lyrics screen uses the player's own controls, with the heart in its header.
- The player widget shows covers and has a layout per size.

Curodav Purse:

- Scheduled payments are gone: no Coming up list, no posting dialog and no payment reminder.
- Tapping an entry always opens that entry. The add widget has words.

Curodav Feeds:

- Follow, edit and drop feeds, and save, edit and delete links, from the phone.
- A new unread widget, and its headlines open in the reader.

Curodav Pineart:

- Asks before deleting a link. Shares the page title and settings screen with the other apps.

## [4.5.4.0] Delphi (was 1.2.0)

- Curodav Feeds, a new app for reading: your followed sites grouped by keyword, unread, starred and all articles, search, a whole-article mode, and links saved from the browser's share menu. One quiet digest in the morning and one in the evening with the articles of the feeds you marked important. Sources and links are managed in Curodav on the web, in the Feeds folder of the explorer. Needs a server version that has Feeds.
- Mini: a Contacts section under More, searchable and editable offline. Two switches in Settings write a read-only copy of your contacts and events into Android, in a Curodav account and calendar of their own. A phone paired before this version must be paired again to get the contacts permission.
- Every app shows your Curodav name and picture in its settings; Pineart also shows and edits the banner and bio. Needs a server 5.3.2 or newer.
- APKs with this version: Curodav Mini and Curodav Feeds; the other apps are unchanged since 1.1.1.

## [3.5.3.1] Callatis (was 1.1.1)

- Pairing: a connection link now asks before connecting and is refused while the app is already connected.
- Every app: the December year-in-review card is gone from the home screens; the review stays under Settings, Statistics.
- Sound: the Playlists tab and "add to playlist" are grids of covers; the year in review is under Settings, Statistics.
- Every app: swipe sideways between the pages of the bottom bar.
- Pineart: opening another picture no longer shows the one before it; a board or keyword search and a selection are kept while you look around.

## [2.5.3.0] Brașov (was 1.1.0)

- Plack: a series page with every volume, the numbers missing between them, continue reading and download the next three; comic pages named in capital letters open.
- Curodav Purse, a new app for money: expenses, income and transfers added on a keypad (offline too), account balances, scheduled payments with a reminder, history with search, spending by tag, widgets, a year in review and a screen lock. Needs a server 5.3.0 or newer with Finance switched on.
- Every app: a year (or month) in review as a three-page PDF with its own name (Sound Replay, Plack Marginalia, Mini Rundown, Pineart Gallery Night, Purse Receipts), a title you earned, figures and charts, to save or share.
- Plack and Sound read their lists again on coming back after five minutes, and on pulling down.
- Sound: an offline strip with the songs kept on the phone, recent searches and genres in Search, artists on the home song tiles.
- Plack: drawn covers where there is none, the status in one row, and definitions for looked-up words (needs a server 5.3.0 or newer).
- Mini: swipe a task to finish it or move it to tomorrow, search and add in one row in Notes, pull to refresh, task counts in the week view, tappable checklists in the editor without line numbers, Recent files kept for offline and without the Library's record files.
- Pineart: NSFW mode behind the phone's screen lock, and pages that explain themselves when empty.
- Pineart: two home screen widgets, one picture that changes (from everything or one board) and a mosaic of the newest ones. Neither shows sensitive pictures.

## [1.5.1.6] Apulum (was 1.0.0)

The first public release of the Curodav Android apps. They need Curodav server 5.1.6 or newer.

- Curodav Mini: browse, upload and edit files; write notes in Markdown, offline too; tasks, events and habits with an agenda; reminders; Agenda, Month, Habits and Notes widgets.
- Curodav Plack: the library with downloads, a reader for EPUB, MOBI, AZW3, FB2, PDF and comics, highlights and bookmarks, reading time and statistics, tracking by status, adding titles from trending, popular and search lists, and a Continue reading widget.
- Curodav Sound: a home page that plays with one tap, music browsing and search, background playback, queue, playlists and collections, synced lyrics, equaliser, sleep timer, downloads, listening statistics and a player widget.
- Curodav Pineart: a picture feed, boards, links, keywords with categories and a graph, a mode for sensitive pictures, and saving pictures shared from other apps.
- All four: connect with one QR code, Material 3 themes with a colour and icon per app, and a clear strip when the phone is offline.
