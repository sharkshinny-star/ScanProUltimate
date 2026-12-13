# Design note: check the library after the first Home content (audit P1)

Status: **proposal, nothing built, nothing measured.** A data-safety feature (R289, F592), so it is written down first, as
`CLAUDE.md` asks. Owner decisions are needed on the questions at the end.

## 1. Today (read from the code, 2026-12-12)

- `DocumentDatabase.room` is lazy; its first use (on `Dispatchers.IO`, which every Home list query waits on) runs
  `LibraryGuard.prepare`, then `setAsideNewerDatabase`, then `Room.databaseBuilder(...).build()`. Room uses its default
  open helper (`FrameworkSQLiteOpenHelperFactory`; no `openHelperFactory`, no `setDriver`).
- `prepare` opens the file read-write with a no-op `DatabaseErrorHandler` and runs `PRAGMA quick_check(5)` (FTS
  complaints ignored). Healthy: once every 24 h it runs `wal_checkpoint(TRUNCATE)` and copies the whole file into
  `<name>-copies` (3 kept). Not healthy: the files are renamed `.corrupt-<time>`, the newest healthy copy is put back or
  the library starts empty, and a notice file makes `AppViewModel` show one message.
- Why it exists: `SupportSQLiteOpenHelper.Callback.onCorruption`, which Room's `RoomOpenHelper` does not override, logs and
  calls `deleteDatabaseFile` (checked in the bytecode of `androidx.sqlite:sqlite-android:2.6.2`).
  `FrameworkSQLiteOpenHelper` installs a `DatabaseErrorHandler` that calls it. So a corrupt file is **deleted silently**.
- **Gap found while reading:** that handler fires on any `SQLiteDatabaseCorruptException`, not only at open. Corruption
  that `quick_check` did not see at start-up, or that appears during the session, still deletes the library today.
- Cost: `quick_check` reads every page of the file, so it grows with the library; the daily copy writes the whole file
  once. **Neither has been timed on a phone** (R295). The only number on record is "about 460 ms under StrictMode" for
  the file checks together, on the main thread, before they were moved off it; it does not separate the two.

## 2. Options

### (a) A non-deleting error handler for Room, then check after the first overview

Give the builder `openHelperFactory(SafeOpenHelperFactory(FrameworkSQLiteOpenHelperFactory()))`. The wrapper rebuilds the
`SupportSQLiteOpenHelper.Configuration` with the same name, `noBackupDirectory` and `allowDataLossOnRecovery` (false)
and a callback that delegates everything to Room's callback except `onCorruption`, which only closes the database,
records "corrupt" (the notice file) and never deletes. With that in place the full `quick_check` can run on Room's own
connection a few seconds after Home has drawn (one IO job, low priority), and the daily copy with it.

- What can go wrong: (1) Home reads a file that is corrupt but not yet detected; pages may be missing or a query may
  throw. Room then raises the error to the caller instead of starting empty, so every list must show an error state, not
  crash. (2) Recovery now has to happen **while Room is open**: close Room, move the file aside, put the copy back, and
  restart the process (or rebuild the Hilt singleton), with a message. (3) Writes made in the minutes before detection go
  into the broken file and are lost with it (they are also absent from the copy). (4) Wrapping the factory must not drop
  any of Room's callbacks (`onConfigure`, `onCreate`, `onUpgrade`, `onDowngrade`, `onOpen`); a missed one breaks
  migrations. (5) Room versions after 2.8 may move to `SQLiteDriver`, where this hook differs.
- Tests: Robolectric with the existing corrupt fixtures (`LibraryGuardTest`): open a corrupt file through the wrapped
  factory and run a query; assert the file still exists, a `.corrupt-` file or notice is written, and nothing is
  deleted. A migration test (3 to 6) through the wrapper. A test that the deferred check, on a corrupt file, closes Room
  and restores the copy. The current `prepare` tests stay.
- Measure on a phone first: time from launch to first Home content with the check before Room (today) and after, on a
  small and a large library (for example 50 and 2,000 documents, the latter's file size noted); how long `quick_check`
  alone takes on those files.

The wrapper alone (without moving the check) closes the gap in section 1 and changes no timing: worth doing first.

### (b) Skip the check when the file is unchanged since the last passing check

After a passing check, store the size and modification time of the database and its `-wal` file (in `no_backup`, not
the database). At start-up, skip `quick_check` when all four match; always check after an app update, after a restore,
and at least every N days.

- What can go wrong: (1) Android has no clean-shutdown hook (the process is killed), so "clean shutdown" cannot be
  recorded; only "unchanged since a check" can. (2) Any write changes the WAL, and the app writes most sessions, so the
  skip may rarely apply; that is the first thing to measure. (3) Storage that decays without changing size or time is
  not seen until the forced check, so this option is only safe together with the wrapper in (a). (4) In WAL mode the
  SQLite header's change counter is not updated per commit, so it cannot replace size and time.
- Tests: unit tests for the marker (match, mismatch on each field, forced interval, update); a Robolectric test that a
  corrupt file with a matching marker is still never deleted (needs (a)).
- Measure first: on the owner's phone, over a week, how many cold starts would have skipped the check.

### (c) Move only the daily copy off the start-up path

Keep the check where it is; run the copy after Home has drawn (a delayed IO job or a WorkManager one-off with
`setRequiresStorageNotLow`).

- What can go wrong: (1) Room is now open, so the copy must not be torn by a write: checkpoint through Room's connection,
  then copy while holding a write transaction (`BEGIN IMMEDIATE`) so no other writer runs; `VACUUM INTO` would be cleaner
  but needs SQLite 3.27, newer than minSdk 24 ships. (2) A copy must still only be made from a file that passed its
  check this session (today's invariant); check the copy itself before it replaces an older one. (3) The app may be killed
  mid-copy: the existing `.part` then rename already covers it.
- Tests: Robolectric: copy runs after open, while another coroutine writes; the copy opens and passes `quick_check`;
  three copies kept; a corrupt-at-start file is never copied.
- Measure first: how long the copy takes on a large file, and how often the 24 h copy falls on a cold start at all (it
  costs only on one start a day, so its share of the delay may be small).

## 3. Recommendation

Status 2026-12-12: step 1 (the non-deleting wrapper) is done as F611 (`data/SafeOpenHelperFactory.kt`); steps 2 and 3 wait for phone measurements.


1. **Now, independent of speed:** add the non-deleting wrapper from (a), keeping `prepare` exactly as it is. It closes
   the mid-session deletion gap and is the safety net that (a)'s deferred check and (b) both need.
2. **Measure on a phone** (R295): cold start to first Home content, and `quick_check` and the copy alone, on a small and
   a large library, release build.
3. Only if the check is a visible share of start-up: do (c) first (smallest change), then (a)'s deferred check. Leave (b)
   unless the measurements show that most starts would skip; it adds state for an uncertain gain.

## 4. Open questions for the owner

1. May the wrapper in step 1 be built now (no new dependency; it changes how Room is opened, so migrations get a test)?
2. If the check moves after the first overview and finds corruption, is a restart of the app with a message acceptable,
   or must recovery happen without one?
3. What start-up delay is acceptable before this is worth changing (for example, under 100 ms on a 2,000-document
   library: leave it)?
4. Which phone and library size count for the measurement (the owner's OnePlus with a real library, or a seeded one)?
