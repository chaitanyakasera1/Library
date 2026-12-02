# Library — Feature Roadmap

Suggested next features for the Library PDF reader, based on what the app does today.
Tick a box when the feature ships.

## What already exists

- Local login / signup (stored on device)
- Wooden bookcase shelf with PDF covers, import from picker, "Open with" and share
- Reading position, progress and "Continue reading"
- Scroll mode and book-style page turning
- Reader mode (reflowed text) with text size and serif / sans typeface
- Auto-scroll with speed control (keeps screen on while playing)
- Pinch-to-zoom, pan and zoom buttons in book mode
- Settings screen for reading defaults
- Side drawer with "Soon" placeholders for Favorites, Collections, Help & feedback

---

## Checklist

### Priority 1 — Finish what the menu already promises
- [ ] **1.1 Favorites**
- [ ] **1.2 Collections (custom shelves)**
- [ ] **1.3 Help & feedback**

### Priority 2 — Core reading features
- [ ] **2.1 Bookmarks**
- [ ] **2.2 Table of contents / outline**
- [ ] **2.3 Search inside a book**
- [ ] **2.4 Go to page + page slider**
- [ ] **2.5 Reading themes (Light / Sepia / Dark / Black)**
- [ ] **2.6 In-app brightness and keep-screen-on**

### Priority 3 — Shelf and library management
- [ ] **3.1 Search, sort and filter the shelf**
- [ ] **3.2 Rename book / edit metadata**
- [ ] **3.3 Bulk import and multi-select delete**
- [ ] **3.4 Password-protected PDFs**
- [ ] **3.5 More formats (EPUB, TXT)**

### Priority 4 — Study and engagement
- [ ] **4.1 Highlights and notes**
- [ ] **4.2 Reading stats and streaks**
- [ ] **4.3 Daily reading goal and reminders**
- [ ] **4.4 Text-to-speech (read aloud)**
- [ ] **4.5 Dictionary / translate on long-press**

### Priority 5 — Platform and quality
- [ ] **5.1 Backup and restore**
- [ ] **5.2 Home-screen widget**
- [ ] **5.3 App-wide dark theme and theme toggle**
- [ ] **5.4 Accessibility pass**
- [ ] **5.5 Move storage to Room + DataStore**
- [ ] **5.6 Unit and UI tests**

---

## Feature details

### Priority 1 — Finish what the menu already promises

#### 1.1 Favorites
**What:** A heart toggle on each book (long-press menu on the shelf and in the reader top bar). The Favorites drawer item shows only hearted books.
**Why:** The drawer already shows it with a "Soon" badge. It's the cheapest visible win.
**How:** Add `isFavorite: Boolean` to `Book` and to `shelf.json` (read it with `optBoolean` so old files still load). Add `ShelfRepository.setFavorite(id, value)`. Filter in `ShelfViewModel`. Remove `comingSoon` from `MenuItem.Favorites`.

#### 1.2 Collections (custom shelves)
**What:** User-made groups like "Study", "Novels", "Work". A book can be in several. Each collection shows as its own bookcase.
**Why:** Also a "Soon" item. Big libraries need grouping.
**How:** Store `collections: [{id, name, bookIds}]` next to the book index. Add a "Add to collection" action in the book menu. Add a collections list screen and a route in `LibraryNavHost`.

#### 1.3 Help & feedback
**What:** A simple screen with FAQ (how to import, reader mode vs PDF mode, auto-scroll) and a "Send feedback" button that opens an email intent with app version and device model filled in.
**Why:** Removes the last "Soon" badge and gives users a way to report bugs.
**How:** Static Compose screen plus `Intent.ACTION_SENDTO` with a `mailto:` URI.

### Priority 2 — Core reading features

#### 2.1 Bookmarks
**What:** Tap a ribbon icon to bookmark the current page. A bookmarks sheet lists them with page number and a snippet; tap to jump.
**Why:** The most-requested feature in any reader. The app already tracks page + offset, so jumping is easy.
**How:** `bookmarks: [{page, offset, createdAt, label}]` per book. Reuse `ReadingPosition` for the jump.

#### 2.2 Table of contents / outline
**What:** A chapters list built from the PDF's outline. Tap a chapter to jump to it.
**Why:** Long books are hard to move around in with scrolling alone.
**How:** PdfBox (already a dependency) can read `PDDocumentOutline`. Load it in `ReaderViewModel` on a background thread. If a PDF has no outline, hide the button. In reader mode, headings found by `Reflow` can serve as a fallback TOC.

#### 2.3 Search inside a book
**What:** A search bar in the reader. Shows matches with page numbers and surrounding text, highlights the match, and has next / previous buttons.
**Why:** Essential for textbooks and reference PDFs.
**How:** `PdfTextExtractor` already pulls text per page. Build a per-book text cache, search it, and in PDF mode draw highlight boxes using PdfBox text positions.

#### 2.4 Go to page + page slider
**What:** Tap the page indicator to type a page number. A slider at the bottom scrubs through the book with a page preview.
**Why:** Fast navigation, especially in book mode where you can only flip one page at a time.
**How:** Small dialog + `Slider` bound to the pager / list state.

#### 2.5 Reading themes (Light / Sepia / Dark / Black)
**What:** Page background and text color presets. In PDF mode, dark themes invert the rendered page (with an option to keep images un-inverted).
**Why:** Night reading and eye comfort. Black theme also saves battery on OLED screens.
**How:** New `ReaderTheme` enum in `ReaderPreferences`. For PDFs, apply a `ColorMatrix` color filter to the page bitmap. For reader mode, just change the colors.

#### 2.6 In-app brightness and keep-screen-on
**What:** A brightness slider in the reader that only affects the app, and a "Keep screen on while reading" setting (today it's only on during auto-scroll).
**Why:** People often read in bed and want a dimmer screen than the system minimum.
**How:** Set `window.attributes.screenBrightness`, plus `view.keepScreenOn` from a new preference.

### Priority 3 — Shelf and library management

#### 3.1 Search, sort and filter the shelf
**What:** A search field on the shelf. Sort by recently opened, recently added, title, or progress. Filters: Not started / Reading / Finished.
**Why:** The shelf gets hard to scan after ~20 books.
**How:** All the data is already on `Book` (`addedAt`, `lastOpenedAt`, `progress`, `isFinished`). Do it in `ShelfViewModel` and remember the choice in preferences.

#### 3.2 Rename book / edit metadata
**What:** Edit the title and author, and pick a different page as the cover.
**Why:** File names like `scan_0042.pdf` make bad titles.
**How:** Long-press menu → edit dialog. Read PDF metadata (title / author) with PdfBox at import time as a better default.

#### 3.3 Bulk import and multi-select delete
**What:** Pick several PDFs at once, or import a whole folder. Long-press to select several books and delete or add them to a collection.
**Why:** First-time setup with many books is slow one at a time.
**How:** `OpenMultipleDocuments` / `OpenDocumentTree` contracts. Show an import progress sheet.

#### 3.4 Password-protected PDFs
**What:** Ask for the password when importing a locked PDF.
**Why:** Import currently fails with "Password-protected PDFs aren't supported yet".
**How:** PdfBox can open with a password and save a decrypted copy to app storage, or keep the password in encrypted storage.

#### 3.5 More formats (EPUB, TXT)
**What:** Import EPUB and plain text files.
**Why:** Many free books come as EPUB.
**How:** EPUB is zipped HTML. Its text can feed the existing reader-mode pipeline (`ReflowText`/`ReflowBook`), so most of the UI is reused.

### Priority 4 — Study and engagement

#### 4.1 Highlights and notes
**What:** Select text in reader mode to highlight it in a color and attach a note. A Notes screen lists everything per book, with export to text or Markdown.
**Why:** Turns the app into a study tool.
**How:** Store `{page, startChar, endChar, color, note}`. Easiest to start in reader mode, where the text is already in Compose.

#### 4.2 Reading stats and streaks
**What:** Time read today / this week, pages per day, books finished this year, and a daily streak.
**Why:** Motivating, and the drawer already shows simple stats (`LibraryStats`).
**How:** Log reading sessions (start, end, pages) from `ReaderViewModel`. Show a stats screen with simple charts.

#### 4.3 Daily reading goal and reminders
**What:** Set a goal (e.g. 20 min or 10 pages a day) and an optional daily notification.
**Why:** Builds a habit. Pairs with stats.
**How:** WorkManager or AlarmManager for the reminder. Needs the notification permission on Android 13+.

#### 4.4 Text-to-speech (read aloud)
**What:** Play / pause reading aloud with speed control, highlighting the current sentence, continuing in the background.
**Why:** Hands-free reading. It fits next to auto-scroll.
**How:** Android `TextToSpeech` on the reflowed text. Add a media-style foreground service for background playback.

#### 4.5 Dictionary / translate on long-press
**What:** Long-press a word in reader mode to see its definition or translation.
**Why:** Helps with hard texts and language learning.
**How:** Start with `Intent.ACTION_PROCESS_TEXT`, which hands the word to installed dictionary / translate apps. No API keys needed.

### Priority 5 — Platform and quality

#### 5.1 Backup and restore
**What:** Export books, progress, bookmarks and settings to a single `.zip`, and import it on a new phone.
**Why:** Everything lives in app-private storage, so it's lost if the app is uninstalled.
**How:** Zip `filesDir/books`, `covers` and `shelf.json` and save it with `CreateDocument`. Also configure Android Auto Backup rules for the small files.

#### 5.2 Home-screen widget
**What:** A widget showing the current book's cover and progress. Tap to resume.
**Why:** One tap back into reading.
**How:** Jetpack Glance widget fed from `ShelfRepository`.

#### 5.3 App-wide dark theme and theme toggle
**What:** A System / Light / Dark choice in Settings, with a dark walnut version of the bookcase.
**Why:** `Theme.kt` follows the system theme, but the shelf's wooden colors are fixed.
**How:** Add a preference and pass it to `LibraryTheme(darkTheme = …)`. Add dark variants of the `Walnut` / `Amber` colors.

#### 5.4 Accessibility pass
**What:** Content descriptions on all icons, TalkBack labels for books ("Title, 45% read"), large touch targets, and support for system font scaling.
**Why:** Required for a good Play Store rating, and the right thing to do.
**How:** Audit with Accessibility Scanner and fix issues.

#### 5.5 Move storage to Room + DataStore
**What:** Replace `shelf.json` and SharedPreferences with a Room database and DataStore.
**Why:** Bookmarks, highlights, collections and stats will make the JSON index slow and fragile. Do this before or alongside Priority 2–4.
**How:** One-time migration that reads the old `shelf.json` on first launch.

#### 5.6 Unit and UI tests
**What:** Tests for `Reflow` paragraph detection, `ShelfRepository` import/remove, progress math, and key screens.
**Why:** Only the template example tests exist. The reflow logic especially is easy to break.
**How:** JUnit for pure logic, Compose UI tests for shelf and settings.

---

## Suggested order

1. Favorites → Search/sort shelf → Reading themes (quick, visible wins)
2. Room + DataStore migration (foundation)
3. Bookmarks → Table of contents → Go to page → Search in book
4. Collections → Highlights & notes → Stats & goals
5. Text-to-speech, EPUB, backup, widget
