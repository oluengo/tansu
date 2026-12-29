# Changelog

## [Unreleased]

## [0.5.9]

- Zap links (/tansu/e/): the page shows who sent the zap (not the Lightning server), «⚡ N sats to @name», the message and the note it was sent to, with its author and «See the note →». Replies, reactions and reposts show the original note. `nostr:` mentions in texts become links: people by name, notes as «note nevent1…», opened on the same page.
- Zap «Visual» view: «to @name (npub…)» instead of the bare npub (Android and web).
- Zap totals: receipts are also searched on Tansu's relays, nostr.mom, relay.snort.social and offchain.pub, and in a second round on the relays the zaps themselves ask for. Under the table: «Based on the receipts found on N relays: some may be missing». Zaps found only on those relays count and are listed, but not for the relay dots or «At risk».

## [0.5.8]

- Zaps: «Zaps sent» and «Zaps received» start with a small table of totals, sent and received, for the last 30 days and all time; the row of that screen comes first, in bold.
- Desktop (web, 1000 px wide or more): two columns, the list on the left with the open row marked and the item on the right; tapping another row changes the right side.
- Icons: every icon is now an SVG line icon of the same style (no more text characters such as ⌕ ⋮ ⇩ ⇧ ⌫ ✎).
- Each event shows only the relay dots (no «2/2» next to them); screen readers say «On N of M relays».
- Spanish and Catalan say «relé/relés» everywhere (also on Android and /tansu/e/). «Refresh» instead of «Retry» where nothing failed.
- Contrast: secondary grey, the amber «NIP-44» badge and green reach 4.5 or more; the account initial in the ⋮ menu is white; errors on /tansu/e/ are readable in dark mode.
- Settings no longer leaves a tab marked; Tools subtitles are shown in full.
- Landing: monochrome line icons, a real screenshot at the top and up-to-date screenshots with the four tabs (TAN-016).

## [0.5.7]

- The beta channel is retired: no more «Tansu Beta» pre-release or web beta; /tansu/beta/ now only leads to the app. CI pins the Android emulator action by commit (TAN-015, TAN-017).
- Web: «back» (phone or browser) closes an open sheet or dialog without leaving the screen; leaving «Edit» or a list you are changing with unsaved changes (back or another tab) asks «Discard your changes?»; dialogs are announced as such, keep the keyboard focus inside and give it back when they close; what arrives in the background no longer redraws the screen while you type in «Edit» (TAN-013).
- Usus copies in parts: Tansu reads and writes the new format with a set id (USU-016); an interrupted save now says so, loose parts are no longer shown as a copy and can be deleted with «Delete leftovers», and copying over an existing copy sends it to the trash first (TAN-012).
- Web: profile photos and banners can no longer inject styles (TAN-011).
- Privacy: in the web, people's profiles, «Followers» and the follow-list versions you save are now kept in IndexedDB instead of localStorage (moved once, on their own). Removing an account also removes its profile, warnings, «Followers», saved versions, cached activity and relay statistics from this browser; the trash stays (TAN-014).
- Android: profiles and NIP-65 relay lists without a valid signature are ignored (TAN-014).
- Zaps received: each receipt is checked against the Lightning server of the account's current address (lud16, NIP-57 «nostrPubkey»); the others say «unverified» (TAN-017).
- Relays: if your NIP-65 list has more than 6 relays, it says that Tansu uses the first 6 plus its own (TAN-017).
- .csv export: a cell that starts with = + - @ or a tab gets a «'» in front, so spreadsheets do not run it as a formula (TAN-017).
- Android: a relay NOTICE before the OK is no longer taken as a rejection (TAN-017).
- Web and /tansu/e/: Content Security Policy with no inline code (TAN-017). Landing and /tansu/e/: small accessibility fixes (TAN-014).

## [0.5.6]

- Zaps received: Activity › Interactions › «Zaps received», with who sent each one (or «Anonymous»), how many sats, their message, the note it went to and the totals (last 30 days and all). Read from the zap receipts (kind 9735) with your npub on your relays and Tansu's; only to look at (they are not yours, so they are not exported or copied).

## [0.5.5]

- Followers is kept on the device with its date («Saved 2 h ago · Refresh»): it is looked up again after a day or when you tap «Refresh».
- Following › ⋮: save a copy of your follow list (.json, the signed event as it is), restore it from a file, previous versions (the ones your relays and Tansu's keep, and the ones you save on this device by hand, up to 20) with what changes and «Restore this version» or «Add only the missing ones» (new signature, the current one goes to the trash first; read-only accounts can only look), and export .csv with the whole profile (name, display_name, npub, pubkey_hex, nip05, nip05_ok, about, picture, banner, website, lud16, relation, profile_date).
- Photos of all the people (only https://; if one does not load, the initial). They can be turned off in Settings › View.
- Tapping a person opens their profile: banner, photo, name, NIP-05, npub, description, website, Lightning, the relays they use (NIP-65: reads / writes) and your activity with them. The buttons are small icons.
- Monochrome icons throughout the app (no colour emojis).
- Public page /tansu/e/: a profile is shown as a card (banner, photo, info, relays), buttons are icon-only and the footer is just «Tansu · MIT license · Code».

## [0.5.4]

- Fix: Tansu no longer closes when listing Following or Followers with a lot of people. The heavy work (checking signatures and profiles) no longer runs on the screen's thread, only one signature per person is checked, NIP-05 checks go 4 at a time and skip lists bigger than 256 kB, and up to 3,000 names are kept on the device.

## [0.5.3]

- Update inside the app (Android), as in Mimamori: the notice and «Check now» lead to «Update to X», which shows what's new, the APK size, the four steps (download from GitHub, check the signature, «Install unknown apps» only the first time, confirm in Android; your data is kept) and that it works for Zapstore and Obtainium installs too. «Not now» and «Update», with a progress bar. It only installs if the APK has the same certificate as the installed app (and the same SHA-256 when the release publishes it); otherwise «The signature does not match. It is not installed.» and the file is deleted. The APK goes to the app's cache and is deleted when it ends or fails. The beta downloads betas; the stable app, stable versions. Never installs by itself. Replaces opening the release page.
- Permissions explained in Settings › Privacy: notifications (only when turning on new version notices) and «Install unknown apps» (only when tapping «Update»).

## [0.5.2]

- Fix: Tansu no longer closes when a follow list, a note or a relay brings a malformed key (a `p` tag that is not a key, or a broken event); such entries are skipped.
- Fix: names load again for everyone. A profile with an odd field (e.g. a name that is a number) spoiled its whole batch, and one malformed key made relays reject the batch. Now names come in batches of 50, a batch the relays don't answer is asked again after 2 minutes (not marked «no name» for a day), and NIP-05 checks no longer delay the names. Following and followers load the names of the whole list, not only the first 300.

## [0.5.1]

- Activity, more complete: each event shows who and to whom (the name and the npub of the person you reply to, react to or zap, with their NIP-05 when it checks out), a piece of the note it goes to, when and with which app, and up to 3 lines of text. The sheet adds the author, the whole text with mentions as names, «Details» (exact date, type, app, mentions, tags, id, signature) and a link to the event with Copy · Share · Open. (TAN-010)
- Event links: `oluengo.github.io/tansu/e/#nevent1…` (naddr for articles, nprofile for the profile; up to 3 relays inside). The public page shows the event, read by the visitor's browser from those relays, with «Open in a Nostr app» and «Copy». Private messages never get a link; zaps link to their receipt. (TAN-010)
- Settings: the Tansu block at the top is collapsible. It starts collapsed («▸ Tansu · Accounts · View») and Tansu remembers if you left it open.
- Activity rows, well structured: who and to whom · the original note in a box, with its author («Looking for the original note…» or «not on these relays») · your message, up to 3 lines · when, app, counts and relay dots. Original notes are also looked for on the relays the reply points to and on Tansu's relays.
- Following and followers: two new folders in Activity › Account (also from ⋮ › the account). Each person with name and npub, NIP-05 and whether you follow each other; ↗ opens them in your default Nostr app. Filters (mutual, don't follow you / you don't follow, no NIP-05, possible spam), search and export to `.csv`. Each person's sheet: «Open in a Nostr app» (`nostr:npub…`), «View profile on the web» (`oluengo.github.io/tansu/e/#nprofile1…`), copy npub, share, how many they follow and your activity with them. «Followers» is approximate: Nostr doesn't store followers, so Tansu looks for the follow lists that include you on your relays and Tansu's (up to 2,000). View only: Tansu never changes your follow list.
- The ⋮ menu at the top right sits flush with the edge, like the other icons.

## [0.5.0]

- Four tabs at the bottom: Data, Activity, Relays and Tools. Tansu's relays move to the Relays tab and the trash to Tools. (TAN-006)
- Activity: everything the account has signed, in five groups (public, interactions, private, account, system) and ten folders. Each folder has filters (posts, replies, with replies, by year, at risk), text search, a dot per relay, reply counts, «N spam?» and «only in cache» (kept on this device but on no relay). Multi-select with shortcuts (all, before a date, the whole folder, only those on one relay) and the usual Copy to / Delete from relays. (TAN-006)
- The same sheet for everything: Content · Relays · Replies. Counts (♥, zaps, reposts) only for what others send. (TAN-006)
- Replies and spam inside each note: hints (no profile, new account, same text repeated, links), never marked by themselves. «It's spam (N)» mutes the authors in the private part of your mute list (kind 10000); «Report them (NIP-56, public)» is unchecked by default. Nothing is added to any public spambot list. (TAN-006)
- Relays tab: what percentage of everything you have signed each relay keeps. (TAN-006)
- Tools: items at risk, export everything (`.jsonl`), upload again from a file (only this account's events, as they were signed), choose by age, resend your deletions to relays that still have the deleted items (never deletions you made only on some relays), and the trash. Read-only accounts can only view and export. (TAN-006)

- Leaked key? In ⋮ › the account: Tansu asks BigBrotr's service whether the account's key appears in the leaks it knows about. Always by hand, with a notice first: the question is published signed by the account (signed by your signer; the nsec is never asked for) and only to the service's 4 relays. The answer comes encrypted only for you; if there is none in 60 s, «The service is not answering», without assuming anything. If leaked: where it appeared and what to do. Only the date and result of the last check are kept. (TAN-007)
- Activity that may not be yours, in Tools (with a dot on the tab): events signed with apps that are not in «My apps» (`client` tag; events without it are not flagged) and changes from the last 7 days to the profile, follows and relays, deletions and zaps sent. «It's mine» hides it; «Not mine» explains what to do. «My apps» is saved encrypted for the account (NIP-78, `tansu/my-apps`), so it is the same on Android and on the web. (TAN-007)
- Settings in the same order as Usus, Wavestr and Mimamori: Tansu (Accounts and View, highlighted), General (Language and Theme), Nostr (Account and Relays), Updates, Privacy («What Tansu connects to») and About (Version and what's new, Code and licence, Support the creator ⚡ with copy and «Send a zap»). ⋮ now opens the account menu (switch, leaked key?, remove) and Settings. (TAN-008)
- New version notices (Android only), off by default: Settings › Updates › «Notify me of new versions». With it on, Tansu checks GitHub (api.github.com) at most once a day when you open it, never in the background, and sends none of your data; the stable app compares with the latest stable release and the beta with the beta. A notification opens that release's page in the browser (nothing is downloaded or installed); on Android 13+ the notification permission is asked only when you turn it on. «Check now» works even with notices off. Tansu asks once, after installing or updating. On the web, Updates says the web updates by itself. (TAN-008)
- Local relays without encryption (ws://) on Android, such as Citrine over Tailscale: allowed only to private addresses (Tailscale 100.64.0.0/10 and *.ts.net, home networks 10.x, 172.16–31.x and 192.168.x, and the phone itself), with their NIP-11 info over http:// to those same addresses. Any other address, only wss://. They are labelled «Local / Tailscale». On the web (a secure page cannot open ws://), the relay says so instead of «no answer» and points to the Android app. A relay that answers but has no NIP-11 sheet says «No relay information». (TAN-009)

## [0.4.0]

- Search everywhere: from the search results, "Search all accounts and inside the content…" looks by name in every account and folder and, if you tick "Also inside the content", inside each item, decrypted with that account's signer. Results are grouped by account and open the item (switching account if needed). Decrypted text lives only in memory and is forgotten when you leave the screen; no index is ever saved. Password-protected Kiroku copies are searched inside only after opening one with the password. (TAN-004)
- Items at risk: a warning on the home screen opens the list of items that are only on one relay, only on relays rated 1–2★, or that a relay has lost (and still lacks), each with its reason. "Choose and copy…" enters selection (nothing preselected) and copies the chosen ones where they are missing, as in group operations. (TAN-003)
- Compare versions between relays: when a relay has an older copy of an item or list, "Compare with the current one" shows what changes, in the Visual view (field by field: added, removed, changed) and in the Code view (line by line), before "Overwrite with the current one". Decrypted only in memory. (TAN-005)
- Kiroku backups protected with a password (Kiroku v3: its own AES-256-GCM layer on top of NIP-44) are recognised and marked "Protected with a password". Type the Kiroku password (or recovery key) to open them: the key is derived from the account's "Encryption keys" part (`kiroku/.bitacora`) and kept only in memory; "Lock again" forgets it. Without the password you still see size, date and relays. Opened copies are read-only and are exported as they are (still protected). (TAN-001)
- Tansu and Mado are independent: Mado is no longer a known app in Tansu (its public settings are managed only from Mado's admin). (TAN-002)
- About: new "Install and updates" section with Zapstore, Obtainium (copies the repository link and opens Obtainium's "Add app") and all versions on GitHub, as in Usus.

## [0.3.8]

- Group operations. Long-press an item or a whole folder (or tap the select button) to choose several items; the selection is kept while moving between folders, and "All" / "None" select a whole folder.
- Copy to relays: choose one or more relays; each says how many of the chosen items it is missing, and the ones that responded and are missing something come preselected (except relays rated 1–2★). Unencrypted items are skipped, as always.
- Delete from relays: each relay says how many it has; nothing is preselected ("Delete from all relays…" in More selects them all). One NIP-09 request per relay (in batches of 50 items), with a confirmation first and a warning when items would be left with no copy on any relay — those go to the trash first, encrypted as they were.
- Result per relay: copied or deleted, rejected (with the relay's own reason) and relays that ignored the deletion.
- Copy several app items to another account at once.
- Web: list addresses now follow NIP-01 ("kind:pubkey:" with the trailing colon), so deletion requests for lists match on every relay.

## [0.3.7]

First stable release. It brings together everything tested in the betas (0.1.0 to 0.3.6, below):

- Several Nostr accounts (Amber, bunker, browser extension on the web, or npub read-only). Tansu never sees your nsec.
- App data explorer (NIP-78) by folders, including multi-part Usus backups: decrypt, view (Visual or Code), edit, export, copy to another account, delete with a local trash.
- NIP-51 lists: view and edit the private part; nothing public is ever added.
- Only encrypted writes (NIP-44 for your own account): nothing readable is ever published.
- Where each item lives, relay by relay: copy this item or a chosen selection to a relay, delete from a specific relay.
- Relay info sheets (NIP-11), full relay list with filters, and reliability with stars.
- Android app and web version (optional PWA), in Catalan, Spanish and English.

New in this version:

- Relay reliability, with 1 to 5 stars (filled in colour = points, grey = missing) in the relay list, in each relay's sheet and when adding a relay. Four signals with fixed weights: availability 40% (NIP-66 monitors, kind 30166, plus your own history of loads), keeps your data 30%, used by people you follow 20% (their NIP-65 lists) and speed 10%. A missing signal shares its weight among the others ("provisional rating"); with fewer than two there are no stars. "How is it calculated?" shows the points of each signal.
- Backups first: if a relay has lost data of yours without you deleting it, it gets at most 3 stars and a warning ("do not use it as your only copy"). What you delete from a relay yourself does not count.
- New "Unreliable" filter in the relay list; summary line per relay (online, followed, % answered, lost).
- The history (whether each relay answered and which items it had, by address only, never content) stays on this device.

## [0.3.6] (beta)

- Copying to a relay no longer sends everything at once. The relay sheet, opened from an item, offers "Copy this item here" first, and "Choose what to copy here…" opens a picker.
- Picker built for accounts with a lot of data: only what is not up to date on that relay by default (or "All"), grouped by folder and collapsed, a checkbox per folder (all / some / none), "Show N more", search by name, and an always-visible summary (items, events, size). Coming from an item, that item is preselected and marked "where you are"; from "All relays", nothing is preselected.
- A multi-part backup (Usus) counts as one item ("12 parts · 480 kB") and is sent whole.
- Items that are not encrypted, or bigger than the relay's size limit (from its info sheet), can't be selected; the reason is shown.
- The buttons in an item's "Relays" block now say "this item", to make clear they copy nothing else.

## [0.3.5] (beta)

- Relay info sheets (NIP-11): tap a relay in an item's "Relays" block to see what it says about itself — free or paid (fees and payment page), login (NIP-42), restricted writes, size limits, supported NIPs, operator, contact, terms and software — plus its role in the account (NIP-65 or Tansu), response time and how many items are up to date, old or missing there, with "Copy here what is missing".
- "All relays": a full list with every relay of the account and its summary, filters (paid, login, no deletions, no answer) and "Add relay". From the home footer ("N relays") and Settings → Relays.
- Warnings under each relay in an item: too small for this copy (its size limit is below the item), does not announce deletions (NIP-09), and the last rejection reason the relay gave.
- What a relay says about itself is voluntary and not verified; Tansu only reads it.

## [0.3.4] (beta)

- Relays block: "Copy to the ones missing it" and "Copy to another relay…" are now stacked, full width and with the same style.

## [0.3.3] (beta)

- Per relay: "Copy here" for a relay that lacks an item or has an older version, and "Delete from this relay" (a NIP-09 deletion request sent only to that relay; the others do not change; a copy goes to the trash first).
- "Copy to another relay…": send an item, as it is (signed and encrypted), to any relay you type in, even one that is not in the account's list.

## [0.3.2] (beta)

- Where each item lives: every file and list shows its state on each of the account's relays (up to date, older version, incomplete, not there, no answer), and the list warns when an item is not up to date everywhere (e.g. "1/2 relays").
- "Copy to the ones missing it": sends the same event, already signed and encrypted, to the relays that lack it or have an older version. Nothing new is signed. Android and web.

## [0.3.1] (beta)

- Web: Amber connects as a remote signer (NIP-46, `nostrconnect://` link) instead of NIP-55 via link. Before, the decrypted text came back in the page address and could stay in the browser history (and get synced). Now decrypted content only lives in memory. Amber accounts added on the web need to be added again; leftovers from the previous version are cleared on opening.
- Documentation: security section (what encryption protects and what it doesn't).

## [0.3.0] (beta)

- Content with two views: **Visual** (cards, folder trees, tables, tags, readable dates, yes/no; generic for any app) and **Code** (the raw JSON, which is what you edit). Visual by default; the last one chosen is remembered. Android and web.

## [0.2.0] (beta)

- Edit NIP-51 lists: add and edit private items (encrypted with NIP-44), remove public ones or make them private. Nothing public is ever added; the previous version goes to the trash.
- Web version with optional PWA: Amber (Android), NIP-07 extension, bunker or npub; the same features as the app.
- Tansu's own signing key (fingerprint in Settings → About and in the README).

## [0.1.0] (beta)

- First version: several accounts (Amber, bunker, npub), app data explorer (NIP-78) by folders, Usus backups in parts, decrypt, edit, export, copy to another account, delete and local trash.
- NIP-51 lists, read-only (including the private part).
- Settings: accounts, appearance and language (ca/es/en), relays, trash and About with credits.
