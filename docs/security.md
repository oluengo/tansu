# Security and privacy in Tansu

*What encryption protects, what it doesn't, and what is better not to upload.*

## What is protected

- **Truly encrypted content.** What Tansu publishes is encrypted with NIP-44 (version 2) for the account itself. NIP-44 was audited by Cure53 in December 2023 (<https://cure53.de/audit-report_nip44-implementations.pdf>). Relays store the ciphertext; they can't read it.
- **Tansu doesn't have your key.** Your signer (Amber, bunker or extension) signs, encrypts and decrypts. Tansu never sees or stores the nsec.
- **Decrypted content only in memory.** Neither the app nor the web app stores it on disk. The trash keeps the events as they are (encrypted). Only "Export file" creates a decrypted file, because you ask for it.
- **Nothing readable is ever published** (see [decision 0001](decisions/0001-encrypted-only.md)).

## What encryption doesn't hide (metadata)

- Your pubkey, the `d` tag (e.g. `usus/backup`: it shows which apps you use), the date and approximate size of each item, and which relays hold it.
- The public part of NIP-51 lists.

## Risks to keep in mind

1. **The nsec is the only key and there's no forward secrecy.** If it ever leaks, every old backup still on some relay can be read. In the very long term, Nostr's elliptic-curve cryptography doesn't withstand quantum computers.
2. **Deleting isn't final.** NIP-09 is a request; some relay may keep (encrypted) copies.
3. **Your signer sees the decrypted content.** With Amber it stays on your phone; with a remote bunker you trust whoever hosts it.
4. **Bunker connection.** Tansu stores that connection's key (not your nsec). With it the signer can be asked to sign or decrypt: check the permissions in Amber or your bunker and revoke the connection if you lose the device.
5. **Web:** the app is served from GitHub Pages; if someone compromised the repository, they could serve code that asks your signer to decrypt. The Android app is signed (fingerprint in About).
6. **Activity cache (since TAN-006).** Tansu keeps on the device a copy of the events the account has signed, exactly as the relays return them (public ones stay public, DMs stay encrypted). Anyone with access to the device or the browser profile can read the public ones. It is never uploaded unless you choose to.
7. **Reporting spam is public.** A NIP-56 report (kind 1984) says who reported whom. That is why it is off by default; muting goes to the encrypted part of your mute list.

8. **«Leaked key?» (TAN-007) is public metadata.** The question (kind 5300) is signed by the account and published on the service's 4 relays: they and the service can see that this account asked. «Not on its list» only covers the leaks the service knows.
9. **Unencrypted local relays (TAN-009).** On Android, ws:// and http:// are allowed only to private addresses (Tailscale 100.64.0.0/10 and *.ts.net, 10.x, 172.16–31.x, 192.168.x, localhost/127.x). On your home network, anyone on that network can read what goes to such a relay; over Tailscale the tunnel itself is encrypted. Everything else is wss:// / https:// only (checked in every connection, also on redirects). Profile pictures load only over https://.
10. **New version notices (TAN-008).** Off by default. With them on, Tansu contacts api.github.com at most once a day; GitHub sees your IP address, nothing else is sent.

10b. **Updating inside the app (Android).** «Update to X» downloads the APK of the app's channel (stable or beta) from github.com into the app's cache, and installs nothing unless the APK is signed with the same certificate as the installed app and, when the release publishes it, has the same SHA-256. If not: «The signature does not match. It is not installed.» and the file is deleted. The file is also deleted when the update ends or fails. Android always asks you to confirm; Tansu never updates by itself. The «Install unknown apps» permission is asked only when you tap «Update».
11. **Event links (TAN-010).** The link to an event (`oluengo.github.io/tansu/e/#nevent1…`) carries the event's identifier and up to 3 relays after «#», so it never reaches GitHub's servers; whoever opens it reads the (already public) event from those relays in their own browser. Private messages never get a link. To show names, Tansu reads the profiles of the people in your activity and checks their NIP-05 on their own website (only the name is sent).
12. **Following and followers.** Tansu only changes your follow list when you restore a version (see 13). «Followers» is found by asking your relays and Tansu's for follow lists (kind 3, public) that include your npub, so those relays see that question; nothing is published. «Open in a Nostr app» hands `nostr:npub…` to the app you choose on your device.

13. **Copies and versions of your follow list.** «Save a copy (.json)» and «Save this version on this device» are manual and stay with you (the file, or the app's storage). Restoring a version (from the relays, the device or a file) always shows what changes first, then signs a **new, public** follow list (kind 3) and sends it to your relays; the current one goes to the trash first. If the file is your latest list, it is sent again as it is, without a new signature. Read-only accounts can only look. «Followers» is kept on the device with its date and refreshed after a day or when you tap «Refresh».
14. **People's photos.** Following, Followers and each profile load the photos (and banners) of the people you see, only over https://, from the websites in their profiles: those websites see your IP address. You can turn them off in Settings › View.

## Recommendations

- An account **only for backups**, separate from your social one, with the nsec only in Amber.
- **A few trusted relays** (your own or a paid one) instead of the default public ones.
- **Don't upload** passwords, ID documents, bank or health data, or anything that shouldn't be readable if the nsec leaks years from now. If needed, add your own password-based encryption first.
