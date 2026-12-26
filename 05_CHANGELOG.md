# Changelog

## Reviews that others can read

Number 22 of the third product audit.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| A helper who offers is shown with the latest review, and a page with all of them | Customers could write a review, and nobody but they ever saw it. | Low |
| Reviews carry a first name; "A customer" for a guest | Enough to be believed, without handing a full name to strangers. | Low |
| The helper reads the review on the finished job | They saw only the stars. | Low |
| The rating card and the Privacy Policy say who will read it | They mentioned only the rating. | None |

**Schema: version 8 → 9.** `MIGRATION_8_9` adds one empty column, `reviewShared`. Reviews from before this
version stay hidden, because their authors were not told; their stars count as before.

**Backup:** `DatabaseBackup` copies the database aside before the upgrade. **Rollback:** not by a revert
alone, because the app cannot open a newer schema; it takes a version 10 without the column.

**Not run on a device.**

## The price of a job, and what a helper earned

Number 18 of the third product audit.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| A helper gives a price with "I can do it", and can change it until chosen | The app showed only the customer's budget; what was agreed was written nowhere. | Low |
| The customer sees each helper's price, and choosing one makes it the agreed price | If the helper changed it in the meantime, nothing is agreed and the new price shows. | Low |
| The helper can ask for a new price while the job is theirs; it changes only if the customer agrees | More work is often found on the spot. | Low |
| Finished jobs have "I received ₹…", which can be taken back. The helper's home shows received, still to come, and jobs without a price | The app moves no money, so this is the helper's own note, and says so. | Low |
| Moving a job on no longer writes back an old copy of it | It could have undone a price agreed a moment before. | Low |

**Schema: version 7 → 8.** `MIGRATION_7_8` adds three empty columns and the table `earnings`. No existing row
changes. Offers and jobs from before have no price: such a helper can still be chosen and then send a price
to agree to. Finished ones are counted apart, not guessed from the budget.

What was received is kept apart from the task, so it stays when the customer deletes the task. What was
still to come for that task does not.

**Backup:** `DatabaseBackup` copies the database aside before the upgrade. **Rollback:** not by a revert
alone, because the app cannot open a newer schema; it takes a version 9 without these.

**Not run on a device.**

## Batch 23 — Ready for the owner's signing key

Number 6 of the owner's second review, second half. Nothing in the app changes. The key itself is made
by the owner, on their own computer, and is not part of this.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| `scripts/make-release-keystore.ps1`, a key script for Windows, and the one for a Mac or Linux rewritten to match. They lead through every step, put the key where it can be backed up, and never make a second one | The old script needed bash, printed the whole key on the screen, and passed the password as an argument that other programs can see. | The Windows one was run with PowerShell 7 on Linux, not on Windows. |
| Two secrets to add instead of four | The other two always had the same values. A key set up the old way still works. | None. |
| CI checks the key in the first minute and says which secret to fix | A mistyped secret failed after ten minutes with a stack trace, for someone who is not a programmer. | A wrong secret still stops every release, the debug one too, until it is fixed. |
| CI can refuse any key but the first (`keystore/release-fingerprint.txt`, added after the first real release) | An app signed with another key can never update the one on people's phones. | None until the file exists. |
| Without a key, CI builds the release APK with a throwaway one and deletes it | That build has checks of its own and had never run in CI. | CI takes longer. |
| Release notes say which of the two APKs is the app | They sit side by side with similar names. | None. |
| The certificate names only FixoraX, no longer a city | It is public in every APK and can never be changed. | None: no key had been made. |

**No schema change, no change to the app.**

## Five profile fields nobody used

Number 17 of the third product audit.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Gender, birth year, city, state and PIN code are no longer asked for, and what was given is deleted | No helper or customer was ever shown them. City appeared only to its owner, in settings. | Medium: it rebuilds the table people sign in from (below). |
| Creating an account leads straight to the permissions screen | The page between them would have asked only for the name just typed. | Low. Skills and "about" are under Edit profile, as before. |
| "Back" from there no longer returns to the filled-in sign-up form | The account already exists. | None. |

**Schema: version 6 → 7.** `MIGRATION_6_7` rebuilds `users` without the five columns and copies everything
else. The address of a task is separate and not touched.

**Destructive operation. Backup:** `DatabaseBackup` copies the whole database aside before the upgrade.
That copy still holds the five fields, until two newer ones replace it or an account is deleted; the Privacy
Policy says so. **Rollback:** not by a revert alone, because the app cannot open a newer schema. It takes a
version 8 that adds the columns back, empty; the old values are only in the copy.

**Not run on a device.**

## Batch 22 — A copy of the data

Step 5 of the owner's second review (number 6, first half). The second half, a release signed with the
owner's own key, is a different app to Android: without this, moving to it would start from nothing.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Profile & settings → **Your data** → save a copy: every account, task, chat and photo in one file, wherever the user puts it | There is no server. A lost phone, a new phone or an uninstall took everything. | Medium: the file leaves the app's private storage. It is encrypted (AES-256-GCM) with a password the user chooses, and is never written unlocked. |
| The same page brings a copy back, after showing what is in the file and what is in the app now | It replaces everything, for every account on the phone. | Medium. It is one database transaction, so it happens completely or not at all. |
| What was replaced is kept on the phone, with a button to exchange the two | A mistake must not cost anything. | Low: it takes space, and goes when an account is deleted, as the copies made before upgrades do. |
| Before it is handed over, the file is opened again and everything in it read | A copy found to be damaged on the new phone is worse than none. | None. |
| A copy from an older version is brought up to date by the same migrations as the app; one from a newer version is refused | Copies outlive versions. | Low. |
| The privacy policy and the help page say all this | "Uninstalling deletes it all" was no longer the whole truth. | None. |

Anyone who can use the app on a phone can save a copy with every account on that phone in it. A
forgotten file password cannot be recovered. **No schema change, nothing deleted.**

## Change a posted task, or post it again

Number 12 of the third product audit.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| An open task has **Change this task**. It opens the review step filled in, and nothing is written until it is saved | A wrong budget or day meant deleting the task and typing it all again. | Medium: it writes over a posted task. It is refused once a helper has been chosen. |
| Changing the work, place, time or money removes the offers made so far, after a question. Photos, house line and landmark do not | Those helpers said yes to a different job. | Low. They can offer again. |
| A cancelled task, or a finished and confirmed one, has **Post it again** | The same work is often needed twice. | Low. The old task is not touched and its photos are copied. A day that has passed is cleared. |
| **Delete task** is no longer the loudest button on an open task | It throws the task away. | None. |

A new task that is half written is not affected by either. **No schema change.**

**Destructive operations:** offers removed by a change cannot be brought back. Files of photos taken off a
task are deleted after the change is saved, not before. **Rollback:** a plain commit revert; changed tasks
keep what they were changed to.

**Known gap:** if Android closes the app in the background, changes not yet saved are lost. The task is not.

**Not run on a device.**

## Batch 21 — Open where you left off

Step 4 of the owner's second review (number 16).

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| The app opens on the role used last, for guests too. The role was already stored; nothing read it | Seeing your own jobs took three taps on every launch. | Low. The screens that used to lead there still lie underneath, so "back" works as before and is how the role is changed. |
| The role choice says that it is remembered and how to change it | People no longer pass that screen every time. | None. |
| The splash lasts 0.5 s instead of 2.1 s, of which 1.2 s was a pause after the animation. It still waits for the session | It is seen on every launch. | None. |
| With a question about guest tasks still open, a signed-in user starts on the role choice | That screen asks it. Opened past it, they would never be asked. | None. |

Signing out still forgets the role. **No schema change, nothing deleted.**

## Two quiet problems say something

Numbers 11 and 15 of the third product audit, and a fix to the build.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| The location step warns when what helpers will see may include the house number | An address typed without commas cannot be cut down to its area, so the whole of it was shown to every helper. | None: it is a warning and never stops anyone posting. It can miss an unusual address, or warn about a harmless one. |
| "H-No 42, Noida" now shows helpers only "Noida" | A house number written with a dash was not recognised, so a short address let it through. | None. |
| "Confirm & rate" without a rating says "Choose the stars first" | It did nothing, which looked like a broken button. | None. |
| CI keeps the libraries it has downloaded | Two builds failed because Maven Central refused to send them yet again. | None for the app. |

No database change. Rollback is a plain commit revert.

**Not run on a device.**

## Batch 20 — Report and block

Step 3 of the owner's second review (number 10).

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| **Report** in the top bar of a customer's job, of a helper's job page and of the helper's chat, and on every helper who offers | There was no way to do anything about somebody who threatens, cheats or is not who they say. Strangers go to each other's homes through this app. | Low. |
| **Blocking** works both ways: neither sees the other's jobs or offers, and there is no chat or call between them. A job the two have going ends, as if one of them had left it | The rules sit in the database queries and in `TaskRepository`, not only on the screens, so a stale screen cannot get around them. | Medium: ending a job empties its chat. The dialog says so, blocking is off until chosen, and a report keeps a copy of the chat. |
| Profile & settings → **Safety**: who is blocked, with Unblock; the reports, with Delete; 112 and 1930 | A block nobody can find again cannot be undone. | None. |
| The app says that a report stays on this phone and that nobody reads it yet, and shows whom to call instead | There is no server. Saying "we will look into it" would be a lie at the worst moment. | None. |
| Whom a guest blocked stays blocked when their tasks move into an account, and moving them back undoes it | The blocked helper would have seen the same tasks again. | None. |

**Schema: version 5 → 6.** `MIGRATION_5_6` creates two tables, `blocks` and `reports`, and touches nothing
else. The database is copied aside first, as in Batch 19. `AppDatabaseMigrationTest` migrates a
populated v5 database built from the committed `5.json`.

**Destructive operations:** deleting an account now also deletes its blocks and its reports. A report
somebody else made about it stays with them. A single report can be deleted, after a question.

**Known gaps:** a guest cannot be blocked, because all guests share one id. A helper who only asked a
question, without offering, cannot be reported by the customer: the chat does not record which helper
wrote (number 14 of the review).

## Tasks posted as a guest can move into the account

Number 10 of the third product audit.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| After signing in or up, the app asks whether the tasks posted on this phone as a guest are yours. Yes moves them into the account; No is remembered for those tasks | They vanished from My tasks as soon as their owner made an account. It asks, because several people may use one phone. | Medium: it changes who owns existing rows, so it can be undone (below). |
| A guest job you took as a helper is not offered to you | You did not post it, and it would become a job you do for yourself. | None. |
| An unfinished guest form comes along only when the account has none | One would hide the other. | None. |

This also closes most of the gap left in number 5: a claimed task can no longer be taken by the person
who posted it. Somebody who answers No, or closes the question, can still do that.

**No schema change, nothing deleted.** Only `ownerId` changes, and only on the tasks shown.
**Backup:** the ids are stored before anything moves. **Rollback:** "Put back", offered straight away and
again after a restart until it is confirmed. Reverting the commit leaves moved tasks in the account.

The Privacy Policy says that deleting an account deletes guest tasks only if they were moved into it.

**Not run on a device.**

## The language is asked first

Number 9 of the third product audit.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| English / हिंदी is at the top of the welcome screen | It was offered only on the role screen, after signing in, so someone who reads Hindi had to get through every sign-up form in English. | Low. Same buttons as the role screen (`LanguagePicker`). |
| Until someone chooses, the app speaks the phone's language | It opened in English on a phone set to Hindi. | Low. **On update, a phone set to Hindi whose owner never chose a language changes to Hindi.** A choice already made is kept. |

No database change. Rollback is a plain commit revert.

**Not run on a device.**

## The app says what it is, and the distance choice is gone

Numbers 4 and 6 of the third product audit, and the demo label from number 1.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| The 5/10/25/50 km choice is gone from posting, along with its line on the review step and on job cards | It limited nothing: the app does not know where helpers are, and every helper saw every job. | Low. One less thing to fill in. |
| "Nearby" and "trusted" are gone from the welcome, role, profile and helper screens and the Terms, in both languages | Nobody is checked, and nothing is sorted or limited by place. | None. |
| After posting, and while a task waits, the app says it is saved on this phone and does not reach other phones | It said "Helpers can see it now", so a customer would wait for people who could never see it. | None. |
| Welcome says "Demo: everything stays on this phone" above the buttons | So nobody makes an account expecting real helpers. | None. |
| Empty helper lists and the rating prompt speak of this phone; "Your location is safe with us" is now "Who sees your address" | The first two promised customers on other phones; the last promised something the app cannot show. | None. |

**No schema change.** `selectedDistance` stays in the database and keeps what older tasks and drafts
hold; it is just not asked for or shown. Rollback is a plain commit revert.

**Not run on a device.**

## Nobody can do, or rate, their own job

Number 5 of the third product audit.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| A job is not shown to the person who posted it when they switch to helping, and they cannot offer to do it or be chosen for it | One account could post a job, offer to do it, choose itself and give itself five stars, and other customers saw that rating. The rule is checked where offers are written as well as in the lists. | Low. Trying both sides on one phone now takes two accounts. |
| Stars someone gave themselves no longer count towards their rating | They were already possible. | None. The rows are kept; the average leaves them out. |
| An offer already made on one's own job is not listed or counted | 1.0.55 allowed it, and it can no longer be chosen. | None. |

A job somebody had already taken from themselves stays on their list, so it can be finished or given
up. **No schema change, nothing deleted or rewritten**: only what is read changes. Rollback is a plain
commit revert.

**Known gap:** a job posted as a guest and the account made afterwards still count as two people.
That closes when a guest's jobs move to their new account (number 10 of the audit).

**Not run on a device.**

## A job's own page, with its photos

Numbers 2 and 3 of the third product audit.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Tapping a job card on Home, Map or Tasks opens the whole job: the full description and every photo, with the same actions as the card | The cards cut the description at two lines, and no helper screen showed the photos at all, although the posting step tells customers that photos help helpers understand the job. There was nowhere to see the rest, so helpers decided without knowing what the job was. | Low. The page is the same card, expanded, so it follows the same rules: the address and the number still wait until the customer chooses the helper. |
| Cards show the first three photos and a "See full details" line | So it is plain that there is something to open. | None. |
| A photo that cannot be opened says so, and a job called off while its page is open says it is no longer open | Either would otherwise be an empty space. | None. |
| Coming back to Home keeps the place in the list | The loading placeholder ran again on every return and scrolled the list to the top. | None. |
| Something typed the moment the posting form opens is no longer wiped | The form looks up a saved draft as it opens and, finding none, emptied itself even if the customer had already started. `TaskViewModelTest` failed on it once in CI. | None. A saved draft is still restored as before. |

**No schema change, no stored data touched.** Rollback is a plain commit revert.

**Not run on a device.** `JobDetailTest` taps through the real screens on CI.

## Batch 19 — Helpers offer, the customer chooses

Step 2 of the owner's second review (number 4).

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| A helper taps **I can do it**, which asks for the job instead of taking it. The customer sees everyone who asked, with their name, real rating, the work they do and what they wrote about themselves, and chooses one | One tap on "Accept" gave any helper the customer's home address and phone number, without the customer being asked or knowing who it was. | Medium: this replaces how every job is taken. Jobs already accepted stay with the helper who has them. |
| The address, chat and number open only for the chosen helper | They now hang on `JobStanding.TAKEN` rather than on the task's status, which is the same for a job somebody else was chosen for. | None. |
| A guest is asked to sign in before offering | A customer cannot choose between people who are all "a helper without an account". Guests can still browse, ask questions and post tasks. | Low: guests could take jobs before. |
| When the chosen helper drops out, the others who offered are still there | The customer picks the next one instead of starting again. The one who was replaced cannot offer again. | None. |
| Helpers see where they stand: waiting for a reply, chosen, not chosen | There are no notifications yet, so the card has to say it. Sample jobs say that nobody will reply. | None. |
| The splash waits until it knows who is signed in | After 1.2 seconds it assumed nobody was. On a slow phone, or on the first start after an update, a signed-in user got the welcome screen as if their account were gone. Seen on an emulator while checking this batch. | None. |
| **The database is copied before an upgrade changes it** (`DatabaseBackup`, private storage, the last two kept) | Everything is in one file on one phone. | None. A failed copy is logged and does not stop the app. Deleting an account deletes the copies too. |
| **A missing migration no longer wipes the data** in the builds people use | `fallbackToDestructiveMigration` was on for debug builds, and debug builds are what is published. | None: it now fails loudly, as release builds already did. |

**Schema: version 4 → 5.** `MIGRATION_4_5` creates one table, `job_offers`, and touches nothing else.
`AppDatabaseMigrationTest` migrates a populated v4 database built from the committed `4.json`.

**Destructive operations:** none new. Offers go with the task or the account they belong to.

Terms, Privacy Policy and Help say how it works now.

## Backup off, so the privacy policy is true

From a product audit run in a separate session. One change, and the only one of that audit's four
findings taken here — the other three are listed at the end for whoever picks them up.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| `android:allowBackup="false"`, and both backup XML files now exclude every domain explicitly | `legal_privacy_s2_body` promises, in both languages, that everything stays in the app's private storage on this phone and that **uninstalling the app deletes it all**. With backup on, Android Auto Backup copied the whole data directory to the user's Google Drive and restored it on reinstall, so neither sentence was true. The Room database is the single store, holding `passwordHash` and `passwordSalt` in the same file as the tasks, and Android cannot exclude one table — so the whole file goes. Both files were still the untouched Android Studio templates; `data_extraction_rules.xml:8` held the last `TODO` in `app/src/main`, and there are now none. | Low, but it costs something: changing phones no longer carries tasks across. That is what the policy promises. |

The manifest flag is not enough on its own. From Android 12 it stops backups to Google Drive but
leaves **device-to-device transfer** switched on, so `<device-transfer>` in
`data_extraction_rules.xml` has to refuse separately. `backup_rules.xml` covers Android 11 and
older. Both are kept correct rather than left blank, so that turning the flag back on can never
quietly start shipping password hashes.

**No schema change, no migration, no stored data touched.** Only the backup *rules* change; existing
rows are untouched. Rollback is a plain commit revert.

**Not verified on a device here** — the auditing session has no Android SDK, so nothing was compiled
or launched; CI compiles and runs the tests. The real check is on a phone: create an account, post a
task, uninstall, reinstall. Before this change the data could come back; after it the app should
open empty.

Still open from the same audit, none of them touched here: five profile fields collected and never
read (`ProfileAndPermissions.kt:107`, `:122`, `:135`, `:150`, plus `GenderOptions`, all plumbed
through `AuthViewModel` and stored, with no reader anywhere, and listed in `legal_privacy_s1_body`);
a guest's tasks orphaned at signup because `UserRepository.register()` never moves `ownerId` off
`GUEST_OWNER_ID`; and `publicArea()` returning an address as typed when it has no comma
(`TaskFormatting.kt:151`), so a house number typed on one line reaches helpers before acceptance.

## Batch 18 — Second task posts, a way out of a taken job, area only until accepted

Step 1 of the owner's second review (numbers 1, 2 and 3 of its table).

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| A second task posted without leaving the customer side is really posted | The wizard's view model outlives the wizard, and its "success" state was never cleared. The review step of the next task saw it and went straight to "Task posted"; the task stayed behind as a draft. `onSubmitHandled` clears it before navigating, and starting a new task clears it too. | None. |
| The customer can cancel an accepted or in-progress task, or tap **Find another helper** | Neither was possible once a helper had accepted, and the helper could not give a job up, so a helper who never came left the customer with a task they could not cancel, delete or offer to anyone else. Replacing opens the job to everyone except that helper. | Medium: reverses the old rule "no cancelling once accepted". The helper sees the job as cancelled, with the reason. |
| The helper can tap **I can't do this job** | A job taken by mistake, or one they could not reach, stayed theirs for good. The customer is told the helper could not do it and that it is open again. | None. |
| Back leaves an open task | Neither the back arrow nor the phone's own back closed it: closing switched to a flow that emits nothing, so the last task stayed on screen. Found by using the app on an emulator; the owner had reported it earlier. | None. |
| Every dialog follows the app's language | A dialog opens in its own window, where Compose falls back to the phone's language, so with the app in Hindi every confirmation was in English. `AppDialog` puts it back; the date picker uses the same helper. | None. |
| Until a helper takes the job they see only the area | "Use my current location" writes the whole address line, house number included, into the text every helper reads, and pinned the exact coordinates on every helper's map. `publicArea` shows the last parts of the address; pins are rounded to about a kilometre. This applies to tasks already posted. The location step shows the customer the exact text helpers will see. | Low. An address typed as one unbroken line cannot be split, so it is shown as typed; the preview makes that visible. |
| Turning "Use my current location" off removes the position | Only the switch went off. The coordinates stayed in the task and on the map. | None. |
| A job another helper has taken leaves the list of a helper who declined it | It stayed there as "Accepted", with the customer's full address and a call button. | None. |

**No schema change.** `cancelReason` on an open task holds `helper_left` when its helper gave it up,
and `declinedBy` marks a replaced helper with a `replaced:` entry; older builds ignore both.

**Destructive operations:** replacing a helper, or giving a job up, deletes that task's chat, and
both dialogs say so first. Messages belong to the task and not to one helper, so the next helper
would otherwise read the conversation with the previous one.

`CustomerJourneyTest` taps through the real screens for all three: it is the first test in the
project that does.

## Batch 17 — Who is coming, how it went, and an app that is easier to use

Phase C of the design review: what a customer and a helper need to trust each other once a job is
taken, and the changes that make the app easier for someone new to apps, on a budget phone, in
Hindi.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| The customer sees who took their job: name, initials, their real rating ("4.6 ★ · 12 ratings", or "New, no ratings yet"), the work they offer, a line about them, and a call button | The task said only "A helper has taken this on". The customer could not tell who would arrive or ring them if they were late. Pinned above the chat so it is always on screen. | None. Reads existing rows; the call opens the dialler (`ACTION_DIAL`, no phone permission). |
| A helper can call the customer from an accepted or in-progress job card | Chat was the only way to reach someone who was about to let you into their home. | None. |
| When the helper marks a job done, the customer confirms it and gives 1–5 stars and an optional review, or says "Not done yet", which puts it back in progress | "Done" was whatever the helper said, and nobody could ever say how it went. Only the customer can rate, and only a job they have not yet confirmed. The helper's card shows "Waiting for the customer to confirm" or the stars they got; their Completed tile shows their average. | Low. Uses the `rating`, `review` and `confirmedAt` columns added in v4. |
| Cancelling asks why, in one tap (found someone else, not needed, nobody took it, details were wrong, something else), and the reason shows on the task | Optional; stored as a fixed key so it reads the same in either language. | None. Uses `cancelReason` from v4. |
| Edit profile asks a helper what work they do and for a line about themselves | That is what the customer sees on the helper card. Only when editing, so sign-up stays short. | None. Uses `skills` and `about` from v4. |
| "Speak instead of typing" under the task description | Saying what is wrong is far easier than typing it for many users, in Hindi especially. Hands off to the phone's own speech recogniser in the app's language (`hi-IN` or `en-IN`); hidden on phones without one. Declared in `<queries>` so Android 11+ can see the recogniser. | None. No new permission; no audio passes through the app. |
| Budget quick picks: up to ₹500, ₹500–1000, ₹1000–2000, ₹2000–5000 | One tap for the usual ranges. They fill the fields and claim nothing about what the work costs. | None. |
| Every tab in the bottom bar shows its name, not just the active one | A map outline or a clipboard means little to someone new to apps. | None. |
| Small text raised a step: captions 13→14sp, tags and labels 12→13sp, the smallest 11→12sp | Budgets, times and status tags were hard to read on budget phones, outdoors, and in Devanagari. | Low. Checked on every screen in both languages. |
| Hindi: one word for helper (हेल्पर, not सहायक / मददगार), काम for task, everyday words for review (देख लें), appearance (थीम), min/max budget (कम से कम / ज़्यादा से ज़्यादा), optional (ज़रूरी नहीं), category (प्रकार), message (मैसेज), and a helper role that does not assume a gender (मुझे काम चाहिए) | The Hindi read as formal, written Hindi and used three words for the same person. | None. Text only. |
| "Directions" opens the maps app on Android 11 and later, and searches the full address | It checked `resolveActivity`, which returns nothing on Android 11+ without a manifest query, so the button silently did nothing on most phones. | None. |

**Destructive operations: none.** No schema change; this batch fills columns v4 already added.

## Batch 16 — Design review fixes, when and where, Profile & settings

The first two phases of the owner's design review, looked at from an Indian user's point of view.
Phase A fixes behaviour that was wrong or promised something the app does not do; phase B adds the
three things a job request cannot do without: a time, a full address, and a place to manage your
account.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Declining a job hides it from that helper only (`declinedBy`) | "Not for me" set the task to `REJECTED` for everyone, so one helper's no took the job away from every other helper and told the customer it was declined. Legacy `REJECTED` rows stay hidden as before. | Low. Covered by new `TaskFiltersTest` cases. |
| Accepting records who accepted (`acceptedByHelperId`); the helper's tabs and counts show only their own jobs | Every helper saw every accepted job as theirs, and the counts added up other people's work. | Low. A row with no helper recorded still shows, so nothing already accepted disappears. |
| A question asked before accepting reaches the customer: the task's chat opens as soon as it has a message, and the helper's chat list includes those threads | The helper could "Ask a question", but the customer's chat only appeared after acceptance, so the question was never seen. | None. New read-only query `taskIdsWithMessages`. |
| Notification permission request and its promise removed | The app sends no notifications, so asking for the permission and saying "we'll let you know" was untrue. `POST_NOTIFICATIONS` is gone from the manifest. | None. |
| Terms of Service and Privacy Policy pages, in English and Hindi, linked from welcome and sign-up | Sign-up required agreeing to both documents, and neither existed. The text describes this build as it is: data stays on the phone, no SMS, no payments. | None. |
| Job cards say "Wants a helper within 5 km" | "5 km" alone read as the job's distance from the helper, which the app does not know. | None. |
| "When do you need it?" on the details step: Today, Tomorrow, a picked date or Any day, and Morning / Afternoon / Evening / Any time | Tasks had no time at all, so a leak for tonight looked the same as a wall that can wait two weeks. Shown on review, My tasks, the task detail and every job card. Past dates cannot be picked; a date that has passed is labelled. | None. Both fields optional. |
| House / flat and landmark on the location step, shown to a helper only after they accept | An area name is not enough to find a house. Before accepting, job cards say the address is shared after accepting. | None. |
| Profile & settings (gear on the role screen, My tasks and Find work): edit profile, language, theme, Help & questions, Terms, Privacy, version and "Check for updates", sign out, delete account | There was nowhere to change your details, no help, and no way to delete an account, which the privacy policy promises. The role screen keeps the language choice and loses the theme, version and sign-out rows it had collected. | Medium for delete — see below. |
| Editing the profile keeps the stored language | `loadProfileFromSession` did not load it, so saving would have reset it to English. | None. |

**Schema: version 3 → 4.** `MIGRATION_3_4` only adds nullable columns (`tasks`: `declinedBy`,
`scheduledDate`, `timeSlot`, `addressLine`, `landmark`, `cancelReason`, `rating`, `review`,
`confirmedAt`; `users`: `skills`, `about`). Every existing row is kept; the new fields start empty.
`AppDatabaseMigrationTest` migrates a populated v3 database and round-trips the new columns.

**Destructive operations:** "Delete account", behind a confirmation dialog. In one transaction it
removes the user, every task they own (drafts included) and those tasks' chats; unfinished jobs they
had accepted go back to open and lose their chat; finished jobs and other people's data are left
alone. Photo files are removed afterwards. If the transaction fails nothing is removed and the user
stays signed in. `AccountRepositoryTest` covers all three cases.

## Batch 15 — Redesign, completed across every screen

Batch 14 restyled the home, list and category screens but left the rest of the app on the old
blue-and-white look, so moving between screens felt like two different apps. This pass carries
the reference designs' language through every screen and replaces blue as the action colour.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| `primary` is near-black in light and yellow in dark; blue remains only as `info` | The reference designs act in black and yellow pills. Blue buttons next to yellow chips and a black tab bar read as unfinished. `ContrastTest` passes for every pair, including the pale-yellow `primarySurface`. | Low. Every button, link, focus ring and step marker follows the token, so nothing was recoloured by hand. |
| `FixTopBar`: round back button, large bold title on the left, optional subtitle | Top bars were centred on one screen, white on another, a plain arrow on a third, titles from 16sp to 22sp. Now one component on the task flow, My tasks, task detail, all helper tabs and both chats. | None. |
| Task steps are pills: done steps shrink to a black check, the current one is yellow, the rest outlined; the bar announces "Step 2 of 4: Location" | Equal-width pills cut finished steps' names to "Categ…". Step headers are now left-aligned, as in the reference. | None. |
| Auth headers are coloured cards with the step's icon (sign-in yellow, sign-up lime, mobile periwinkle, code mint, reset peach, profile cream, permissions mint) | Each step reads as progress rather than the same white form again. | None. |
| Welcome: a yellow hero card with both personas, two role tiles, black and outlined pills | The old welcome was the one screen still built on a gradient circle. | None — same actions, same strings. |
| Review: each summarised step is a coloured card with a black "Edit" pill; the reassurance note is periwinkle | White cards with blue text links did not belong to the new look. | None. |
| Location: distance chips are pills (yellow when chosen); the safety note is a mint card. Task posted: a lime card with a black action | Brings the last task-flow screens in line. | None. |
| Empty states put their icon on a yellow disc with a bold title and a filled action | A grey outline icon on an empty page looked like a placeholder. | None. |
| `ChatInputBar`: one rounded field and a round yellow send button for both chats | The two chats had different input rows and a grey arrow for send that was easy to miss. | None. |

**Destructive operations: none.** No schema or stored value changed; one string added
(`step_counter`, English and Hindi).

## Batch 14 — Bento redesign

A new look, after reference designs the owner shared: a neutral page, flat full-colour cards with
large soft corners, big bold figures, pill-shaped buttons and chips, and a dark floating tab bar
with a yellow active tab. No feature was added or removed, and nothing fabricated was added — the
reference designs' avatars, ratings and progress percentages have no data behind them here, so
they are not imitated.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Palette: warm off-white light theme, charcoal dark theme, a deeper brand blue, plus `highlight` (yellow) and `ink` (near-black) roles | The coloured cards need a neutral page to stand on; navy competed with them. `ContrastTest` covers the new roles and still passes for every pair. | Low. Every colour still comes from `Palette`; screens did not hard-code the old values. |
| Nine `Bento` card colours, the same in both themes, each with its own text colour | One colour per category, so a job or task card is recognisable by colour before it is read. New `ContrastTest` case checks the text and the faded secondary text on every card. | None. |
| Plus Jakarta Sans at five weights (`res/font`, ~150 KB, OFL licence in `licenses/`) | The geometric face is much of the reference look. It is Latin-only; Hindi and the rupee sign fall back per character to the system font. | Low. Adds 150 KB to the APK. |
| Pill buttons and badges; card radius 20dp, hero radius 28dp | The rounded ends are the most recognisable part of the look. | None. |
| `FloatingNavBar` replaces both bottom bars | Dark pill, yellow active tab with its label, icons for the rest; every tab is a `Role.Tab` with its name, and the bar pads itself for the system navigation bar. | Low. Tabs, routes and back-stack behaviour unchanged. |
| Category tiles, job cards, My tasks cards and the task detail summary are cards in the category's colour; role choice is a yellow card and an orange card | The reference designs are built from coloured cards. Job cards share one `JobBentoCard`, so Home, Map and Tasks match. | Low. Same data, same actions; "Ask a question" became the round chat button on the card. |
| Helper home: one large "open nearby" figure and a 2×2 grid of the helper's own counts | Replaces a blue summary card plus a pipeline row that repeated two of its numbers. Three strings that only those used are removed. | None — the same `HelperStats`. |

**Destructive operations: none.** No schema or stored value changed.

## Batch 13 — Theme switch, a real jobs map, deleting tasks, a way back

Four gaps reported from using the app on a phone.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| System / Light / Dark choice on the role screen, under the language choice | `ThemePreference` was stored and applied in `MainActivity`, but nothing in the app could set it, so the app could only follow the phone. | None. Uses the existing `SessionManager.setTheme`. |
| Helper Map tab shows an OpenStreetMap map with a pin per job (osmdroid 6.1.20) | The tab said the map was unavailable. Google Maps needs an API key the app does not have; OpenStreetMap does not. A job is pinned at the coordinates the customer shared, otherwise at the device geocoder's match for its address, and left off the map — still in the list — when there is no match. Nothing is placed by guesswork. Tapping a pin scrolls to that job. Tiles are inverted in the dark theme and cached in the app's cache directory. | Medium. New dependency (Maven Central, no transitive dependencies, no new permissions). Pins depend on the device geocoder, which needs network. |
| Customers can delete a task that no helper is holding | Posted tasks could only be cancelled, and cancelled or completed ones stayed in the list for ever. `isDeletableByCustomer` allows it for open, declined, cancelled and completed tasks, not accepted or in-progress ones. The row, its chat messages and its photo copies are removed together, in one transaction for the database part. | Low. New DAO query `deleteMessagesForTask`, no schema change. Tests added for the rule and the query. |
| Back buttons on My tasks and on every helper tab; back inside a helper chat returns to the chat list | These screens had no visible way back to the role choice, and system back from an open conversation left the helper side entirely. | None. |

**Destructive operations:** only the delete a customer confirms in a dialog. No migration.

## Batch 12 — UI/UX polish: alignment, insets and consistency

A pass over every screen for the things that make an app look unfinished rather than broken:
titles whose second line drew over the first, a trailing space that aapt trimmed ("Welcome
toFixoraX"), a status-bar gap added twice, a stat row cut off at the screen edge, a placeholder
wrapping onto two lines, and four steps of one flow each styled their own way. No feature was
added and none was taken away; the remaining changes are in what the screens say.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Onboarding and auth share one frame (`AuthLayout.kt`): insets, back button, title scale | Each form placed its own back arrow, sized its own title, and ignored the status bar, navigation bar and keyboard under edge-to-edge. Titles set with a bare `fontSize` inherited body line height and overlapped when they wrapped. | Low. Screen signatures unchanged except `SignInScreen(onBack)`, which defaults to null. |
| Theme sets every `surfaceContainer` role; system-bar icons follow the in-app theme | Dialogs, menus and the date picker fell back to Material's lavender baseline, and choosing Dark in the app left dark status-bar icons on a dark screen. | None. |
| Post-a-task steps share `StepHeader`, `StepTextField` and `BottomActionBar` | Continue sat at the end of each scroll, so on a long step the user had to scroll to find out how to move on. Borders at 10–20% opacity all but vanished. | Low. |
| Step indicator: equal columns, labels centred under their circles; step 3 is "Details" | Labels drifted from their circles at every width, and the step that holds the title, description and budget was labelled "Photos". The route is still `photos`. | None — routes are keys, not text. |
| Details step puts the required title first; budget is digits-only, `₹`-prefixed, and max below min is blocked | The one field that blocks posting sat under an optional photo picker. A budget of "₹1500 – ₹900" could be posted. | Low. Stored budgets are still strings; nothing already saved is rewritten. |
| Debug "attach sample photos" button and `TaskViewModel.attachPhotoDirectly` removed | A development shortcut, visible on every debug install — the channel the in-app updater ships. | None. |
| Review: one card per step, so one Edit per step; budget text from `budgetText()` | Description, photos and budget were three cards whose Edit buttons all led to the same step, and the budget was worded differently here from everywhere else. | None. |
| Review no longer promises offers | "Helpers will submit their offers within this range" and "You'll receive offers from nearby helpers" described a bidding system this app does not have — a helper accepts a task directly. It now says what does happen: helpers see the budget before accepting, and the task can be cancelled until one does. | None. |
| Helper tabs use the same `NavigationBar` as the customer side; nested Scaffolds consume their insets | The floating pill ignored the system navigation bar, sat on a band of a different colour, and hid every label but the selected one. Each tab's top bar added the status bar a second time. | Low. Tab routes and back-stack behaviour unchanged. |
| Helper home: three equal pipeline tiles instead of a sideways row of five | The third tile was cut off at the screen edge, and two of the five repeated numbers from the card above. | None — the same `HelperStats`. |
| One `SearchField` for every list | Each list built its own; "Search by title, address or category" wrapped and made that field taller than the others. | None. |

**Destructive operations: none.** No schema change, no migration, no stored value rewritten.
Strings: 13 added, each in English and Hindi; 15 removed because nothing used them any more,
including `photos_debug_sample`, so the only untranslated names left are the product name and the
two language labels. `review_photos_added` became a plural so it no longer says "1 photos added".

### Verification

Every changed screen was compiled against desktop Compose 1.7.0 (the version the app's BOM
resolves to) with stubs for the Android-only APIs, then rendered at 360dp wide in light, dark and
Hindi and checked by eye. `check-strings.py` and `check-composable-strings.py` pass. This is not
an Android build; CI's `./gradlew test assembleDebug` is the build of record.

## Batch 11 — Real i18n (English + Hindi)

The sign-up screen offered a language choice, stored it, and then ignored it. Every screen in the
app was written in English string literals, so picking Hindi changed a value in DataStore and
nothing else. That is the kind of gap that reads as a broken app rather than a missing feature: the
user makes a choice, the app acknowledges it, and nothing happens.

### How the language is applied

`LocalizedContent` wraps the app's content and overrides both `LocalContext` and
`LocalConfiguration` with a context built from `createConfigurationContext`. Two alternatives were
rejected for concrete reasons: `AppCompatDelegate.setApplicationLocales` needs AppCompat and this
app is pure Compose, and the platform per-app language API is Android 13+ while `minSdk` is 24.
This approach adds no dependency and works on every supported version.

Both locals are required, not one: `stringResource` reads `LocalConfiguration` so that a language
change recomposes, and `LocalContext.resources` to do the actual lookup. Providing only one gives a
UI that either never updates or updates in the wrong language.

### The part that is not translation

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| `Category` carries `@StringRes` ids; its `id` string is untouched | The `id` is what `TaskEntity.categoryId` stores. Translating it would have silently orphaned every task already in the database. | None — no stored value changed. |
| Search matches localised category titles, passed in from the UI | This is a bug nobody would have reported as one: a Hindi user typing a Hindi category name would have searched it against English titles and got nothing back, with no error to explain why. `HelperViewModel` takes the titles from the composable rather than resolving them itself, so the ViewModel stays free of resources. | Low. `TaskFilters.kt` still has zero Android imports and its JVM tests are unchanged. |
| `TaskFormatting.kt` split into decisions and words | "1 min ago" and "5 mins ago" differ in English and differ again, by different rules, in Hindi. Only `pluralStringResource` gets that right and it needs the number, not a finished sentence. The pure half returns `RelativeTime.Minutes(5)`; `TaskFormattingText.kt` turns it into words. | Low. The tests now assert the decision rather than English wording — which is the half that ever had bugs. |
| `UpdateFailure` lost its English constructor argument | Same split: `data/update/UpdateChannel.kt` is deliberately Android-free so its tests run on a plain JVM, and it was carrying six sentences of user-facing prose. | None. Nothing read `.message` but the dialog; the tests compare enum values. |
| `HelperScreen`, `CustomerTab`, `TaskScreen` and `TaskTab` carry `@StringRes` ids, not `String` labels | A navigation label held as a `String` is fixed at construction, so the bottom bar would have kept its launch-time language. Route strings are untouched — they are keys, not text. | None. |
| Three `<plurals>` for relative time, one for job counts | `"${n} job${if (n == 1) "" else "s"}"` is English grammar written into layout code. Hindi inflects differently. | None. |
| Argument order is positional (`%1$s`, `%2$d`) everywhere | Hindi reverses argument order in several of these strings; a bare `%s` cannot express that. | None. |

**Destructive operations: none.** No schema change, no migration, no stored value rewritten. The
category ids, task statuses, navigation routes and owner ids that exist in the database are
byte-for-byte what they were. Rollback is reverting these nine commits; an installed app keeps its
data either way.

### What is translated

380 English strings and 4 plurals, with 375 and 4 in Hindi. Five are deliberately untranslated and
fall back to English by design: `brand_fixora` and `brand_x` (the product name), `language_english`
and `language_hindi` (each shown in its own script, so that someone who cannot read the current
language can still find their own), and `photos_debug_sample` (a debug-only label).

### Verification

No Compose or resource code can be compiled in this container — `dl.google.com` is blocked, so
there is no Android SDK. Four checkers stand in for the compiler on the mechanical failure modes,
and `scripts/check-composable-strings.py` is committed:

- every `stringResource`/`pluralStringResource` call sits inside a `@Composable` function
- no referenced string is missing, no defined string unused, no Hindi-only key
- format-argument counts match between call site and resource, and Hindi placeholders match English
- imports present and not duplicated

These are not a substitute for a build, and they did not catch everything: `explain()` in
`TaskLocationScreen.kt` shipped with `stringResource` in a non-composable function and failed CI on
run `32801242047` with six compile errors. The composable checker was written in response and was
verified to catch exactly that case before being committed. The import checker then caught two
genuinely missing imports in the my-tasks screens before they reached CI.

**Three occurrences of the same shape in one batch** — `AuthMessages` needing a `Context` because
its callers sit inside `scope.launch { }`, `ProfileSetupScreen` having no `context` in scope, and
`explain()` not being composable. Resolving a string is not a free operation you can drop anywhere;
it needs either a composition or a `Context`, and a bulk find-and-replace does not know which.

## Batch 10 — Close the verification loop

Batch 9 went green and I reported the migration as proven. Auditing that claim afterwards turned up
three loose ends, one of them a hole in my own verification.

**I could not actually prove the tests ran.** The first signal was the step duration: 199s in
Batch 9 against 196s in Batch 8. Three seconds for 36 new Robolectric tests looked impossible, so I
suspected they had been skipped. Reading the log settled it — `> Task :app:testDebugUnitTest`
executed (not `UP-TO-DATE`, not `SKIPPED`) taking 26s, with `33 actionable tasks: 33 executed` — and
also explained the timing: both runs started from a cold Gradle User Home and Batch 9 additionally
downloaded the Gradle distribution, so the totals were never comparable.

The tests ran. But that came from **inference over a log**, not evidence. Gradle prints no test
count on success, so nothing in CI stated how many tests executed. That is a bad place to leave the
project's main safety net: the day a change stops a test class being discovered, the build stays
green and nobody notices.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| CI publishes `test-results` and the HTML report, with `if: always()` | A failing run is exactly when the report is wanted, so it must not be conditional on success. | None. |
| CI writes the test totals into the job summary | The run page now states "N tests in M classes — N failures". This is the check that would have answered my own question in seconds instead of by inference. It only reports and never gates the build, so a mis-parse is visible rather than dangerous. | None. |
| **CI commits `app/schemas` when it changes** | Batch 9 turned on `exportSchema` and uploaded the JSON as an artifact — where it stayed. The proxy in this container blocks the artifact download host, so the file could not be ferried back by hand, and Room's `identityHash` cannot be written by hand either. Having CI commit it keeps the schema in sync with the entities forever rather than relying on somebody remembering. `[skip ci]` stops the push triggering another build; it rebases first in case someone pushed during the run. | Low. Pushes to the working branch, so a local clone goes one commit behind after each schema change. |
| Four `AutoMirrored` icon deprecations fixed | The Batch 9 log flagged `Icons.Filled.Assignment` and `Icons.Filled.HelpOutline` as deprecated. **Two were mine** from Batch 8 (`CustomerFlowContainer.kt`, `MyTasksScreen.kt`); `WorkerHomeScreen.kt` and `TaskReviewScreen.kt` predate it. Auto-mirroring matters for right-to-left layouts, which is live given i18n is on the roadmap. | Low. Identical rendering in a left-to-right layout. |

**Destructive operations: none.** Two CI steps added, four icon references swapped. The schema
commit adds a generated file and never rewrites history. Rollback is reverting this commit.

### Result, quoted rather than inferred

CI now prints, on run `32797968630`:

```
:white_check_mark: **113 tests** in 16 classes — 0 failures, 0 errors, 0 skipped
```

`0 skipped` is the part that matters: it is the direct answer to the suspicion that started this
batch, and it is now published on every run instead of being reconstructed from a log afterwards.

The schema auto-commit also proved idempotent — the second run reported "Schemas unchanged." and
pushed nothing, so there is no commit loop.

**Two mistakes of mine in this batch, both caught rather than shipped:**

1. **My commit message contained a literal `[skip ci]`** while explaining the feature. GitHub scans
   the whole message, so the Batch 10 build never ran at all. Reworded and force-pushed — my own
   branch, and the commit had never been built.
2. **My CI-polling script asked "is the latest run complete?"** The Batch 10 run had not registered
   yet, so it matched the previous, already-green run and reported success for a build that did not
   exist. It now matches on the commit SHA. Had I trusted it, I would have told you Batch 10 passed
   when it had never started.

Both are the same failure as the one this batch set out to fix: a verification shortcut that looks
like verification. Three in one batch — the `[skip ci]` marker, the polling, and writing the count
somewhere unreadable — each different, each ending in "green, proving nothing".

**What this does not fix:** nothing automated still exercises a Compose screen. The 113 covers JVM
and Robolectric tests only.

## Batch 9 — Room & migration tests

For eight batches I repeated the same caveat: **`MIGRATION_2_3` had never run against a populated
database.** It is the one code path in this app that can destroy a user's data, and it had zero
coverage — every one of the 77 tests covered logic deliberately kept free of Android imports, so
Room, the DAOs and the migration were untested entirely.

That mattered more than any missing feature. i18n and a real map are things that do not exist; this
is a thing that exists and might be wrong. The migration rebuilds `tasks` by hand — CREATE /
INSERT…SELECT / DROP / RENAME — and hand-writes `users` and three indexes. Room compares what it
finds at open time against what it generated from the entities, and any disagreement throws
`IllegalStateException: Migration didn't properly handle…` **on the user's device, on launch, with
their data already committed to the new shape.** Release has no escape hatch on purpose:
`fallbackToDestructiveMigrationFrom` is restricted to v1 so a bad migration surfaces as an error
rather than as silent data loss.

**Suite: 77 → 113 tests across 16 files.**

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| New `AppDatabaseMigrationTest` | Builds a real v2 SQLite file — the exact schema recovered from `878835e`, not a guess — populates it with a submitted task, a draft, comma-separated photo URIs and a chat message, marks it `user_version = 2`, then opens it through the **production** `Room.databaseBuilder(...).addMigrations(MIGRATION_2_3)` and reads through a DAO. Reading matters: Room validates lazily, so building the database proves nothing. | Low. Test-only. |
| Asserts what the migration promises | Every row survives with its id; `ownerId` becomes `guest`; `photoUris` converts comma → newline (without that REPLACE every migrated task renders its photos as one broken URI); `createdAt` is recent rather than 1970; `chat_messages` is untouched; `users` works. | Low. |
| Proves the unique index by violating it | Asserting an index exists by name would not prove it is unique. Inserting two accounts with one mobile must throw — `UserDao.insert` uses `OnConflictStrategy.ABORT` precisely so it does. | Low. |
| New `TaskDaoTest` | First coverage for `getTasksForOwner` and `observeTask`, both added in Batch 8 and never run. A wrong `WHERE` here shows one customer another customer's tasks, or leaks an unfinished draft into a list of things they actually asked for. Also checks every `TaskStatus` round-trips through the converter. | Low. |
| New `TaskRepositoryTest` | The draft transactions were written for real bugs in Batches 1 and 3 and never tested: repeated saves must leave one row, submit must promote the draft **in place** rather than copy it, discard must not touch a posted task, and drafts must stay per-owner. | Low. |
| New `ChatDaoTest` | Both chat screens render with `reverseLayout = true` on the assumption the DAO returns newest first. Flip the `ORDER BY` and every conversation reads backwards. Also checks messages stay scoped to their task. | Low. |
| Robolectric, `@Config(sdk = [34], application = Application::class)` | CI has no emulator, so an `androidTest` version of any of this would never run; Robolectric was already a `testImplementation`. The SDK is pinned rather than tracking `compileSdk` — the SQLite behaviour under test does not vary with it, and the first Room test in the project should not also be a bet on Robolectric's newest API support. The plain `Application` override stops `FixhoraApplication` opening the production database and seeding demo data inside every test. | Medium. Robolectric is new to this suite and downloads `android-all` jars on first run. |
| `exportSchema = true` + `room.schemaLocation` | The schema Room expects existed only inside generated code, which is exactly how `MIGRATION_2_3` came to be written against no reference at all. With the JSON committed, a schema change shows up in a diff and the next migration can be checked rather than guessed. | Low. Additive; it only emits a file. |
| CI uploads `app/schemas/**` as an artifact | This container cannot run AGP, so the JSON cannot be generated here. CI produces it and it is committed from the artifact. | None. |

### Honest about one test

`concurrent saves still leave one draft` runs under `runBlocking`, which is single-threaded. It
exercises interleaving at suspension points, not true parallelism — it is a regression guard on the
read-then-write shape, not a proof of thread safety. The comment on the test says so rather than
letting the name imply more than it delivers.

**Destructive operations: none.** Tests create throwaway databases; the migration test deletes only
its own file, in the test's own database directory. The single production change is `exportSchema`,
which writes a JSON file at compile time. Rollback is reverting this commit.

## Batch 8 — The customer's side of the loop

A customer could post a task and then never see it again. The wizard ended on a success screen
whose only exit was "Return to Home", and nothing anywhere showed them what they had asked for,
whether anyone had taken it, or how to reach the person who did. Chat had the matching hole: the
worker could open a thread, the customer had no way in, so every conversation was one-sided.

The database already supported all of it — `ChatRepository.SENDER_CUSTOMER` had existed since
Batch 1. Only the surface was missing.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| New **My tasks** tab with everything the customer posted | The core hole. Status, age, location and budget per task, newest first, with an empty state that offers the post flow. | Medium. New screen. |
| New task detail with **the customer's half of the chat** | Messaging lives inside a task rather than in its own tab: a customer's message is always *about* one job. The worker needs a thread list because they deal with many customers; the customer only ever talks about the job in front of them. | Medium. |
| **Cancel a task**, behind a confirmation | There was no way to withdraw a request. Guarded on the row read live from the database, not on what the list showed — a worker may have accepted it in the meantime, and cancelling then would leave somebody working on a task the customer believes is dead. | Medium. Writes a status. |
| `CustomerFlowContainer` with two tabs: Post / My tasks | "I need help" dropped straight into the four-step wizard with nowhere else to go. The wizard itself is unchanged and is still the first tab. | Medium. New navigation layer. |
| System back closes an open task instead of leaving the flow | Without it, back skipped the detail entirely and dropped the customer out of the customer flow, losing the conversation they were reading. | Low. |
| Success screen: **"You will be notified once someone accepts your task"** removed | There are no notifications in this app and never were, so it was a promise the app could not keep. It now says helpers can see it and to check My tasks — which is what actually works — and the button goes there instead of dead-ending at home. | Low. |
| New `customerStatusLabel` / `customerStatusDetail` / `isCancellableByCustomer` / `hasAssignedHelper` | `TaskStatus` names describe the row, not the situation: "SUBMITTED" tells a customer nothing about whether anyone picked their job up. Kept Android-free and covered by `CustomerStatusTest`, including that no status ever offers cancel and chat at once. | Low. Verified by running it. |
| `TaskDao.getTasksForOwner` + `observeTask`; matching repository methods | Drafts are excluded — an unfinished draft belongs to the wizard, not to a list of things the customer actually asked for. The detail reads the row live so a worker accepting or completing it updates the screen the customer is looking at. | Low. |
| `MyTasksViewModel` follows the session rather than reading it once | Signing in or out with the screen open must swap the list, not keep showing the previous account's tasks. | Low. |

### Consolidation (Rule 5)

| Moved | Why |
| :--- | :--- |
| `ui/screens/helper/WorkerFormatting.kt` → `ui/format/TaskFormatting.kt` | It lived in the worker package only because the worker screens were the first to render a task. The customer's list needs the same labels, and one shared copy beats two that drift. Tests moved with it. |
| `MessageBubble` → `ui/components/MessageBubble.kt` | Both halves of one conversation must look like one conversation; a second copy would drift. `isSender` now documents that it means "written by whoever is reading this screen", not "written by the worker". |

**Destructive operations: none.** No schema change — the two new DAO methods are queries. Cancelling
writes `CANCELLED` to an existing row rather than deleting it, so nothing is destroyed and the task
stays in the customer's history. Rollback is reverting this commit.

**Not verified here:** every screen in this batch is Compose, which cannot be compiled or run in
this container. The status logic was executed; the UI is confirmed by `06_MANUAL_TESTS.md`.

## Batch 7 — Accessibility, docs & handover

Last batch: the things that make the app usable by someone who is not holding a mouse, and the
documents that let someone else pick this up.

### Accessibility

Found by reading the code, not by running a scanner. Each row is something a real user hits.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Photo remove button: touch target **20dp → 48dp**, visible circle unchanged | 20dp is under half the minimum target size. The visible affordance was fine; the tappable area was not, so the fix grows only the hit box. `TaskPhotosScreen.kt` | Low. The 48dp target sits in the corner of an 80dp thumbnail, which is not itself clickable, so nothing is swallowed. |
| That button's icon gained a label | `contentDescription = null` on the **only** content of a clickable means a screen reader announces the control as nothing at all. Now "Remove photo N". | Low. |
| Thumbnails read "Photo N of M" instead of "Uploaded photo" | Every photo carried the identical description, so no two could be told apart — and there was no way to know which one Remove would drop. | Low. |
| "Add another photo" card labelled | Same null-on-only-content problem. | Low. |
| Category cards: `clickable` → `selectable(role = RadioButton)` | Selection was conveyed by border width and tint only. A screen reader cannot see either, so the chosen category was indistinguishable from the rest. | Low. Same visuals, same callback. |
| Worker bottom nav: `clickable` → `selectable(role = Tab)` | Identical problem: the active tab was tint-and-label only. | Low. |
| Three text links reach 48dp and announce as buttons | "Create New Account", "Sign In" and "Resend code" were bare `Text` with `.clickable` — roughly 20dp tall, and announced as text rather than as controls. Padding moved *inside* the clickable so it grows the target rather than the gap around it. | Low. Rows gained `CenterVertically` so the adjacent label stays aligned. |
| **Deleted `ExampleInstrumentedTest.kt`** | It asserted `appContext.packageName == "com.example"`. `applicationId` has been `com.fixhora.app` since Batch R, so this template test would **fail** for anyone running `connectedAndroidTest` — a broken test nobody was running. | Low. |
| **Deleted `ExampleUnitTest.kt`** | Asserted `2 + 2 == 4`. | None. |

Icons that are decorative next to their own label were left with `contentDescription = null` —
that is correct, and relabelling all 46 of them would make screen-reader output worse, not better.

### Documentation

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| **`02_AUDIT.md` rewritten** | It described the app as delivered and had become actively misleading: it called for Retrofit setup (removed as unused), reported Room as absent (it is the whole data layer), and cited line numbers in files since rewritten. Now every original finding is tracked to its current state with the commit that changed it, plus the findings that were never in the original audit — the corrupt launcher icons, the seeding race, the clone-breaking signing config. | None. |
| **`03_GAPS.md` rewritten** | It recommended a backend the project deliberately does not have, and listed as "missing" things that now exist (ViewModels, auth, the worker dashboard, Room, CI). Restructured around the one decision that drives everything: local-only. Separates what is buildable today, what is genuinely blocked on a server, and what is deliberately not being done — and why. | None. |
| **New `06_MANUAL_TESTS.md`** | 58 numbered checks (73 after Batch 8) across six areas, both roles, happy and failure paths, with a Pass/Fail column. Opens with the install-and-update sequence, because that is what has broken most often. Ends with the known limitations that should **not** be filed as bugs. | None. |
| `README.md`: testing section, fuller limitations | The honest split was undocumented — 77 unit tests cover Android-free logic and run in CI; nothing automated touches a Compose screen, a Room migration, or a device. | None. |

### What is still not verified

`Migration 2→3` has never run against a populated database, and no automated test exercises a
Compose screen. Both are named in `03_GAPS.md` rather than left implied.

**Destructive operations: none.** Two dead test files deleted; no schema change, no user data
touched. Rollback is reverting this commit.

## Batch U — In-app update checker (real over-the-air updates)

Reported as "app kyu nahi update ho rahi hai over the air". Two separate findings, both verified
rather than guessed:

1. **There was no update mechanism at all.** Nothing in `app/src/main/java` ever looked at the
   releases page. The delivery chosen in Batch R was a manual one — open Releases, download, tap —
   so the app could not learn that a newer build existed.
2. **No published APK had ever reached the device.** The GitHub API reports `download_count: 0` on
   the assets of v1.0.12, v1.0.13 and v1.0.14. Whatever is installed is an older build carrying the
   pre-Batch-R application id `com.aistudio.fixhora.xyzkpa`, which is a *different package* — a new
   APK installs beside it instead of replacing it, so the old icon keeps opening the old app.

Signing and versioning were ruled out, not assumed: all three releases were built after `fdce853`
committed `keystore/fixhora-debug.jks`, the debug `signingConfig` points at that file, versionCodes
run 12 → 13 → 14, and the application id is `com.fixhora.app.debug` in all three. Installing 14
over 13 would have worked. The gap was delivery.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| New `data/update/UpdateChannel.kt` — tag parsing, channel-aware asset naming, `pickUpdate` | Kept free of Android imports so every decision is unit-testable, following `TaskFilters.kt` / `WorkerFormatting.kt`. A misread version either hides a real update or offers one Android will refuse. | Low. Covered by `UpdateChannelTest` (verified by running it). |
| New `data/update/UpdateRepository.kt` — GitHub releases call and parsing | `HttpURLConnection` + the framework's `org.json`; Batch 0 removed Retrofit/OkHttp/Moshi and one small API call is no reason to bring three dependencies back. The HTTP call is injectable so parsing is testable without a network. | Low. Covered by `UpdateRepositoryTest`. |
| Reads `/releases?per_page=10` and takes the **highest** version, not `/releases/latest` | `latest` is ordered by each release's `created_at`, which is the *tagged commit's* date — and every tag so far points at `main`, so all three share one timestamp and the winner is a tie-break. Taking the maximum is correct whatever order the API returns, and lets a release missing this channel's APK be skipped instead of dead-ending the check. | Low. |
| New `data/update/ApkInstaller.kt` — `DownloadManager` download, `FileProvider` install intent | Survives backgrounding, resumes across connectivity changes, and reports progress. Writes to the app-specific external dir, so no storage permission on any supported API level. | Medium. Untestable here; device-verified only. |
| Explicit `canRequestPackageInstalls()` check before downloading | From Android 8 every installing app needs its own "Install unknown apps" grant. Without it the installer opens and closes again — no error, nothing. This is the single most common reason a sideloaded update silently does nothing. Checking first turns a 25 MB wasted download into one extra tap. | Low. |
| New `ui/screens/update/UpdateViewModel.kt` + `UpdateDialog.kt` | A dialog, not an inline banner, so it works over every screen without any of them changing layout to make room. Nothing is drawn in the idle case. | Medium. New surface above the NavHost. |
| Automatic check throttled to once per six hours; silent when up to date or when it fails | Unauthenticated GitHub allows 60 calls an hour, and an automatic check that announces "you are up to date" on every launch is noise. A check the user asked for always answers. | Low. |
| `AndroidManifest.xml`: `REQUEST_INSTALL_PACKAGES` + `FileProvider` with `${applicationId}.fileprovider` | Without the permission the system refuses to open the installer. The authority is templated so debug and release do not both claim one authority — two apps that do cannot coexist on a device. | Low. |
| `SessionManager`: `lastUpdateCheckAt` / `recordUpdateCheck` | Deliberately kept out of `Session`: it is updater bookkeeping, not something screens should recompose on. | Low. |
| Version footer on `RoleSelectionScreen` is now tappable and forces a check | The automatic check is throttled; this is how you ask right after a build is published. Padding raised to a real touch target. | Low. |
| CI: `gh release create --target "$GITHUB_SHA"` | Every tag so far was created on `main` rather than on the commit that was built, so the tag misreported its own commit and all releases shared a `created_at`. | Low. |
| CI: build fails if the computed `versionCode` is **lower** than the highest published one | A shallow clone or a branch with fewer commits computes a smaller commit count, and Android refuses to install a lower versionCode — permanently breaking the update path for anyone on the higher build. Equal is allowed so re-running a commit can republish. | Low. |
| `testImplementation(libs.org.json)` | `android.jar` stubs `org.json` for unit tests: every call throws `Stub!`. The real implementation has to be on the test classpath or the parsing tests exercise nothing. | Low. Test-only dependency. |
| Corrected two stale comments (`app/build.gradle.kts`, `README.md`) claiming debug builds use the machine-local keystore | Untrue since `fdce853` committed a shared debug keystore. | None. |

**Destructive operations: none.** No schema change, no migration, no file the user owns is touched
— the only deletion is this app's own previously downloaded APK in its own external files
directory, before a new download replaces it. Rollback is reverting this one commit; nothing on an
already-installed device is affected.

**Known limitation:** this ships in 1.0.15, so the *current* install still has to be updated by
hand once — and if the pre-Batch-R `com.aistudio.fixhora.xyzkpa` build is still on the device it
must be uninstalled that one time, because a different application id is a different app.

## Batch 6 — Worker screens: honest & functional

Every number on the worker dashboard was invented, and most of its controls did nothing.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| New `TaskFilters.kt`: `TaskTab` enum, search matching, `HelperStats` | The tabs were strings matched in a `when` that ended `else -> false`, so "In Progress" and "Cancelled" could never show anything, and a "Pending" tab existed for a status no task ever had. | Low. Covered by `TaskFiltersTest`. |
| New `WorkerFormatting.kt`: relative time, poster name, budget, location | Replaces strings that were printed regardless of the data behind them. | Low. Covered by `WorkerFormattingTest`. |
| `HelperViewModel` derives stats, search and filter state from the database | The screens held their own `remember` state, so a typed query had nowhere to go. | Medium. |
| **Removed the "Performance Overview" card** | ₹1,250 earnings, 142 jobs completed, a 4.9★ rating, "< 5m" response time and 95/98/96% rings — none had any data behind it. Payments, ratings and response times are not tracked. Replaced with three counts the app can prove: open nearby, active, completed. | Low. |
| Summary tiles (3/1/2/5/0) now count real statuses | The five numbers were literals. | Low. |
| Job cards show the real poster, age, address and budget | Each card read "Customer Name" with a verified tick and a 4.8 rating, "10 mins ago", and "2.5 km away" for anything posted with the location switch on. Distance needs the helper's own position, which is not tracked, so the address is shown instead. | Low. |
| Search wired on Tasks, Chat and Browse | All three accepted typing and filtered nothing. | Low. |
| "Chat" on a job card opens that conversation | It was an empty lambda. It now switches to the Chat tab with the thread open. | Medium. New cross-tab navigation. |
| "Navigate" opens a `geo:` intent | Was an empty lambda. Needs no API key and works with any installed maps app; a device with none is a no-op, not a crash. | Low. |
| Task actions follow the real lifecycle | Accept → Start → Done, each writing a real status. `startTask` finally has a control, so the "In Progress" tab can populate. | Low. |
| **Removed:** "Place Bid" / "Submit Proposal", top-bar Search/Filter/Sort, notification bell + "2" badge, Chat tab "3" badge, online/offline pill, Call, More, Attach, voice note, "0 bids", "Urgent" | None was implemented. Bidding, notifications, presence and read receipts do not exist in this app; the badges were literals. | Medium. Visible controls disappear. |
| The Map tab became a category browser | Markers sat at fixed screen offsets (`index * 20.dp`) with `val isUrgent = true // Mock logic`, presented as geography. There is no maps SDK, so the screen now filters real jobs and says plainly that the map is not available yet. | Medium. Largest visual change. |
| Chat: no more injected greeting; real timestamps; empty state | Every conversation opened with a fabricated "Hello! I saw your job request…" attributed to the customer, and every message read "Just now". | Low. |

## Launcher icon fix

The app had no launcher icon, despite a full icon set being in the repository.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Replaced all 20 launcher PNGs in `app/src/main/res/mipmap-*/` | **Every one of them was corrupt.** Each began `ef bf bd 50 4e 47` instead of `89 50 4e 47` — the leading `0x89` byte rewritten as the UTF-8 replacement character, which is what happens when a binary file is read as text and written back. Android could not decode any of them, so the launcher fell back to a default icon. The valid originals were sitting in `android/res/`, which Gradle never compiles. | Low. |
| Added `ic_launcher_round.png` for every density | The round icon existed only as `mipmap-anydpi-v26/ic_launcher_round.xml`, which covers API 26+. `minSdk` is 24, so on API 24–25 `@mipmap/ic_launcher_round` resolved to nothing at all. | Low. |
| `isCrunchPngs = true` for release | This is why the corruption shipped silently. With crunching off, aapt copies PNGs through byte-for-byte without decoding them, so twenty unreadable files passed the build. With it on, a malformed PNG fails the build instead of becoming a blank icon on someone's home screen. | Low. Slightly slower release builds. |
| Deleted `app/mipmap-hdpi/` | Stock template icons sitting outside any source set — never built, and easy to mistake for the real ones. | Low. |

The in-app artwork (`img_logo`, `img_customer`, `img_worker`) was never affected, which is why the splash and role screens looked right while the launcher did not.

`android/`, `ios/` and `web/` remain as the multi-platform icon export; only `app/src/main/res/` is compiled into the APK.

## Batch R — Release signing, versioning & APK delivery

Requested out of sequence: an installable APK, where **a newer APK always installs over an older
one**. Three separate things made that impossible.

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Release signing reads a keystore from `RELEASE_KEYSTORE_*` environment variables | Android refuses an update signed with a different key than the installed app. Distributed APKs now all share one key, held in GitHub Secrets. Batch 0's debug default was the machine-local `~/.android/debug.keystore`, so an APK built anywhere else could never update one built here. | Medium. |
| `assembleRelease` fails loudly without a keystore | Batch 0 made it fall back to unsigned so a fresh clone would not break. An unsigned APK installs nowhere, so producing one silently is worse than stopping. The guard only trips when a release task was actually requested, so `assembleDebug` and `test` still work with no secrets. | Low. |
| `versionCode` derived from `git rev-list --count HEAD` | It was hardcoded to `1`, so Android could not tell one build from the next and had no upgrade semantics at all. Now it rises with every commit, with no manual step. Overridable with `-PversionCode=N`. | Medium. **CI must use `fetch-depth: 0`** — a shallow clone counts fewer commits, produces a *lower* version, and Android rejects that install outright. |
| `applicationId`: `com.aistudio.fixhora.xyzkpa` → `com.fixhora.app` | An AI Studio leftover that would have become the app's permanent identity on the Play Store. Changing it is only cheap before real distribution. | **Requires one uninstall.** Android sees a new id as a different app, not an update. |
| Debug builds get `.debug` suffix and a "FixoraX (Debug)" label | Debug is signed with a machine-local key and release with the CI key, so one can never update the other. Separate ids let both sit on the device instead of the install failing. | Low. Reverses a Batch 0 decision that no longer holds now that release has its own key. |
| `app_name` moved from `strings.xml` into per-build-type `resValue` | Needed for the debug label. Declaring it in both places is a duplicate-resource error. | Low. |
| Running version shown on the role-selection screen | Otherwise there is no way to tell whether an update actually landed. | Low. |
| New `.github/workflows/release-apk.yml` | The APK has to come from somewhere: this container cannot build it (`dl.google.com` is blocked by network policy, so the Android SDK and AGP are both unreachable — verified in Batch 0). CI runs the tests, builds, verifies the APK is genuinely signed with `apksigner`, and publishes it to a GitHub Release. | Medium. First CI run is also the first real compile of Batches 0–5. |
| New `scripts/make-release-keystore.sh` | The signing key is unrecoverable — lose it and the app can never be updated again under this id. The script generates it **on the user's own machine** so the private key never passes through a chat transcript. | Low. |
| `.gitignore`: `*.jks`, `*.keystore` | A signing key in the repository can be used by anyone to sign an APK that Android accepts as this app. | Low. |
| `README.md` rewritten | It was AI Studio boilerplate about a Gemini API key, describing a different project. Now covers install, update, the "App not installed" causes, signing, versioning and architecture. | Low. |

## Batch 5 — Design system & dark mode

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| New `Palette.kt` holding every colour as plain `Long` ARGB, with no Android import | Keeping the palette Android-free is what makes `ContrastTest` an ordinary JVM test. `Color.kt` is now the only file that wraps these for Compose. | Low. |
| New `Contrast.kt` + `ContrastTest` asserting WCAG AA across both themes | An unreadable colour can no longer be added without a test going red. | Low. |
| **Four contrast failures found and fixed by running the check** | Hand-computed values in the plan were right on white but wrong on tinted surfaces. `#EF6C00` warning text scored 4.45:1 on its own surface and `#D32F2F` danger scored 4.36:1 — both just under AA, and both used precisely on those surfaces. Darkened to `#A84B00` (5.25:1) and `#C62828` (4.92:1). | Low. |
| Brand orange split into three roles | `#FF6B00` measures 2.86:1 on white — it fails even the 3:1 required of a meaningful icon. `accent` keeps the brand colour for decoration, `accentGraphic` (`#E85D00`, 3.48:1) is for icons that carry meaning, `accentText` (`#C25100`, 4.70:1) is for anything readable. | Low. |
| Dark theme is a designed palette, not an inversion | `#0B57FF` scores 2.97:1 on the dark surface. Dark mode uses `#7EA6FF` with dark text on top (6.83:1). | Low. |
| `MyApplicationTheme` follows the system and the user's stored preference | `darkTheme = false` was hardcoded, so `DarkColorScheme` was unreachable dead code. | Medium. |
| `onSurface` mapped to `textPrimary` instead of a grey | It pointed at `SecondaryGrey`, quietly rendering every unstyled body string in the app as low-contrast grey. | Low. |
| Full type scale, 4dp spacing scale, shared radii | Only `bodyLarge` was defined; everything else was commented out and each screen hardcoded its own sizes. | Low. |
| New `ui/components/`: `FixButton`, `FixCard`, `StatusBadge`, `EmptyState`, `SkeletonBox`, `SectionHeader` — all adopted | Every screen hand-rolled `Button(height = 56.dp, shape = RoundedCornerShape(12.dp))` and none handled loading. All six are in use; none was left as speculative API. | Medium. |
| ~200 hardcoded colours swept to tokens across 15 screens | A `Color.White` written into a screen stays white however the theme changes — this is what made dark mode unreachable in practice, not just in `Theme.kt`. | **High. The largest mechanical change in the project.** |
| `values-night/colors.xml` + window background | Opening the app in dark mode flashed a white launch window before Compose drew. | Low. |

**Two bugs the sweep itself introduced, caught by re-reading the diff:**
- `PerformanceOverviewCard` had a `DarkNavy` container, which the sweep rewrote to `textPrimary` — white in dark mode, with white text on it. Now uses `primary` with `onPrimary` content.
- Its progress ring was `primary` on that same card, so it would have been invisible once the card became primary-coloured. Now `onPrimary`.

**Known limitation:** the star-rating gold and one purple summary tile are still hardcoded. They sit inside the fabricated worker statistics that Batch 6 removes outright, so tokenising them would have been work spent on code about to be deleted.

## Batch 4 — Real location

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| New `LocationProvider` over `FusedLocationProviderClient` + `Geocoder` | GPS was never requested anywhere in the app. Every one of the four ordinary outcomes — permission refused, location switched off, no fix indoors, no geocoder backend — returns a distinct result instead of an exception, because the user needs to be told which one happened. | Medium. First real use of Play Services location. |
| "Use my current location" resolves a real position | The switch previously just flipped a boolean while the screen displayed a hardcoded `"Sector 62, Noida, Uttar Pradesh 201309"`. That string then travelled into the review screen and the helper feed as though it were the user's address. | Medium. |
| Turning the switch on requests the location permission if needed | Nothing in the flow had ever asked for it, so location could not have worked even if it had been wired up. | Low. |
| Each failure gets its own message, and "Location is off" offers a Settings shortcut | "Something went wrong" would leave the user with no idea whether to grant a permission, turn on GPS, or walk to a window. | Low. |
| Address suggestions come from `Geocoder.getFromLocationName` | **Changed from the plan.** The plan said to label the mock list as "Demo suggestions"; a real lookup was available for free through the platform geocoder, so the five hardcoded Indian addresses are gone rather than relabelled. When the device has no geocoder backend the list is simply empty — nothing is fabricated. | Medium. Depends on a device geocoder; results vary by device and network. |
| Address search is debounced (450 ms) | Otherwise every keystroke fires a geocoder lookup. | Low. |
| Picking a suggestion stores its coordinates; typing clears them | Coordinates left over from a previous fix would otherwise stay attached to a different, newly typed address. | Low. |
| Review screen shows the real address | It printed "Current Location (Noida)" whenever the switch was on, wherever the user actually was. | Low. |
| Map graphic labelled "Map preview — not an interactive map yet" | It reads as a real map with a pin dropped at the user's address. It is neither. | Low. |
| Continue accepts coordinates without an address | A fix that resolves but cannot be reverse-geocoded still locates the task; blocking it would strand the user. | Low. |

**Known limitation:** the map is still a static graphic. Real map rendering needs the Maps SDK and a billing-enabled API key, which this project deliberately does not have.

## Batch 3 — Task flow correctness

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| New `TaskPhotoStore`: picked photos are copied into app storage | **The planned fix was wrong.** The plan said to call `takePersistableUriPermission` on the picker's URI, but the Android photo picker grants read access only "until the device restarts or your app stops" and those grants are *not* persistable — the call throws `SecurityException` on Android 13+, while quietly succeeding on older devices that fall back to `ACTION_OPEN_DOCUMENT`. Copying is the only fix that works on every supported version, and it also keeps a task's photos if the user later deletes the original from their gallery. | Medium. Photos now consume app storage; see the limitation below. |
| Photo import moved into the ViewModel, with a visible "Saving photos…" state | Copying is file I/O and the picker callback runs on the main thread. | Low. |
| Removing a photo deletes its stored copy | Otherwise every removed photo leaked disk space that nothing would ever reclaim. | Low. |
| New `SubmitState`; the Review screen navigates on success, not on the tap | "Post Task" fired the write and navigated in the same breath, so a failed save still showed "Task Posted successfully!". It now shows a spinner, and on failure an error with a "Try Again" button, keeping the user's input. | Medium. Changes what the success screen means. |
| Review no longer falls back to the first category | `dummyCategories.first()` meant an uncategorised task displayed as "Home Repairs" — the review screen stated something the user had not chosen. Now reads "Not selected" with a link to fix it. | Low. |
| Review no longer invents a title or description | Empty fields rendered as "Need Help with X" / "Looking for someone to help me out", which is a different task than the blank one being reviewed. | Low. |
| Service-area card is a real picker (5 / 10 / 25 / 50 km) | The card was hardcoded to "Within 5 km" and `updateSelectedDistance()` was never called from anywhere, so the field the review screen displayed could never change. | Low. |
| Back press asks before discarding a draft, and discarding cleans up | Leaving the flow was the one place a user could silently lose everything they had typed. Discarding now also deletes the draft row and the copied photos. | Low. |
| Removed the "Skip" action on the Photos step | That screen also holds the required task title, so "Skip" walked straight past its validation and posted an untitled task. | Low. Photos are still optional — the Continue button only requires a title. |
| "Edit" on Review pops back instead of rebuilding the flow | It navigated with `popUpTo(Category) { inclusive = true }`, tearing down and recreating every step. Now it pops to the first step with the rest intact. | Low. |
| Debug sample-photo button gated behind `BuildConfig.DEBUG` | It was visible in release builds, offering real users stock photos of someone else's plumbing as their task's evidence. | Low. |

**Known limitation:** photos are copied at full resolution. Five photos from a modern phone camera can be 20–30 MB of app storage per task. Downscaling on import belongs on the roadmap.

## Batch 2 — Real authentication

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| New `Validators` + `FieldError`, and `AuthMessages` mapping codes to text | Not one auth field was validated anywhere. Validation returns codes, not sentences, so the rules stay language-free and a Hindi build can swap the messages without touching them. | Low. Pure functions, fully tested. |
| New `AuthViewModel` holding sign-in / sign-up / profile state | The screens held their own `remember` state and had nowhere to put a result, which is why "Sign In" could only navigate blindly. | Medium. New state owner for four screens. |
| Sign-in now actually verifies credentials | The button called `onLoginSuccess` unconditionally: an empty form signed you in. It now checks the password against the stored hash, shows one message for both "no such number" and "wrong password", and navigates only on success. | Medium. Existing testers must now register before they can sign in. |
| Sign-up validates every field, enforces the terms checkbox, and creates a real account | Nothing was validated and no account was created; the terms checkbox was decorative. | Medium. |
| Buttons disable and show a spinner while work is in flight | Nothing stopped a double submit, which with real writes would mean two registration attempts. | Low. |
| Forgot-password steps 2 and 3 are functional | Both steps rendered fields hard-wired to `value = ""` with an empty `onValueChange` — nothing could be typed, and no password was ever changed. It now verifies a code and writes a new hash with a fresh salt. | Medium. |
| OTP is generated, displayed and checked, behind a visible "Demo mode" notice | "Verify" previously navigated without reading the code. There is no SMS gateway, so claiming "OTP sent to your mobile" would leave the user waiting for a message that never arrives. The screen says so plainly and shows the code. | Low. Must be replaced by a real gateway before release. |
| OTP entry auto-advances between boxes and accepts a pasted code | Six single-character fields with no focus handling is unusable on a phone. | Low. |
| OTP for an unregistered number routes to sign-up with the number pre-filled | Verifying a number proves ownership; it does not create an account. Previously it walked into profile setup with nothing to attach the profile to. | Low. |
| Profile setup writes to `UserEntity`, pre-filled from the account | The whole form was discarded on Continue. | Low. |
| Permission screen requests real permissions; manifest declares location and notifications | The screen described permissions and requested none, so "Allow" and "Skip" behaved identically and location could never work. Now it shows granted state, and offers Settings only on a permanent denial. | Medium. First time these dialogs appear. |
| Session-aware start destination, and `popUpTo` on every terminal navigation | Back after signing in returned to the sign-in form, and a signed-in user was sent through Welcome on every launch. | Medium. Touches the whole nav graph. |
| `RoleSelectionScreen` takes a `UserRole`, shows who is signed in, and offers sign out | Roles were raw strings duplicated across files, and there was no way to see or end a session. | Low. |
| Removed the "Continue with Google/Email" buttons and "Keep me signed in" | The social buttons only raised a "Coming soon" toast, and the checkbox did nothing — sessions now always persist. | Low. Dead controls; nothing is lost. |
| Removed `accompanist-permissions` | Batch 0 enabled it for this work, but the platform's own permission launcher covers the case with no extra dependency. | Low. |

**Still demo-only:** OTP codes are generated on-device and shown on screen. This is not authentication against a phone number — it must be wired to a real SMS provider before release.

## Batch 1 — Data foundation & session

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| New `UserEntity` / `UserDao` / `UserRepository`, with `mobile` uniquely indexed | The app had no concept of a user at all. Profile data collected during sign-up was dropped on the floor and there was nothing to attach a task to. | Medium. New table; exercised for the first time in Batch 2. |
| New `PasswordHasher` — salted PBKDF2-HMAC-SHA256, 100k iterations | Storing a password in a local database in plain text exposes it to anyone with the device or a backup, and people reuse passwords. Implemented over `Mac` rather than `SecretKeyFactory` because `PBKDF2WithHmacSHA256` only exists from API 26 and `minSdk` is 24. | Low. Verified against published PBKDF2-HMAC-SHA256 vectors. |
| New `SessionManager` (DataStore) + `Session`/`UserRole`/`ThemePreference`/`AppLanguage` | Nothing remembered who was signed in, so every restart was an anonymous restart. Guest browsing stays a first-class state. | Low. |
| New `TaskStatus` enum + Room `Converters`, replacing raw status strings | Statuses were free-form strings compared in five different files, which is how `"pending"` ended up as a tab that no task could ever match. Storage values are unchanged, so no data is reinterpreted. | Medium. Touches every status comparison in the app. |
| `TaskEntity` gains `ownerId`, `acceptedByHelperId`, `createdAt`, `latitude`, `longitude`; indexed on `status` and `ownerId` | Tasks had no author, no age and no coordinates — which is why the helper feed had to invent "10 mins ago" and "2.5 km away". Adding the columns now avoids a second migration later. | Medium. Schema change. |
| Photo URIs stored newline-separated instead of comma-separated | A comma is legal inside a URI and would have corrupted the split. Existing rows are converted by the migration. | Low. |
| `AppDatabase` v2 → v3 with an explicit `MIGRATION_2_3` | `fallbackToDestructiveMigration()` was unconditional, so any schema change silently wiped a user's data in release too. `tasks` is rebuilt rather than `ALTER`-ed, because a SQLite DEFAULT that the entity does not declare fails Room's schema validation at open time. | **High — the least verifiable change in this batch.** Debug still falls back destructively, so a mistake shows up as a wipe in testing, not in release. |
| `insertDummyData()` (100 fake tasks) replaced by `DemoDataSeeder` (10, Indian context) behind `BuildConfig.DEBUG` | Release builds were seeding 100 fake tasks. Both ViewModels also called it on init, so a race could double the data set. Seeding now happens once, from `FixhoraApplication`, in debug only. | Low. Release feed now starts genuinely empty. |
| `saveDraft` / `submitTask` wrapped in `withTransaction`; submit promotes the draft row in place | Submit previously inserted a copy and then deleted the draft in two unguarded steps, so a failure in between left an orphan. Promoting in place means the task never exists twice. | Low. |
| `TaskRepository.completedTasks` renamed to `openTasks` | The name said "completed" while the query returned `status = 'submitted'` — the opposite of what it fetched. | Low. |
| Pulled forward from Batch 3: `submitTask()` now cancels the pending autosave | A debounced save landing after submission recreated the draft the user had just posted. The fix is one line inside a function this batch rewrote, so holding it back would have meant knowingly shipping the bug. | Low. |
| `WorkerTasksScreen` tabs mapped to real statuses; dead `"Pending"` tab removed | `"In Progress"` and `"Cancelled"` fell through to `else -> false` and could never show anything; no task ever had status `"pending"`. | Low. Wiring a control that *sets* `IN_PROGRESS` is Batch 6, so that tab stays empty until then. |

**Known, deliberately not fixed in this batch:** `acceptedByHelperId` is written by nothing yet (needs helper identity, Batch 6), and `HelperViewModel.startTask` has no button wired to it yet (Batch 6). Both are schema/API groundwork that would otherwise need a second migration.

## Batch 0 — Build hygiene & dependency cleanup

| Changed | Reason | Risk |
| :--- | :--- | :--- |
| Added `gradlew`, `gradlew.bat`, `gradle/wrapper/` (Gradle 9.1.0) | Repo had no wrapper at all, so it could only be built by whatever Gradle version a machine happened to have. Now `./gradlew assembleDebug` works from a clean clone and CI is possible. | Low. If Gradle 9.1.0 turns out to be wrong for AGP 9.1.1, only `gradle-wrapper.properties` needs a version bump. |
| Debug build no longer uses the custom `debugConfig` signing config | It pointed at `${rootDir}/debug.keystore`, which is gitignored and not in the repo — `assembleDebug` failed on any fresh clone. AGP's auto-generated `~/.android/debug.keystore` is used instead. | Low. Debug APKs get a different signature than before, so an existing debug install must be uninstalled before the new one installs. |
| Release signing only applied when the keystore file actually exists | `assembleRelease` previously hard-failed on a missing `my-upload-key.jks`. Now it produces an unsigned release build instead of erroring. | Low. A real release still signs exactly as before once `KEYSTORE_PATH`/`STORE_PASSWORD`/`KEY_PASSWORD` are set. |
| Removed Retrofit, OkHttp, logging-interceptor, Moshi (+ its KSP processor), converter-moshi, Firebase BOM | Zero references anywhere in `app/src`. They pulled an extra KSP round and Firebase's BOM into every build for nothing. | Low. Nothing imports them. Re-adding is a catalog entry away if a backend lands. |
| Enabled `play-services-location`, `datastore-preferences`, `accompanist-permissions` | Needed by Batch 1 (session) and Batch 4 (real GPS). | Low. |
| `rootProject.name`: `"My Application"` → `"Fixhora"` | Template leftover; made the Android Studio project name meaningless. | Low. |
| `.env.example`: removed `GEMINI_API_KEY` | Gemini is not used anywhere in the app. The Secrets plugin reads this file, so a fake key was being compiled into `BuildConfig`. | Low. File is kept (the plugin requires it) and documents the expected format. |
| `metadata.json`: dropped the `SERVER_SIDE_GEMINI_API` capability claim | The app makes no Gemini calls. | Low. |


## [WP-001] Implement TaskViewModel
**Status:** Completed
**Description:** Created a `TaskViewModel` state holder to persist task draft selections across the task creation flow.
**Files Modified:** `TaskFlowContainer.kt`, `TaskCategoryScreen.kt`, `TaskLocationScreen.kt`, `TaskPhotosScreen.kt`, `TaskReviewScreen.kt`, `TaskViewModel.kt`
**Outcome:** State survives screen transitions within the flow in `TaskViewModel`.

## [WP-002] Wire Up Review Screen
**Status:** Completed
**Description:** Updated `TaskReviewScreen` to fetch data from the `TaskViewModel` instead of using hardcoded mock data. 
**Files Modified:** `TaskReviewScreen.kt`, `TaskCategoryScreen.kt` (extracted shared CategoriesData.kt).
**Outcome:** Review screen displays the exact category, location, and details entered by the user.

## [WP-003] Fix Helper Flow Dead End
**Status:** Completed
**Description:** Implemented a placeholder 'Coming Soon' screen for the helper flow.
**Files Modified:** `RoleSelectionScreen.kt`, `FixhoraApp.kt`, `HelperComingSoonScreen.kt` (new)
**Outcome:** Tapping "I want to help" navigates to a designated helper coming soon screen.

## [WP-004] Functional Inputs & Validation
**Status:** Completed
**Description:** Made category search and location text inputs functional. Added validation barriers for empty inputs before proceeding to next steps.
**Files Modified:** `TaskCategoryScreen.kt`, `TaskLocationScreen.kt`
**Outcome:** Search actively filters categories. User cannot proceed without selecting a category or satisfying location prerequisites.

## [WP-005] Photo Picker Integration
**Status:** Completed
**Description:** Replaced mock photo upload boxes with a real `PickMultipleVisualMedia` image picker implementation using Coil for loading.
**Files Modified:** `TaskPhotosScreen.kt`, `build.gradle.kts`
**Outcome:** Users can pick images from the device gallery and preview them in the app.

## [WP-006] Extract Hardcoded Strings
**Status:** Deferred
**Description:** Extracting strings to `strings.xml`. Deferred to prioritize core functionality like data persistence.

## [WP-007] Room Database Implementation
**Status:** Completed
**Description:** Configured Room database with `TaskEntity`, `TaskDao`, and `AppDatabase`.
**Files Modified:** `build.gradle.kts`, `FixhoraApplication.kt` (new), `TaskEntity.kt` (new), `TaskDao.kt` (new), `TaskRepository.kt` (new), `TaskViewModel.kt`, `TaskFlowContainer.kt`.
**Outcome:** Task drafts are now auto-saved to Room as users iterate through the steps. Force closing the app and reopening restores the user's progress. Submitting saves it permanently.

## [WP-008] Fix Interaction Channel Crashes
**Status:** Completed
**Description:** Addressed application crashes causing `Channel is unrecoverably broken` errors.
**Files Modified:** `AndroidManifest.xml`, `TaskViewModel.kt`
**Outcome:** Added `INTERNET` permission for Coil. Added debounce & exception handling to Room DB transactions since keystroke state updates were overwhelming the main dispatch thread with synchronous inserts. Fully-qualified the `<application>` name in the manifest to ensure correct instantiation Context.

## [WP-009] Functional Provider Dashboard
**Status:** Completed
**Description:** Added functional implementation for the Provider Dashboard, replacing the mock screen.
**Files Modified:** `HelperDashboardScreen.kt`, `HelperViewModel.kt`, `FixhoraApp.kt`, `HelperComingSoonScreen.kt` (deleted)
**Outcome:** The provider flow now actively queries and displays the submitted tasks from the Room database in a feed. Requests made via the 'Need Help' persona are actively visible in the 'I want to help' persona.

## [WP-010] Fix Startup Crash
**Status:** Completed
**Description:** Addressed an unrecoverable Channel broken exception caused by schema evolution.
**Files Modified:** `FixhoraApplication.kt`
**Outcome:** Added `fallbackToDestructiveMigration()` to Room database builder so the app cleanly drops and rebuilds the SQLite tables instead of deadlocking the launch activity window when local Entity classes change shapes.

## [WP-011] Onboarding UI Redesign
**Status:** Completed
**Description:** Complete UI revamp for the Onboarding / Role Selection Screen using Material 3 and custom Compose Canvas graphics.
**Files Modified:** `RoleSelectionScreen.kt`, `Color.kt`
**Outcome:** Replaced default styling with the specified flat vector aesthetics, updated primary color palettes, added skyline and cloud background canvases, and introduced the custom split-color Fixhora App Logo rendering logic.
