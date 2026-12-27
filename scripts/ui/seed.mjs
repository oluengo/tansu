// Datos de ejemplo para la prueba de pantallas en el emulador (workflow «Pantallas»).
// Escribe seed.json: { "7777": [eventos], "7778": [eventos] } (dos relés de prueba, con algo distinto en cada uno).
// La cuenta es de prueba (clave 0x7f…): nunca una cuenta real.
import { finalizeEvent, getPublicKey } from "../../web/lib/node_modules/nostr-tools/lib/esm/pure.js";
import * as nip44 from "../../web/lib/node_modules/nostr-tools/lib/esm/nip44.js";
import { writeFileSync } from "node:fs";

const key = b => Uint8Array.from({ length: 32 }, () => b);
const sk = key(0x7f), PK = getPublicKey(sk);
const F1 = key(0x21), B1 = key(0x31), B2 = key(0x32), LNS = key(0x41), EPH = key(0x51);
const NOW = Math.floor(Date.now() / 1000), DAY = 86400;
const ev = (kind, tags, content, ago, k = sk) => finalizeEvent({ kind, created_at: NOW - ago, tags, content }, k);
const A = "ws://10.0.2.2:7777", B = "ws://10.0.2.2:7778";
const self = nip44.v2.utils.getConversationKey(sk, PK);
const enc = s => nip44.v2.encrypt(s, self);
const AM = [["client", "Amethyst"]];

const profile = ev(0, AM, JSON.stringify({ name: "oscar", about: "Pruebas de Tansu", picture: "" }), 2 * DAY);
const relays = ev(10002, [["r", A], ["r", B]], "", 200 * DAY);
// Lista grande, para probar que «Sigues» y «Te siguen» aguantan (Oscar, 25-12-2026: se cerraba al cargar mucha información)
const MANY = Array.from({ length: 1500 }, (_, i) => { const k = new Uint8Array(32); k[0] = 7; k[1] = i >> 8; k[2] = i & 255; k[31] = 1; return k; });
const follows = ev(3, [["p", getPublicKey(F1)], ["p", "npub1malformada"], ["p", getPublicKey(F1).toUpperCase()], ...MANY.map(k => ["p", getPublicKey(k)])], "", 400 * DAY);
// Una versión anterior de tu lista de seguidos (en el relé A), para «Versiones anteriores»
const oldFollows = ev(3, [["p", getPublicKey(F1)], ["p", "cc".repeat(32)]], "", 500 * DAY);
const crowd = [
  ...MANY.map((k, i) => ev(0, [], JSON.stringify({ name: "persona " + String(i).padStart(4, "0"), about: "Cuenta de prueba ".repeat(10) }), 50 * DAY, k)),
  ...MANY.slice(0, 900).map(k => ev(3, [["p", PK]], "", 40 * DAY, k)),
];
const notes = [
  ev(1, AM, "Primera nota del año: probando Tansu para ver dónde está cada cosa.", 3 * DAY),
  ev(1, AM, "Las copias de Usus y Wavestr ya salen en Datos, cada una en su carpeta.", 40 * DAY),
  ev(1, AM, "Un artículo largo sobre relés y copias, pronto.", 200 * DAY),
  ev(1, AM, "Nota vieja de 2024 que solo está en un relé.", 500 * DAY),
  ev(1, [["client", "bot-tool"]], "Gana sats gratis en https://example.com", 2 * DAY),
];
const anaNote = ev(1, [], "Los relés pequeños también cuentan: guarda tus notas en más de uno.", 11 * DAY, F1);
const reply = ev(1, [["e", anaNote.id, "", "reply"], ["p", getPublicKey(F1)], ["p", "no-es-una-clave"], ...AM], "¡Totalmente de acuerdo!", 10 * DAY);
const article = ev(30023, [["d", "relays"], ["title", "Relés, copias y riesgo"], ["summary", "Cómo no perder tus datos"], ...AM], "Texto del artículo…", 60 * DAY);
const draft = ev(30024, [["d", "borrador"], ["title", "Borrador sin publicar"]], "…", 5 * DAY);
const reaction = ev(7, [["e", "cd".repeat(32)], ["p", getPublicKey(F1)], ...AM], "+", 8 * DAY);
const repost = ev(6, [["e", "ef".repeat(32)], ["p", getPublicKey(F1)]], "", 15 * DAY);
const deletion = ev(5, [["e", "12".repeat(32)]], "", 1 * DAY);
const zr = ev(9734, [["p", getPublicKey(F1)], ["amount", "21000"], ["relays", A]], "¡Gracias!", 1 * DAY);
const receipt = ev(9735, [["p", getPublicKey(F1)], ["P", PK], ["description", JSON.stringify(zr)]], "", 1 * DAY, LNS);
// Zap recibido: de ana a la primera nota, con mensaje (lo firma el servidor Lightning)
const zinReq = ev(9734, [["p", PK], ["e", notes[0].id], ["amount", "21000"]], "¡Buen post!", 2 * 3600, F1);
const zinRc = ev(9735, [["p", PK], ["e", notes[0].id], ["bolt11", "lnbc210n1pexample"], ["description", JSON.stringify(zinReq)]], "", 2 * 3600 - 10, LNS);
const wrap = ev(1059, [["p", PK]], "AgA…cifrado", 4 * DAY, EPH);
const other = ev(1018, [], "", 30 * DAY);
const mute = ev(10000, [], "", 300 * DAY);
const appData = [
  ev(30078, [["d", "wavestr/favorites"]], enc(JSON.stringify({ stations: ["Radio 3", "Ràdio Flaixbac"] })), 20 * DAY),
  ev(30078, [["d", "usus/settings"]], enc(JSON.stringify({ units: "kg", week: "mon" })), 90 * DAY),
  // TAN-012: copia de Usus en el formato nuevo (índice con «set», partes en d/<id>/N) y un resto de una copia cortada
  ev(30078, [["d", "usus/p/oscar/rut"], ["set", "a1b2c3d4"]], enc(JSON.stringify({ v: 2, parts: 1, len: 8, profile: "Oscar" })), 3 * DAY),
  ev(30078, [["d", "usus/p/oscar/rut/a1b2c3d4/0"]], enc("H4sIAAAA"), 3 * DAY),
  ev(30078, [["d", "usus/p/oscar/rut/0000beef/0"]], enc("cortada"), 4 * DAY),
];
// Respuestas a la primera nota: una de quien sigo y dos que parecen spam
const n1 = notes[0], spam = "Gana sats gratis en https://spam.example";
const others = [
  ev(0, [], JSON.stringify({ name: "ana", about: "Dev nostr, fotos y café", picture: "https://127.0.0.1:1/ana.png", website: "ana.example", lud16: "ana@getalby.com" }), 900 * DAY, F1),
  ev(10002, [["r", "wss://relay.damus.io"], ["r", "wss://nos.lol", "read"], ["r", A, "write"]], "", 100 * DAY, F1),
  ev(1, [["e", n1.id], ["p", PK]], "Me gusta mucho, más legible", 2 * DAY, F1),
  ev(1, [["e", n1.id], ["p", PK]], spam, 2 * DAY, B1),
  ev(1, [["e", n1.id], ["p", PK]], spam, 2 * DAY, B2),
  ...[1, 2, 3].map(i => ev(1, [], spam, 2 * DAY + i, B1)),
  ev(7, [["e", n1.id], ["p", PK]], "+", DAY, F1),
  anaNote,
  // «Te siguen»: ana (a la que sigues) y una cuenta sin perfil a la que no sigues
  ev(3, [["p", PK]], "", 30 * DAY, F1),
  ev(3, [["p", PK]], "", 3 * DAY, B2),
  ev(0, [], "null", 3 * DAY, B1),
];
const mine = [profile, relays, follows, ...notes, reply, article, draft, reaction, repost, deletion, zr, other, mute, ...appData];
const onlyA = new Set([notes[3].id, article.id, appData[1].id]);
writeFileSync(new URL("seed.json", import.meta.url), JSON.stringify({
  7777: [...mine, oldFollows, receipt, zinRc, wrap, ...others, ...crowd],
  7778: [...mine.filter(e => !onlyA.has(e.id)), receipt, ...others.slice(0, 2), ...crowd],
}));
console.log("seed.json:", PK);
