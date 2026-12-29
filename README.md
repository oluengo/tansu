<p align="center"><img src="docs/brand/tansu-icon.png" width="96" alt="Tansu"></p>

<h1 align="center">Tansu</h1>

<p align="center"><b>Your private Nostr data, in folders.</b></p>

<p align="center"><a href="https://oluengo.github.io/tansu/">Website</a> · <a href="https://oluengo.github.io/tansu/app/">Open the app</a> · <a href="https://github.com/oluengo/tansu/releases/latest">Download for Android</a> · <a href="https://zapstore.dev/apps/io.github.oluengo.tansu">Zapstore</a></p>

<table><tr>
<td width="25%"><img src="site/img/shots/01-home.jpg" alt="A folder per app"></td>
<td width="25%"><img src="site/img/shots/02-activity.jpg" alt="Everything you signed"></td>
<td width="25%"><img src="site/img/shots/03-visual.jpg" alt="Decrypted, in a visual view"></td>
<td width="25%"><img src="site/img/shots/04-relay-list.jpg" alt="Relays you can trust"></td>
</tr></table>

**Tansu** is an explorer for what your Nostr apps keep in your account: backups and settings (NIP-78) and your lists (NIP-51). See it, edit it and move it between accounts, always encrypted. For Android and in the browser (PWA), with several accounts at once. Free, no ads. In Catalan, Spanish and English.

## What it does

- **A folder per app:** Wavestr, Usus, Kiroku… grouped automatically by the `d` tag prefix (`wavestr/favorites`, `usus/backup`).
- **Several accounts** (Amber, browser extension, bunker or npub) and quick switching.
- **Backups in parts** (Usus format: index + compressed parts) are shown as a single file.
- **Decrypt, view and edit** (validated JSON), **export to a file**, **copy to another account** (re-encrypted for it) and **delete** (NIP-09).
- **Local trash:** before deleting or overwriting, an encrypted copy is kept so you can restore it.
- **NIP-51 lists:** view (including the private part) and edit. Anything new always goes to the private, encrypted part.
- **Where each item lives:** its state on every relay (up to date, older, missing), copy it to the relays missing it or to one you choose, and delete it from a single relay.
- **Relays:** info sheets (NIP-11), a full list with filters and reliability with 1–5 stars (NIP-66 monitors, your own history, people you follow, speed). A relay that lost your data is flagged.
- **Protected Kiroku backups:** recognised and opened with your Kiroku password, only in memory (read-only).
- **Items at risk:** what is only on one relay, only on low-rated relays, or lost by a relay, with "choose and copy".
- **Search everywhere:** by name in every account and folder and, if you want, inside the decrypted content (never indexed).
- **Compare versions** between relays (Visual and Code) before overwriting an older copy.
- **Four tabs:** Data, Activity, Relays and Tools.
- **Leaked key?** Asks BigBrotr's service (by hand, signed by your signer, never your nsec) whether your key appears in known leaks.
- **Activity that may not be yours:** apps you don't use («My apps», encrypted in NIP-78) and recent changes to your profile, follows and relays.
- **Local relays (ws://)** on Android, only to private addresses (Tailscale, home network), labelled «Local / Tailscale».
- **New version notices** (Android, off by default): at most once a day, when you open it; nothing is downloaded or installed.
- **Activity:** everything the account has signed (notes, articles, media, reposts, reactions, zaps, DMs, profile and lists, deletions, other kinds), in five groups, with filters by year, text search, a dot per relay, reply counts and «only in cache» for what no relay keeps any more.
- **The same sheet for everything:** Content · Relays · Replies. In each note, the replies with spam hints; «It's spam» mutes the authors in the private part of your mute list (kind 10000). Reporting them (NIP-56, public) is optional and off by default.
- **Tools:** items at risk, export everything to `.jsonl`, upload it again from a file, choose by age, resend your deletions to the relays that still keep the deleted items, and the trash.
- Light, dark or automatic theme, accent colour and editable relays.

## Latest version

**0.5.9** — Zaps: links with context (who, how much, to which note, linked mentions), names instead of bare npubs, and more complete totals. Before: **0.5.8**, design: zap totals (sent and received), two columns on desktop, line icons everywhere, «relés» in Spanish and Catalan, better contrast and a refreshed landing. Before: **0.5.7**, audit fixes: Usus copies in parts in the new format (with leftovers and a clear warning if a save is cut halfway), safer photos, CSV and relay replies, checked zaps, a Content Security Policy, «back» and unsaved changes in the web, more privacy when removing an account, and the beta channel retired. Before: **0.5.6**, zaps received. All the details: [CHANGELOG](CHANGELOG.md) · [Releases](https://github.com/oluengo/tansu/releases).

## Install

| | How |
|---|---|
| **Web and PWA** | Open <https://oluengo.github.io/tansu/app/> and, if you like, install it from the browser. Sign in with Amber (on Android), a NIP-07 extension, a bunker or your npub. |
| **Android** | From [Zapstore](https://zapstore.dev/apps/io.github.oluengo.tansu), the Nostr app store; or add `https://github.com/oluengo/tansu` to [Obtainium](https://github.com/ImranR98/Obtainium) to get updates from GitHub; or the APK from the [latest release](https://github.com/oluengo/tansu/releases/latest). |

APK certificate SHA-256 fingerprint (also in Settings → About): `E3:71:51:7A:B8:5F:4F:82:3C:D5:7D:79:9B:DF:11:72:E3:3D:C9:96:B2:FF:9D:4E:9B:F5:F6:BA:1E:D1:77:99`

## Privacy

- **Never publishes anything readable:** everything Tansu writes is encrypted with NIP-44 for the account itself. Unencrypted data can be viewed but not edited.
- **Never sees your nsec:** Amber (NIP-55), the browser extension (NIP-07) or a bunker (NIP-46) sign and encrypt.
- **Activity cache:** what the account has signed (already public or already encrypted, as the relays return it) is kept on this device so «only in cache» items can be uploaded again. It never leaves the device unless you upload or export it.
- **Leaked key?** Only when you ask: the question is published signed by the account to the service's relays; the answer comes encrypted for you.
- **Updates:** off by default; with them on, Tansu only contacts api.github.com, once a day, and sends nothing about you. On Android, «Update to X» downloads the APK of your channel from GitHub, checks that it is signed with the same certificate as the installed app (and its SHA-256, when the release publishes it) and hands it to Android, which asks you to confirm; your data is kept. It works even if you installed Tansu from Zapstore or Obtainium (same APK, same signature). Tansu never installs anything by itself.
- **Permissions (Android):** notifications, asked only when you turn on new version notices; «Install unknown apps» (`REQUEST_INSTALL_PACKAGES`), asked only when you tap «Update», after explaining it (Android opens its settings the first time).
- **Spam:** muting goes to the encrypted part of your mute list. Nothing is added to any public list; a NIP-56 report is published only if you tick it.
- Decrypted content only lives in memory while the app is open. No servers of its own, no trackers: just your relays.

Security and privacy (what encryption protects and what it doesn't): [docs/security.md](docs/security.md).

## Development

Kotlin + Jetpack Compose (`:core` and `:app`), with no Nostr dependencies: its own relay client, NIP-44, NIP-46 and signatures (taken from Wavestr). The web app lives in `web/` (plain JavaScript, no build step).

- Technical plan: [docs/technical-plan.md](docs/technical-plan.md) · Decisions: [docs/decisions](docs/decisions/) · Web app: [web/README.md](web/README.md) · Mockup: [demo/index.html](demo/index.html)

## Support the project

If you find Tansu useful:

- **Lightning / zaps:** `oluengo@rizful.com`
- **Bitcoin:** `bc1pnvdct6hfnh67p7dcg2e5mdveyz8jlxuzv4yflkxqccc72qkuc8ls8raspa`
- **Nostr:** [npub1vuf2g6s0mcjr34lhkg2vvtj4x65w29xn28nznw9fhcqcpyr4zc9q6myguj](https://njump.me/npub1vuf2g6s0mcjr34lhkg2vvtj4x65w29xn28nznw9fhcqcpyr4zc9q6myguj)

---

[Changelog](CHANGELOG.md) · [Report a problem](https://github.com/oluengo/tansu/issues) · [Credits](CREDITS.md) · [MIT License](LICENSE)

<sub>Built with AI · tested by humans.</sub>
