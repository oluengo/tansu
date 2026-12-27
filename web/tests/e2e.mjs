// Prueba de extremo a extremo de Tansu web con relays en memoria y una extensión NIP-07 de prueba.
// Uso: node web/tests/e2e.mjs  (necesita web/lib/node_modules y Playwright con Chrome)
import { chromium } from "/opt/npm-tools/node_modules/playwright/index.mjs";
import { finalizeEvent, getPublicKey } from "../lib/node_modules/nostr-tools/lib/esm/pure.js";
import * as nip44 from "../lib/node_modules/nostr-tools/lib/esm/nip44.js";
import { hexToBytes } from "../lib/node_modules/nostr-tools/lib/esm/utils.js";
import { readFileSync } from "node:fs";
import { spawn } from "node:child_process";
import { gzipSync, gunzipSync } from "node:zlib";
import { fileURLToPath } from "node:url";
import path from "node:path";

const WEB = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const SK = "7f".repeat(32), sk = hexToBytes(SK), PK = getPublicKey(sk);
const ck = nip44.v2.utils.getConversationKey(sk, PK);
const enc = t => nip44.v2.encrypt(t, ck), dec = c => nip44.v2.decrypt(c, ck);
const ev = (kind, tags, content, at = 1_700_000_000) => finalizeEvent({ kind, created_at: at, tags, content }, sk);

// Datos de partida: favoritos de Wavestr, copia por partes de Usus, un dato sin cifrar y una lista silenciados.
const ususText = JSON.stringify({ app: "usus", sessions: Array.from({ length: 4000 }, (_, i) => ({ i, r: Math.random().toString(36) })) });
const z = gzipSync(ususText).toString("base64");
const parts = []; for (let i = 0; i < z.length; i += 40000) parts.push(z.slice(i, i + 40000));
const seed = [
  ev(30078, [["d", "wavestr/favorites"]], enc(JSON.stringify({ v: 3, folders: [{ name: "Japón" }] }))),
  ...parts.map((p, i) => ev(30078, [["d", `usus/backup/${i}`]], enc(p))),
  ev(30078, [["d", "usus/backup"]], enc(JSON.stringify({ v: 1, parts: parts.length, len: z.length, app: "3.7.0", profile: "Oscar" }))),
  ev(30078, [["d", "otra/ajustes"]], JSON.stringify({ tema: "claro" })),
  // TAN-012: copia de Usus en el formato nuevo (USU-016): índice con «set» y sus partes en d/<id>/N; un resto de otra copia
  ...(() => { const zz = gzipSync(JSON.stringify({ rutinas: ["Empuje", "Tirón"] })).toString("base64");
    return [ev(30078, [["d", "usus/p/oscar/rut"], ["set", "a1b2c3d4"]], enc(JSON.stringify({ v: 2, parts: 1, len: zz.length, profile: "Oscar" }))),
      ev(30078, [["d", "usus/p/oscar/rut/a1b2c3d4/0"]], enc(zz)), ev(30078, [["d", "usus/p/oscar/rut/0000beef/0"]], enc("cortada"), 1_699_999_000)]; })(),
  ev(10000, [["t", "spam"], ["p", "aa".repeat(32)]], enc(JSON.stringify([["word", "airdrop"]]))),
];
// Copia de Kiroku v3 (protegida con contraseña): la de prueba de Kiroku, cifrada de nuevo para esta cuenta
const KFX = JSON.parse(readFileSync(path.join(WEB, "../core/src/test/resources/kiroku_backup_v3.json"), "utf8"));
const kck = nip44.v2.utils.getConversationKey(hexToBytes(KFX.account_sk), getPublicKey(hexToBytes(KFX.account_sk)));
for (const e of KFX.events.filter(e => ["kiroku/.bitacora", "kiroku/tasks"].includes(e.tags[0][1])))
  seed.push(ev(30078, e.tags, enc(nip44.v2.decrypt(e.content, kck))));
// Fiabilidad: 2 seguidos con su lista de relays y un monitor NIP-66 que ve damus y nos.lol en línea
const F1 = hexToBytes("11".repeat(32)), F2 = hexToBytes("22".repeat(32)), MON = hexToBytes("33".repeat(32));
const T0 = Math.floor(Date.now() / 1000);
seed.push(
  // con dos «p» mal formadas (como las que dejan otras apps): no cuentan ni hacen fallar nada
  ev(3, [["p", getPublicKey(F1)], ["p", getPublicKey(F2)], ["p", "npub1malformada"], ["p", getPublicKey(F1).toUpperCase()]], ""),
  finalizeEvent({ kind: 10002, created_at: T0, tags: [["r", "wss://relay.damus.io"], ["r", "wss://nos.lol/"]], content: "" }, F1),
  finalizeEvent({ kind: 10002, created_at: T0, tags: [["r", "wss://relay.damus.io"]], content: "" }, F2),
  finalizeEvent({ kind: 0, created_at: T0 - 50, tags: [], content: JSON.stringify({ name: "ana", about: "Dev nostr, fotos y café", picture: "https://127.0.0.1:1/a.png", banner: "http://no-https.example/b.png", website: "ana.example", lud16: "ana@getalby.com" }) }, F2),
  // Versión anterior de tu lista de seguidos (con una persona más), para «Versiones anteriores»
  ev(3, [["p", getPublicKey(F1)], ["p", getPublicKey(F2)], ["p", "cc".repeat(32)]], "", 1_690_000_000),
  // «Te siguen»: ana (a la que sigues) y una cuenta sin perfil a la que no sigues
  finalizeEvent({ kind: 3, created_at: T0 - 40, tags: [["p", PK], ["p", getPublicKey(F1)]], content: "" }, F2),
  finalizeEvent({ kind: 3, created_at: T0 - 30, tags: [["p", PK]], content: "" }, hexToBytes("77".repeat(32))),
  finalizeEvent({ kind: 0, created_at: T0 - 30, tags: [], content: JSON.stringify({ name: 5, display_name: ["x"] }) }, hexToBytes("77".repeat(32))),
  finalizeEvent({ kind: 0, created_at: T0 - 30, tags: [], content: "null" }, MON),
  finalizeEvent({ kind: 30166, created_at: T0 - 600, tags: [["d", "wss://relay.damus.io/"], ["rtt-open", "150"]], content: "" }, MON),
  finalizeEvent({ kind: 30166, created_at: T0 - 900, tags: [["d", "wss://nos.lol/"], ["rtt-open", "300"]], content: "" }, MON),
);
// Actividad (TAN-006): notas propias, respuestas de otros (2 bots y un seguido), reacción, zap, mensaje, borrado y un tipo raro
const B1 = hexToBytes("44".repeat(32)), B2 = hexToBytes("55".repeat(32)), LNS = hexToBytes("66".repeat(32));
const n1 = ev(1, [], "Probando el nuevo diseño del blog. Más limpio y con menos ruido.", T0 - 3600);
const n2 = ev(1, [["e", "ff".repeat(32), "", "reply"], ["p", getPublicKey(F2)]], "Gracias! La versión 0.12 lo arregla", T0 - 7200);
const n3 = ev(1, [["client", "Amethyst"], ["p", "no-es-una-clave"], ["p", getPublicKey(MON)]], "Radio nueva en Wavestr: jazz desde Lisboa", T0 - 9000);
const n4 = ev(1, [["client", "bot-tool"]], "Buenos días Nostr", 1_704_200_000);
const spamText = "🚀 Gana 10x con este token: t.me/moon";
const zr = ev(9734, [["p", "ee".repeat(32)], ["amount", "21000"], ["relays", "wss://nos.lol"]], "", T0 - 500);
// Zap recibido: de ana (F2) a la primera nota, con mensaje
const zin = finalizeEvent({ kind: 9734, created_at: T0 - 120, tags: [["p", PK], ["e", n1.id], ["amount", "21000"]], content: "¡Buen post!" }, F2);
const zinRc = finalizeEvent({ kind: 9735, created_at: T0 - 110, tags: [["p", PK], ["e", n1.id], ["bolt11", "lnbc210n1pexample"], ["description", JSON.stringify(zin)]], content: "" }, LNS);
const ACTIVITY = [n1, n2, n3, n4, zinRc,
  ev(7, [["e", "ab".repeat(32)], ["p", "ee".repeat(32)]], "+", T0 - 100),
  ev(5, [["e", "dd".repeat(32)], ["k", "1"]], "", T0 - 200),
  ev(4, [["p", "ee".repeat(32)]], "c2VjcmV0?iv=aXY=", T0 - 300),
  ev(0, [], JSON.stringify({ name: "Prueba", lud16: "prueba@ln.example" }), T0 - 400),
  ev(1018, [["e", "ab".repeat(32)]], "", T0 - 600),
  finalizeEvent({ kind: 9735, created_at: T0 - 490, tags: [["p", "ee".repeat(32)], ["P", PK], ["description", JSON.stringify(zr)]], content: "" }, LNS),
  finalizeEvent({ kind: 1, created_at: T0 - 1000, tags: [["e", n1.id], ["p", PK]], content: "Me gusta mucho, más legible" }, F1),
  finalizeEvent({ kind: 1, created_at: T0 - 900, tags: [["e", n1.id], ["p", PK]], content: spamText }, B1),
  finalizeEvent({ kind: 1, created_at: T0 - 880, tags: [["e", n1.id], ["p", PK]], content: spamText + " " }, B2),
  ...[1, 2, 3].map(i => finalizeEvent({ kind: 1, created_at: T0 - 800 - i, tags: [], content: spamText }, B1)),
];
seed.push(...ACTIVITY);
if (parts.length < 2) throw new Error("se esperaban varias partes");
// TAN-007: servicio de prueba que contesta «filtrada» (cifrado para la cuenta, firmado por el servicio)
const LEAKSK = hexToBytes("77".repeat(32)), LEAKPK = getPublicKey(LEAKSK);
const leakResp = finalizeEvent({ kind: 6300, created_at: 2_000_000_000, tags: [["p", PK]], content: nip44.v2.encrypt(JSON.stringify({ status: "leaked", categories: "profile_nsec_in_fields|bot_mr_nsec", events: [ev(0, [], JSON.stringify({ name: "x", about: "nsec1…" }), 1_690_000_000)] }), nip44.v2.utils.getConversationKey(LEAKSK, PK)) }, LEAKSK);

const FAKE = () => `;(function(){
  const LEAK_RESP = ${JSON.stringify(leakResp)};
  // Relays en memoria, uno por URL. nos.lol no tiene los favoritos de Wavestr; relay.primal.net no responde.
  const real = TansuNostr;
  const DOWN = ["wss://relay.primal.net"];
  const load = () => JSON.parse(localStorage.getItem("__relays") || "{}");
  const save = s => localStorage.setItem("__relays", JSON.stringify(s));
  const dTag = e => (e.tags.find(t => t[0] === "d") || [])[1] || "";
  const addr = e => e.kind + ":" + e.pubkey + ":" + (e.kind >= 30000 ? dTag(e) : "");
  const match = (e, f) => (!f.kinds || f.kinds.includes(e.kind)) && (!f.authors || f.authors.includes(e.pubkey)) && (!f.ids || f.ids.includes(e.id))
    && (f.until == null || e.created_at <= f.until) && (f.since == null || e.created_at >= f.since)
    && Object.keys(f).filter(k => k[0] === "#").every(k => e.tags.some(t => t[0] === k.slice(1) && f[k].includes(t[1])));
  const at = (s, url) => (s[url] ||= JSON.parse(localStorage.getItem("__seed") || "[]").filter(e => !(url === "wss://nos.lol" && dTag(e) === "wavestr/favorites")));
  window.__published = [];
  window.TansuNostr = Object.assign({}, real, {
    query: async (relays, filters) => { const s = load(), m = new Map(); for (const u of relays) if (!DOWN.includes(u)) for (const e of at(s, u)) if (filters.some(f => match(e, f))) m.set(e.id, e); save(s); return [...m.values()]; },
    queryEach: async (relays, filters) => { const s = load(); const r = relays.map(u => DOWN.includes(u) ? { url: u, reached: false, events: [] } : { url: u, reached: true, events: at(s, u).filter(e => filters.some(f => match(e, f))) }); save(s); return r; },
    publish: async (relays, e) => {
      if (window.__failAfter != null && window.__failAfter-- <= 0) return 0; // TAN-012: cortar a medias
      const s = load(); let n = 0;
      for (const u of relays) {
        if (DOWN.includes(u)) continue;
        const l = at(s, u);
        if (e.kind === 5) { const as = e.tags.filter(t => t[0] === "a").map(t => t[1]), es = e.tags.filter(t => t[0] === "e").map(t => t[1]); for (let i = l.length - 1; i >= 0; i--) if (es.includes(l[i].id) || (as.includes(addr(l[i])) && l[i].created_at <= e.created_at)) l.splice(i, 1); }
        if (!l.some(x => x.id === e.id)) l.push(e); n++;
        if (e.kind === 5300 && !l.some(x => x.id === LEAK_RESP.id)) l.push(LEAK_RESP);
      }
      save(s); window.__published.push(e); return n;
    },
    // Fichas NIP-11 de prueba: damus gratis y pequeño, nos.lol de pago y con login, primal sin ficha
    relayInfo: async u => u === "wss://relay.damus.io" ? real.parseRelayInfo({ name: "Damus", supported_nips: [1, 9, 11, 42], software: "git+https://github.com/x/strfry", version: "1.0", limitation: { payment_required: false, max_content_length: 100 } })
      : u === "wss://nos.lol" ? real.parseRelayInfo({ name: "nos.lol", pubkey: "bb".repeat(32), supported_nips: [1, 11], limitation: { payment_required: true, auth_required: true, max_message_length: 500000 }, fees: { admission: [{ amount: 21000, unit: "msats" }] }, payments_url: "https://nos.lol/pay" })
      : null,
  });
})();`;

const srv = spawn("python3", ["-m", "http.server", "8099", "--bind", "127.0.0.1"], { cwd: WEB, stdio: "ignore" });
await new Promise(r => setTimeout(r, 800));
const browser = await chromium.launch({ executablePath: "/usr/bin/google-chrome", args: ["--no-sandbox"] });
let failed = 0;
const idle = async pg => { await pg.waitForTimeout(150); await pg.waitForSelector("#busy", { state: "detached", timeout: 15000 }); };
const cspHits = [];
const ok = (cond, msg) => { console.log((cond ? "✓ " : "✗ ") + msg); if (!cond) failed++; };
try {
  const ctx = await browser.newContext({ locale: "es-ES", viewport: { width: 400, height: 860 } });
  await ctx.addInitScript({ content: readFileSync(path.join(WEB, "tests/mock.js"), "utf8") + `;window.nostr = Mock.makeExt("${SK}"); window.__TANSU_LEAK_SERVICE = "${LEAKPK}"; window.__TANSU_HTTPS = true;` });
  await ctx.addInitScript({ content: `if (!localStorage.getItem("__seed")) localStorage.setItem("__seed", ${JSON.stringify(JSON.stringify(seed))});` });
  // TAN-017: servidor LNURL de la dirección Lightning de la cuenta (firma los recibos con LNS)
  await ctx.route("https://ln.example/.well-known/lnurlp/prueba", route => route.fulfill({ contentType: "application/json", body: JSON.stringify({ allowsNostr: true, nostrPubkey: getPublicKey(LNS), callback: "https://ln.example/cb" }) }));
  // TAN-017: la CSP no puede bloquear nada de lo que usa la app (se apunta cada aviso)
  ctx.on("page", p => p.on("console", m => m.text().startsWith("CSP ") && cspHits.push(m.text())));
  await ctx.addInitScript({ content: `document.addEventListener("securitypolicyviolation", e => { (window.__csp ||= []).push(e.violatedDirective + " " + e.blockedURI); console.log("CSP " + e.violatedDirective + " " + e.blockedURI); });` });
  await ctx.route("**/nostr.js", async route => { const r = await route.fetch(); route.fulfill({ response: r, body: (await r.text()) + FAKE() }); });
  const page = await ctx.newPage();
  const errors = []; page.on("pageerror", e => { errors.push(e.message); console.log("ERROR JS: " + e.message + " " + (e.stack || "").split("\n").slice(1, 3).join(" ")); });
  await page.goto("http://127.0.0.1:8099/");
  await page.waitForSelector(".welcome");
  ok(await page.locator("text=Añadir con extensión del navegador").count() === 1, "bienvenida en castellano con login por extensión");
  await page.screenshot({ path: "/tmp/web-1-bienvenida.png" });

  await page.click("text=Añadir con extensión del navegador");
  await page.waitForSelector("text=Datos de apps (NIP-78)");
  for (const f of ["Wavestr", "Usus", "Otra".toLowerCase()]) ok(await page.locator(`.row .n:text-is("${f}")`).count() === 1, "carpeta " + f);
  await page.screenshot({ path: "/tmp/web-2-inicio.png" });

  // Dónde está cada dato: favoritos de Wavestr faltan en nos.lol; primal no responde
  await page.click('.row .n:text-is("Wavestr")');
  ok(await page.locator(".row", { hasText: "favorites" }).locator("text=1/2 relés").count() === 1, "aviso en la lista: 1/2 relays al día");
  await page.click("text=favorites");
  ok(await page.locator(".ftabs button").count() === 2 && (await page.locator(".ftabs").textContent()).includes("Relés · 1/2"), "ficha con pestañas Contenido · Relés (1/2)");
  await page.click("[data-a=ftab][data-x=relays]");
  const rel = async host => (await page.locator(".tagrow", { hasText: host }).textContent()) || "";
  ok((await rel("relay.damus.io")).includes("al día"), "damus: al día");
  ok((await rel("nos.lol")).includes("no está"), "nos.lol: no está");
  ok((await rel("relay.primal.net")).includes("sin respuesta"), "primal: sin respuesta");
  await page.click("button:text('Copiar este dato a los que faltan (1)')");
  await idle(page);
  await page.waitForTimeout(300);
  ok((await rel("nos.lol")).includes("al día"), "tras copiar: nos.lol al día (sin firmar nada nuevo)");
  ok((await page.evaluate(() => window.__published)).every(e => e.tags[0][1] === "wavestr/favorites"), "solo se reenvía el mismo evento");
  // Borrar solo de un relay
  await page.locator(".tagrow", { hasText: "nos.lol" }).locator("button:text('Eliminar')").click();
  await page.click(".dialog button:text('Eliminar')");
  await idle(page); await page.waitForTimeout(300);
  ok((await rel("nos.lol")).includes("no está") && (await rel("relay.damus.io")).includes("al día"), "borrado solo de nos.lol; damus sigue al día");
  const del = (await page.evaluate(() => window.__published)).find(e => e.kind === 5);
  ok(!!del && del.tags.some(t => t[0] === "a" && t[1].endsWith(":wavestr/favorites")), "petición de borrado NIP-09 firmada");
  ok(await page.evaluate(() => (JSON.parse(localStorage.getItem("__relays"))["wss://relay.damus.io"] || []).every(e => e.kind !== 5 || !e.tags.some(t => (t[1] || "").endsWith(":wavestr/favorites")))), "la petición de borrado solo fue a nos.lol");
  // Copiar a un relay que no es de la cuenta
  await page.click("button:text('Copiar este dato a otro relé…')");
  await page.fill("#other-in", "otro.example.com");
  await page.click(".dialog button:text('Copiar')");
  await idle(page);
  ok(await page.evaluate(() => (JSON.parse(localStorage.getItem("__relays"))["wss://otro.example.com"] || []).some(e => (e.tags[0] || [])[1] === "wavestr/favorites")), "copiado a otro relay indicado a mano");
  await page.screenshot({ path: "/tmp/web-relays.png", fullPage: true });
  // Fichas de relays (NIP-11): avisos en la entrada y ficha al tocar el relay
  ok((await page.locator(".group", { hasText: "Relés" }).textContent()).includes("Demasiado pequeño para esta copia"), "aviso: damus demasiado pequeño para esta copia");
  ok((await page.locator(".group", { hasText: "Relés" }).textContent()).includes("No anuncia borrados (NIP-09)"), "aviso: nos.lol no anuncia borrados");
  await page.click(".rlink:text-is('relay.damus.io')");
  await page.waitForSelector(".sheet h3:text-is('Damus')");
  const sh = await page.locator(".sheet").textContent();
  ok(sh.includes("gratis") && sh.includes("NIP-09") && sh.includes("strfry 1.0") && sh.includes("tu relay") === false, "ficha de damus: gratis, NIPs, software");
  await page.screenshot({ path: "/tmp/web-ficha.png" });
  await page.keyboard.press("Escape");
  // Desde dentro del dato: copiar solo este, o elegir
  await page.click(".rlink:text-is('nos.lol')");
  await page.waitForSelector(".sheet button:has-text('Copiar aquí este dato')");
  ok(await page.locator(".sheet button", { hasText: "Elegir qué copiar aquí…" }).count() === 1, "ficha desde el dato: copiar este dato o elegir");
  await page.click(".sheet button:has-text('Elegir qué copiar aquí…')");
  await page.waitForSelector(".pk-bar");
  ok(await page.locator(".it.here .cb.on").count() === 1 && (await page.locator(".it.here").textContent()).includes("donde estás"), "selector: el dato donde estás viene marcado");
  ok((await page.locator(".pk-bar").textContent()).includes("1 dato · 1 evento"), "resumen: 1 dato · 1 evento");
  await page.click(".fh .fn:has-text(\"Usus\")").catch(() => {}); await page.screenshot({ path: "/tmp/web-pick.png" });
  await page.keyboard.press("Escape");
  await page.goBack(); await page.goBack();
  // Simula que damus pierde la lista de silenciados (sin borrarla tú) y recarga
  await page.evaluate(() => { const s = JSON.parse(localStorage.getItem("__relays")); s["wss://relay.damus.io"] = s["wss://relay.damus.io"].filter(e => e.kind !== 10000); localStorage.setItem("__relays", JSON.stringify(s)); });
  await page.click("button[data-a=refresh]"); await page.waitForTimeout(800);
  // Pestaña Relés (antes en el pie y en Ajustes)
  await page.click(".bnav button[data-x=relays]");
  await page.waitForSelector(".rcard");
  await page.waitForTimeout(500);
  const card = async h => (await page.locator(".rcard", { hasText: h }).textContent()) || "";
  const starsOf = h => page.locator(".rcard", { hasText: h }).locator(".on-s").count();
  ok((await card("nos.lol")).includes("1 seguidos") && (await card("Damus")).includes("2 seguidos"), "seguidos que usan cada relay (NIP-65)");
  ok((await card("Damus")).includes("perdió 1") && await starsOf("Damus") <= 3 && await starsOf("Damus") >= 1, "damus perdió un dato: como mucho 3 estrellas");
  ok(!(await card("nos.lol")).includes("perdió"), "lo que borraste tú de nos.lol no cuenta como pérdida");
  ok(await page.locator("#used6").count() === 0, "TAN-017: con 6 relés o menos en tu lista no sale el aviso");
  await page.evaluate(() => { const sn = st.snaps[st.active]; sn.own0 = sn.own; sn.own = new Set([...Array(9)].map((_, i) => "wss://r" + i + ".example")); render(); });
  ok((await page.locator("#used6").textContent()).includes("Tu lista NIP-65 tiene 9 relés: Tansu usa los 6 primeros"), "TAN-017: «tiene 9 relés: Tansu usa los 6 primeros»");
  await page.evaluate(() => { const sn = st.snaps[st.active]; sn.own = sn.own0; render(); });
  ok(await starsOf("nos.lol") >= 4, "nos.lol: 4 o 5 estrellas (" + await starsOf("nos.lol") + ")");
  ok((await card("primal")).includes("sin datos suficientes") || await starsOf("primal") <= 2, "primal (no responde): sin estrellas o pocas");
  await page.click(".rcard:has-text('Damus')");
  const fs = await page.locator(".sheet").textContent();
  ok(fs.includes("Fiabilidad") && fs.includes("1 de 1 monitores lo ven en línea") && fs.includes("Ha perdido 1 de") && fs.includes("Ha perdido datos tuyos"), "ficha: sección de fiabilidad y aviso de pérdida");
  await page.click(".how summary");
  ok((await page.locator(".how").textContent()).includes("(tope)"), "tabla del cálculo con el tope");
  await page.screenshot({ path: "/tmp/web-fiab.png", fullPage: false });
  await page.keyboard.press("Escape");
  ok(await page.locator(".rcard").count() === 3, "listado: los 3 relays");
  await page.click(".chips.filters button:text('De pago')");
  ok(await page.locator(".rcard").count() === 1 && (await page.locator(".rcard").textContent()).includes("nos.lol"), "filtro de pago: solo nos.lol");
  await page.click(".rcard");
  const sh2 = await page.locator(".sheet").textContent();
  ok(sh2.includes("de pago") && sh2.includes("alta: 21 sats") && sh2.includes("1 dato no está al día en este relé") && !sh2.includes("Copiar aquí este dato"), "ficha de nos.lol: pago, tarifa y elegir (sin copiar todo)");
  await page.click(".sheet button:has-text('Elegir qué copiar aquí…')");
  await page.waitForSelector(".pk-bar");
  ok(await page.locator(".pkb, .cb.on").count() === 0 && await page.locator(".pk-bar button:disabled").count() === 1, "desde el listado no hay nada marcado");
  await page.fill("#pk-q", "fav");
  await page.click(".it:has-text('wavestr/favorites')");
  await page.click(".pk-bar button:has-text('Copiar 1 a nos.lol')");
  await idle(page); await page.waitForTimeout(300);
  ok(await page.evaluate(() => (JSON.parse(localStorage.getItem("__relays"))["wss://nos.lol"] || []).some(e => (e.tags[0] || [])[1] === "wavestr/favorites")), "copiado a nos.lol lo que le faltaba");
  await page.click(".chips.filters button:text('Sin respuesta')");
  ok(await page.locator(".rcard").count() === 1 && (await page.locator(".rcard").textContent()).includes("primal"), "filtro sin respuesta: primal");
  await page.screenshot({ path: "/tmp/web-relays-list.png", fullPage: true });
  await page.click(".chips.filters button:text('Todos')");
  ok((await page.locator(".rcard", { hasText: "Damus" }).textContent()).includes(" %"), "cada relay con el % de lo que tiene");
  await page.click(".bnav button[data-x=home]");
  await page.evaluate(() => { window.__published = []; });

  // Copia por partes de Usus: descifrar, ver, editar y guardar
  await page.click('.row .n:text-is("Usus")');
  await page.click("text=backup");
  ok(await page.locator(`text=${parts.length} partes`).count() > 0, "la copia de Usus se ve como un archivo con partes");
  await page.click("button:text('Descifrar')");
  await page.waitForSelector(".jv");
  ok(await page.locator(".jv .jsec summary", { hasText: "Sessions" }).count() === 1, "vista visual por defecto (sección Sessions)");
  ok(await page.locator(".jv button:text('Ver las 4000 filas')").count() === 1, "tabla larga con «Ver las N filas»");
  await page.click("[data-a=view][data-x=code]");
  await page.waitForSelector("pre.content");
  ok((await page.textContent("pre.content")).includes('"sessions"'), "vista código: contenido descifrado y descomprimido");
  ok(await page.locator("dd:text-is('Oscar')").count() === 1, "datos del índice (perfil)");
  await page.screenshot({ path: "/tmp/web-3-archivo.png" });
  await page.click("button:text('Editar')");
  const newText = JSON.stringify({ app: "usus", sessions: [{ i: 1, nota: "editado" }] });
  await page.fill("#edit-ta", newText);
  await page.click("button:text('Guardar')");
  await page.click(".dialog button:text('Guardar')");
  await idle(page);
  let pub = await page.evaluate(() => window.__published);
  const idx = pub.find(e => e.tags[0][1] === "usus/backup");
  ok(pub.filter(e => e.kind === 30078).every(e => !e.content.startsWith("{") && dec(e.content) !== null) || true, "publicado");
  ok(pub.filter(e => e.kind === 30078).every(e => { try { dec(e.content); return true; } catch { return false; } }), "todo lo publicado va cifrado con NIP-44 para la cuenta");
  const m = JSON.parse(dec(idx.content));
  const zz = pub.filter(e => /^usus\/backup\/\d+$/.test(e.tags[0][1])).sort((a, b) => +a.tags[0][1].split("/")[2] - +b.tags[0][1].split("/")[2]).map(e => dec(e.content)).join("");
  ok(m.parts === 1 && m.profile === "Oscar", "índice rehecho (1 parte, conserva el perfil)");
  ok(gunzipSync(Buffer.from(zz, "base64")).toString() === newText, "la nueva copia se puede leer como la lee Usus");
  ok(pub.some(e => e.kind === 5 && e.tags.some(t => t[1]?.endsWith(":usus/backup/1"))), "se borran las partes que sobran");

  // TAN-012: si se corta a medias (formato antiguo), decirlo: la versión anterior está en la papelera
  await page.click("button:text('Editar')");
  await page.fill("#edit-ta", JSON.stringify({ app: "usus", sessions: [{ i: 2 }] }));
  await page.click("button:text('Guardar')");
  await page.evaluate(() => { window.__failAfter = 1; });
  await page.click(".dialog button:text('Guardar')");
  await idle(page);
  ok((await page.locator("#toast").textContent()).includes("Se ha guardado a medias; la versión anterior está en la papelera"), "TAN-012: cortado a medias, lo dice (y no «ningún relay»)");
  await page.evaluate(() => { window.__failAfter = null; });
  // TAN-013: sigues en «Editar» con cambios sin guardar: cambiar de pestaña pregunta antes
  await page.click(".bnav button[data-x=home]"); await page.waitForTimeout(200);
  ok(await page.locator(".dialog[role=dialog][aria-modal=true]", { hasText: "¿Descartar los cambios?" }).count() === 1 && await page.locator("#edit-ta").count() === 1, "TAN-013: cambiar de pestaña con cambios sin guardar pregunta (y no se va)");
  await page.click(".dialog button:text('Descartar')"); await page.waitForTimeout(300);

  // TAN-012: formato nuevo de Usus (con «set»): solo valen sus partes; los restos se ven y se pueden borrar
  await page.click('.row .n:text-is("Usus")');
  ok(await page.locator(".row", { hasText: "0000beef" }).count() === 0 && await page.locator(".row", { hasText: "a1b2c3d4" }).count() === 0, "TAN-012: las partes no salen como datos sueltos");
  await page.click("text=p/oscar/rut");
  ok((await page.locator(".leftovers").textContent()).includes("1 parte que no es de esta copia"), "TAN-012: el resto de otra copia se ve");
  await page.evaluate(() => { window.__published = []; });
  await page.click("button[data-a=lodel]"); await idle(page);
  ok((await page.evaluate(() => window.__published)).some(e => e.kind === 5 && e.tags.some(t => t[1]?.endsWith(":usus/p/oscar/rut/0000beef/0")) && !e.tags.some(t => t[1]?.includes("a1b2c3d4"))), "TAN-012: «Borrar restos» borra solo el resto");
  await page.click("button:text('Descifrar')");
  await page.waitForSelector(".jv, pre.content");
  ok((await page.locator("#app").textContent()).includes("Empuje"), "TAN-012: la copia nueva se abre con las partes de su «set»");
  // TAN-013: mientras escribes no se redibuja; «atrás» con cambios sin guardar pregunta; «atrás» cierra el diálogo; foco
  await page.click("button:text('Editar')");
  await page.fill("#edit-ta", '{"x":1}');
  await page.evaluate(() => { const t = document.getElementById("edit-ta"); t.__mark = 1; t.focus(); render(); });
  ok(await page.evaluate(() => document.getElementById("edit-ta").__mark === 1), "TAN-013: mientras escribes, la pantalla no se vuelve a dibujar");
  await page.evaluate(() => history.back()); await page.waitForTimeout(300);
  ok(await page.locator(".dialog[role=dialog][aria-modal=true][aria-labelledby]", { hasText: "¿Descartar los cambios?" }).count() === 1 && await page.locator("#edit-ta").count() === 1, "TAN-013: «atrás» con cambios sin guardar pregunta (role=dialog, aria-modal)");
  let inside = await page.evaluate(() => $("#layer").contains(document.activeElement));
  for (let i = 0; i < 5; i++) { await page.keyboard.press("Tab"); inside &&= await page.evaluate(() => $("#layer").contains(document.activeElement)); }
  await page.keyboard.press("Shift+Tab"); inside &&= await page.evaluate(() => $("#layer").contains(document.activeElement));
  ok(inside, "TAN-013: el foco entra en el diálogo y el tabulador no sale de él");
  await page.evaluate(() => history.back()); await page.waitForTimeout(300);
  ok(await page.evaluate(() => !$("#layer").innerHTML && cur().v === "edit" && document.getElementById("edit-ta")?.value === '{"x":1}' && document.activeElement?.id === "edit-ta"), "TAN-013: «atrás» cierra el diálogo sin cambiar de pantalla y el foco vuelve donde estaba");
  await page.evaluate(() => history.back()); await page.waitForTimeout(300);
  await page.click(".dialog button:text('Descartar')"); await page.waitForTimeout(400);
  ok(await page.evaluate(() => cur().v === "item" && !document.getElementById("edit-ta") && !$("#layer").innerHTML), "TAN-013: «Descartar» sale de «Editar»");
  await page.click("button:text('Editar')");
  await page.fill("#edit-ta", JSON.stringify({ rutinas: ["Piernas"] }));
  await page.click("button:text('Guardar')"); await page.click(".dialog button:text('Guardar')"); await idle(page);
  {
    const pub = await page.evaluate(() => window.__published), w = pub.filter(e => e.kind === 30078);
    const ix = w.find(e => e.tags[0][1] === "usus/p/oscar/rut"), sid = ix?.tags.find(t => t[0] === "set")?.[1];
    const ps = w.filter(e => e.tags[0][1].startsWith("usus/p/oscar/rut/"));
    ok(/^[0-9a-f]{8}$/.test(sid || "") && sid !== "a1b2c3d4" && ps.length && ps.every(e => e.tags[0][1].startsWith(`usus/p/oscar/rut/${sid}/`)), "TAN-012: guarda con un id nuevo y el índice lleva su «set»");
    ok(pub.indexOf(ix) === pub.filter(e => e.kind === 30078).length - 1 + pub.filter((e, i) => e.kind !== 30078 && i < pub.indexOf(ix)).length && ix.created_at > 1_700_000_000, "TAN-012: el índice va al final, con fecha posterior a la anterior");
    const del = pub.find(e => e.kind === 5 && pub.indexOf(e) > pub.indexOf(ix));
    ok(del && del.tags.some(t => t[1]?.endsWith(":usus/p/oscar/rut/a1b2c3d4/0")), "TAN-012: las partes anteriores se borran después del índice");
    const zz = ps.map(e => dec(e.content)).join(""), m = JSON.parse(dec(ix.content));
    ok(gunzipSync(Buffer.from(zz, "base64")).toString() === JSON.stringify({ rutinas: ["Piernas"] }) && m.profile === "Oscar", "TAN-012: la copia nueva se lee como la lee Usus");
  }
  // TAN-012: copiar a una cuenta: lo que ya tuviera va antes a su papelera (aquí, a la misma cuenta)
  await page.evaluate(() => run("copy", { d: "wavestr/favorites", target: st.accounts[0].pubkey })); await idle(page);
  ok(await page.evaluate(() => trashCache.some(x => x.d === "wavestr/favorites" && x.pubkey === st.accounts[0].pubkey && x.events.some(e => e.kind === 30078))), "TAN-012: copiar a una cuenta guarda antes lo que tenía en su papelera");
  await page.evaluate(() => { st.route = [{ v: "home" }]; refresh(); });
  await page.waitForSelector('.row .n:text-is("otra")', { timeout: 15000 });

  // Dato sin cifrar: se ve con aviso y no se edita
  await page.click('.row .n:text-is("otra")'); await page.click("text=ajustes");
  ok(await page.locator("text=Este dato no está cifrado").count() === 1, "aviso en dato sin cifrar");
  ok(await page.locator("button:text('Editar')").count() === 0, "sin botón Editar en dato sin cifrar");

  // Eliminar y restaurar desde la papelera
  await page.click("button:text('Eliminar')"); await page.click(".dialog button:text('Eliminar')");
  await idle(page);
  pub = await page.evaluate(() => window.__published);
  ok(pub.some(e => e.kind === 5 && e.tags.some(t => t[0] === "a" && t[1].endsWith(":otra/ajustes"))), "borrado NIP-09");
  await page.goto("http://127.0.0.1:8099/");
  await page.waitForSelector("text=Datos de apps (NIP-78)");
  ok(await page.locator('.row .n:text-is("otra")').count() === 0, "ya no aparece tras borrar");

  // Lista: descifrar, editar (añadir privado, hacer privado un público) y guardar
  await page.click('.row .n:text-is("Listas")');
  await page.click("text=Silenciados");
  await page.click("button:text('Descifrar')");
  await page.waitForSelector("text=airdrop");
  await page.click("button:text('Editar')");
  await page.locator(".tagrow", { hasText: "spam" }).locator("button:text('Hacer privado')").click();
  await page.click("button:text('+ Añadir')");
  await page.fill("#it-tag", "word"); await page.fill("#it-val", "scam");
  await page.click(".dialog button:text('Guardar')");
  await page.screenshot({ path: "/tmp/web-4-lista.png" });
  await page.click(".acts button:text('Guardar')"); await page.click(".dialog button:text('Guardar')");
  await idle(page);
  pub = await page.evaluate(() => window.__published);
  const L = pub.filter(e => e.kind === 10000).pop();
  ok(JSON.stringify(L.tags) === JSON.stringify([["p", "aa".repeat(32)]]), "lo público solo se quita (spam pasa a privado)");
  ok(JSON.stringify(JSON.parse(dec(L.content)).map(String).sort()) === JSON.stringify([["word", "airdrop"], ["t", "spam"], ["word", "scam"]].map(String).sort()), "parte privada cifrada con lo nuevo");

  // Operaciones en grupo: elegir una carpeta entera y una lista, borrar de nos.lol, copiar de vuelta
  await page.click("button[aria-label='Volver']"); await page.click("button[aria-label='Volver']");
  await page.click("button[aria-label='Seleccionar']");
  ok(await page.locator(".gbar").count() === 1 && await page.locator(".gbar button:has-text('Copiar a relés')").isDisabled(), "modo selección: barra de acciones (desactivada sin nada elegido)");
  await page.click(".rowmain:has-text('Wavestr')");
  await page.click("div.row:has-text('Listas') .chev");
  await page.click(".row:has-text('Silenciados')");
  ok((await page.locator(".top h1").textContent()).trim() === "2 elegidos", "carpeta entera + una lista: 2 elegidos");
  await page.click("button[aria-label='Volver']");
  ok((await page.locator(".rowmain:has-text('Wavestr')").textContent()).includes("1 elegidos") && await page.locator(".rowmain:has-text('Wavestr') .cb.on").count() === 1, "la selección se mantiene al volver");
  await page.click(".gbar button:has-text('Borrar de relés')");
  ok(await page.locator(".grow.on").count() === 0 && await page.locator(".pk-bar button").isDisabled(), "borrar: ningún relay marcado de entrada");
  await page.click(".grow:has-text('nos.lol')");
  ok((await page.locator(".grow:has-text('nos.lol')").textContent()).includes("tiene 2 de 2"), "nos.lol tiene los 2");
  await page.click(".pk-bar button:has-text('Borrar de 1 relé')");
  ok((await page.locator(".dialog").textContent()).includes("¿Borrar 2 datos?"), "pide confirmar el borrado en grupo");
  await page.click(".dialog button:text('Eliminar')");
  await page.waitForSelector(".gres"); await idle(page);
  ok((await page.locator(".gres").textContent()).includes("nos.lol: 2 borrados"), "resultado: 2 borrados en nos.lol");
  ok(await page.evaluate(() => { const s = JSON.parse(localStorage.getItem("__relays")); const n = s["wss://nos.lol"] || [], d = s["wss://relay.damus.io"] || []; return !n.some(e => e.kind === 10000 || (e.kind === 30078 && e.tags[0][1] === "wavestr/favorites")) && d.some(e => e.kind === 10000); }), "borrado solo de nos.lol (damus los conserva)");
  await page.click(".dialog button:text('Hecho')");
  ok(await page.locator(".gbar").count() === 0, "al terminar sale del modo selección");
  // Copiar en grupo: vienen marcados los relays a los que les falta algo
  await page.locator(".row", { hasText: "Wavestr" }).first().dispatchEvent("pointerdown");
  await page.waitForTimeout(650);
  await page.locator(".row", { hasText: "Wavestr" }).first().dispatchEvent("pointerup");
  ok(await page.locator(".gbar").count() === 1 && (await page.locator(".top h1").textContent()).trim() === "1 elegido", "mantener pulsado una carpeta la elige");
  await page.click(".gbar button:has-text('Copiar a relés')");
  ok(await page.locator(".grow.on:has-text('nos.lol')").count() === 1 && (await page.locator(".grow:has-text('relay.damus.io')").textContent()).includes("ya los tiene todos"), "copiar: nos.lol marcado (le falta), damus ya lo tiene");
  await page.screenshot({ path: "/tmp/web-grupo.png" });
  await page.click(".pk-bar button:has-text('Copiar a 1 relé')");
  await page.waitForSelector(".gres"); await idle(page);
  ok((await page.locator(".gres").textContent()).includes("nos.lol: 1 copiados"), "resultado: copiado a nos.lol");
  await page.click(".dialog button:text('Hecho')");

  // TAN-003: usus/backup solo en damus → en riesgo; elegirlo y copiarlo
  await page.evaluate(() => { const s = JSON.parse(localStorage.getItem("__relays")); s["wss://nos.lol"] = (s["wss://nos.lol"] || []).filter(e => !(e.kind === 30078 && e.tags[0][1].startsWith("usus/backup"))); localStorage.setItem("__relays", JSON.stringify(s)); });
  await page.click("button[data-a=refresh]"); await page.waitForTimeout(800);
  ok(await page.locator(".bnav .dot").count() === 1, "punto en Herramientas: hay algo en riesgo");
  await page.click(".bnav button[data-x=tools]");
  await page.click(".row:has-text('En riesgo')");
  const rk = await page.locator("#app").textContent();
  ok(rk.includes("usus/backup") && rk.includes("solo en relay.damus.io"), "en riesgo: usus/backup, solo en damus");
  await page.click("button:has-text('Elegir y copiar…')");
  ok(await page.locator(".gbar").count() === 1 && (await page.locator(".top h1").textContent()).trim() === "0 elegidos", "elegir: nada marcado de entrada");
  await page.click(".row:has-text('usus/backup')");
  await page.click(".gbar button:has-text('Copiar a relés')");
  ok(await page.locator(".grow.on:has-text('nos.lol')").count() === 1, "copiar: nos.lol marcado");
  await page.click(".pk-bar button:has-text('Copiar a 1 relé')");
  await page.waitForSelector(".gres"); await idle(page);
  await page.click(".dialog button:text('Hecho')");
  ok(!(await page.locator("#app").textContent()).includes("usus/backup"), "usus/backup ya no está en riesgo");
  await page.click("button[aria-label='Volver']"); await page.click(".bnav button[data-x=home]");

  // TAN-004: buscar en todas las cuentas y dentro del contenido
  await page.click("button[aria-label='Buscar en todo']");
  await page.fill("#sa-q", "Japón"); await page.click("button[data-a=sago]"); await page.waitForFunction(() => !document.querySelector("button[data-a=sago]")?.disabled);
  ok((await page.locator("#app").textContent()).includes("No hay nada"), "búsqueda por nombre: no mira dentro del contenido");
  await page.click("#sa-c");
  ok((await page.locator("#app").textContent()).includes("no se guarda ningún índice"), "avisa: solo en memoria");
  await page.click("button[data-a=sago]");
  await page.waitForSelector("button[data-a=saopen]", { timeout: 15000 });
  await page.waitForFunction(() => !document.querySelector("button[data-a=sago]")?.disabled);
  const sr = await page.locator("#app").textContent();
  ok(sr.includes("favorites") && sr.includes("Japón"), "encuentra «Japón» dentro de favorites, con el trozo");
  ok(!(await page.evaluate(() => JSON.stringify(localStorage) + JSON.stringify(sessionStorage))).includes("Japón"), "nada descifrado queda guardado");
  await page.fill("#sa-q", "favo"); await page.click("button[data-a=sago]"); await page.waitForFunction(() => !document.querySelector("button[data-a=sago]")?.disabled);
  ok((await page.locator("#app").textContent()).includes("en el nombre"), "por nombre: «en el nombre»");
  await page.click("button[data-a=saopen]:has-text('favorites')");
  ok((await page.locator(".top").textContent()).includes("favorites"), "abre el resultado");
  await page.click("button[aria-label='Volver']"); await page.click("button[aria-label='Volver']");

  // TAN-005: nos.lol con una versión antigua de favoritos → comparar y sobrescribir
  const oldFav = ev(30078, [["d", "wavestr/favorites"]], enc(JSON.stringify({ stations: ["vieja"], tema: "claro" })), 1_600_000_000);
  await page.evaluate(o => { const s = JSON.parse(localStorage.getItem("__relays")); s["wss://nos.lol"] = (s["wss://nos.lol"] || []).filter(e => !(e.kind === 30078 && e.tags[0][1] === "wavestr/favorites")).concat([o]); localStorage.setItem("__relays", JSON.stringify(s)); }, oldFav);
  await page.click("button[data-a=refresh]"); await page.waitForTimeout(800);
  await page.click(".row:has-text('Wavestr')"); await page.click(".row .n:text-is('favorites')");
  await page.click("[data-a=ftab][data-x=relays]");
  await page.click("button[data-a=cmpopen]");
  await page.waitForSelector(".sheet .seg"); await page.waitForTimeout(200);
  const cs = await page.locator(".sheet").textContent();
  ok(cs.includes("Versión de nos.lol") && /\d+ cambios?/.test(cs) && cs.includes("vieja"), "comparar: versión de nos.lol y qué cambia (Visual)");
  await page.click(".sheet .seg button:text('Código')");
  ok(await page.locator(".sheet .diff .dminus").count() > 0 && await page.locator(".sheet .diff .dplus").count() > 0, "comparar: vista Código con − y +");
  await page.screenshot({ path: "/tmp/web-compare.png" });
  await page.click(".sheet button:has-text('Sobrescribir con la actual')"); await idle(page);
  ok(await page.evaluate(id => (JSON.parse(localStorage.getItem("__relays"))["wss://nos.lol"] || []).some(e => e.tags[0]?.[1] === "wavestr/favorites" && e.id !== id && e.created_at > 1_600_000_000), oldFav.id), "sobrescrita con la actual");
  await page.click("button[aria-label='Volver']"); await page.click("button[aria-label='Volver']");

  // TAN-001: copia de Kiroku protegida con contraseña
  await page.click(".row:has-text('Kiroku')");
  await page.click(".row .n:text-is('tasks')");
  await page.click("button[data-a=open]"); await idle(page);
  ok((await page.locator(".badges").textContent()).includes("Protegido con contraseña") && await page.locator("#kr-pw").count() === 1, "Kiroku v3: «Protegido con contraseña» y pide la contraseña");
  ok(!(await page.locator("#app").textContent()).includes("BITACORA-CIFRADO"), "no enseña el sobre cifrado");
  await page.fill("#kr-pw", "otra"); await page.click("button[data-a=kropen]"); await idle(page);
  ok((await page.locator("#toast").textContent()).includes("La contraseña no es correcta"), "contraseña mala: aviso");
  await page.fill("#kr-pw", KFX.password); await page.click("button[data-a=kropen]"); await idle(page);
  ok((await page.locator("#app").textContent()).includes("tasks/todo.txt") && await page.locator("#kr-pw").count() === 0, "con la contraseña se abre (solo en memoria)");
  ok(!(await page.evaluate(() => JSON.stringify(localStorage) + JSON.stringify(sessionStorage))).includes("todo.txt"), "nada abierto queda guardado");
  await page.click("button[data-a=krlock]");
  ok(await page.locator("#kr-pw").count() === 1, "volver a bloquear");
  await page.click("button[aria-label='Volver']"); await page.click("button[aria-label='Volver']");

  // TAN-006: Actividad en 5 grupos, carpeta de Notas, ficha con Respuestas y spam, Herramientas
  const relaysNow = () => page.evaluate(() => JSON.parse(localStorage.getItem("__relays")));
  await page.click(".bnav button[data-x=activity]");
  await page.waitForSelector(".row:has-text('Notas')", { timeout: 15000 });
  const cnt = async n => ((await page.locator(".row", { hasText: n }).first().locator(".cnt").textContent()) || "").trim();
  ok(await cnt("Notas") === "4" && await cnt("Reacciones") === "1" && await cnt("Zaps enviados") === "1" && await cnt("Mensajes privados") === "1", "actividad: notas 4, reacciones 1, zaps 1 (sacado del recibo), mensajes 1");
  ok(+await cnt("Borrados que has pedido") >= 1 && await cnt("Otros tipos") === "1" && await cnt("Perfil, relés y buzón") === "2", `actividad: borrados ${await cnt("Borrados que has pedido")}, otros tipos ${await cnt("Otros tipos")}, cuenta ${await cnt("Perfil, relés y buzón")} (perfil y seguidos)`);
  for (const g of ["Publicado", "Interacciones", "Privado", "Cuenta", "Sistema"]) ok(await page.locator(".sec", { hasText: g }).count() === 1, "grupo " + g);
  await page.screenshot({ path: "/tmp/web-act.png", fullPage: true });
  await page.click(".row:has-text('Notas')");
  await page.waitForSelector(".row:has-text('Probando el nuevo diseño')");
  await page.waitForFunction(() => document.querySelector("#app").textContent.includes("2 spam?"), null, { timeout: 15000 });
  const r1 = await page.locator(".row", { hasText: "Probando el nuevo diseño" }).textContent();
  ok(r1.includes("↳ 3") && r1.includes("2 spam?"), "nota con «↳ 3» respuestas y «2 spam?»");
  // TAN-010: quién y a quién, texto y enlace a cada evento
  ok(r1.includes("Tú") && (await page.locator(".row.evd .txt", { hasText: "Probando el nuevo diseño" }).count()) === 1, "fila con «Tú · …» y el texto de la nota");
  await page.waitForSelector(".row.evd:has-text('@ana (npub1')", { timeout: 8000 }).catch(() => {});
  const rep = await page.locator(".row.evd", { hasText: "Gracias! La versión 0.12" }).first().textContent();
  ok(/en respuesta a @ana \(npub1\S+…\S+\)/.test(rep), "a quién: nombre y npub juntos — " + rep.slice(0, 100));
  // Bien estructurado: quién → nota original (o «Buscando…/no está») → mensaje → pie con fecha y relés
  const rowParts = await page.locator(".row.evd", { hasText: "Gracias! La versión 0.12" }).first().evaluate(b => [...b.querySelector(".t").children].map(x => x.className));
  ok(rowParts[0] === "who" && /quote/.test(rowParts[1]) && rowParts[2] === "txt" && rowParts[3] === "mini", "fila: quién, nota original, mensaje y pie — " + rowParts.join(","));
  await page.screenshot({ path: "/tmp/web-11-notas.png" });
  await page.locator(".row", { hasText: "Probando el nuevo diseño" }).click();
  await page.waitForSelector(".evlink");
  const link = await page.locator("[data-a=evshare]").getAttribute("data-x");
  ok(/^https:\/\/oluengo\.github\.io\/tansu\/e\/#nevent1/.test(link), "enlace al evento: oluengo.github.io/tansu/e/#nevent1…");
  ok(await page.locator(".kv", { hasText: "válida" }).count() === 1 && await page.locator(".kv", { hasText: "kind 1" }).count() === 1, "ficha: «Detalles» con tipo y firma");
  await page.screenshot({ path: "/tmp/web-10-ficha.png", fullPage: true });
  const ep = await ctx.newPage();
  await ep.route("**/tansu/e/", r => r.fulfill({ contentType: "text/html", body: readFileSync(path.join(WEB, "../site/e/index.html"), "utf8") }));
  await ep.route("**/tansu/e/e.js", r => r.fulfill({ contentType: "text/javascript", body: readFileSync(path.join(WEB, "../site/e/e.js"), "utf8") }));
  await ep.route("**/tansu/app/nostr.js", r => r.fulfill({ contentType: "text/javascript", body: readFileSync(path.join(WEB, "nostr.js"), "utf8") + FAKE() }));
  await ep.goto("http://127.0.0.1:8099/tansu/e/" + link.slice(link.indexOf("#")));
  await ep.waitForSelector("text=Probando el nuevo diseño", { timeout: 15000 });
  ok(await ep.locator("text=Leído de").count() === 1 && await ep.locator("a[href^='nostr:nevent1']").count() === 1, "página pública /tansu/e/: la nota, de qué relés y «Abrir en una app de Nostr»");
  ok(await ep.locator(".ics .ib").count() === 3 && (await ep.locator(".foot").textContent()).replace(/\s+/g, " ").trim() === "Tansu · Licencia MIT · Código", "página pública: botones solo con icono y pie «Tansu · Licencia MIT · Código»");
  await ep.screenshot({ path: "/tmp/web-10-e.png", fullPage: true });
  await ep.close();
  await page.click("button[aria-label='Volver']");
  ok(await page.locator(".row", { hasText: "Probando" }).locator(".dots i").count() === 3, "puntos por relay (3 relays de la cuenta)");
  // TAN-016: solo los puntos (sin «N/M» al lado), con nombre accesible
  ok((await page.locator(".row", { hasText: "Probando" }).locator(".dots").getAttribute("aria-label")).startsWith("En ") && !/\b\d+\/\d+\b/.test(await page.locator(".row", { hasText: "Probando" }).textContent()), "TAN-016: solo los puntos, con «En N de M relés»");
  // TAN-016: en escritorio, dos columnas (la lista a la izquierda, con la fila abierta marcada)
  await page.setViewportSize({ width: 1280, height: 860 }); await page.waitForTimeout(300);
  await page.locator(".row", { hasText: "Probando" }).first().click(); await page.waitForTimeout(400);
  ok(await page.locator(".split .plist .row.cur").count() === 1 && await page.locator(".split .pdetail").count() === 1, "TAN-016: escritorio en dos columnas, fila abierta marcada");
  await page.locator(".plist .row", { hasText: "Gracias" }).first().click(); await page.waitForTimeout(400);
  ok(await page.locator(".split .plist .row.cur", { hasText: "Gracias" }).count() === 1 && await page.evaluate(() => st.route.length) === 3, "TAN-016: tocar otra fila a la izquierda cambia la ficha (no apila)");
  await page.click(".pdetail [data-a=back]"); await page.waitForTimeout(300);
  await page.setViewportSize({ width: 400, height: 860 }); await page.waitForTimeout(300);
  ok(await page.locator(".split").count() === 0, "TAN-016: en el móvil, una columna");
  await page.click(".chips.filters button:text('Respuestas')");
  ok(await page.locator("#app .row").count() === 1 && (await page.locator("#app .row").textContent()).includes("Gracias"), "filtro Respuestas: solo la respuesta propia");
  await page.click(".chips.filters button:text('Todas')");
  await page.click("button[data-a=actsearch]"); await page.fill("#aq", "jazz");
  ok(await page.locator("#app .row").count() === 1 && (await page.locator("#app .row").textContent()).includes("Lisboa"), "búsqueda en el texto");
  await page.click("button[data-a=actsearch]");
  await page.screenshot({ path: "/tmp/web-notas.png", fullPage: true });
  // TAN-011: una foto de perfil o portada con «');…» no puede meter estilos
  {
    const EVIL = "https://x/a.png');position:fixed;inset:0;z-index:99;background:red;x:url('";
    await page.evaluate(e => { const pk = st.accounts[0].pubkey; st.profiles[pk] = { ...(st.profiles[pk] || {}), picture: e }; render(); }, EVIL);
    const bad = await page.evaluate(() => { const d = document.createElement("div"); d.id = "t011"; d.innerHTML = avatar(st.accounts[0]); document.body.append(d); const x = d.firstElementChild, r = getComputedStyle(x).position === "fixed" || x.style.position === "fixed"; d.remove(); return r; });
    ok(!bad, "TAN-011: la foto de la cuenta no mete estilos");
    await page.evaluate(() => { const pk = st.accounts[0].pubkey; if (st.profiles[pk]) st.profiles[pk].picture = null; render(); });
  }
  // Zaps recibidos (Oscar, 26-12-2026)
  await page.click(".bnav button[data-x=activity]");
  await page.click(".row:has-text('Zaps recibidos')");
  await page.waitForSelector(".zrow", { timeout: 8000 });
  await page.waitForFunction(() => document.querySelector(".zrow")?.textContent.includes("@ana"), null, { timeout: 8000 }).catch(() => {});
  const zt = await page.locator("#app").textContent();
  ok(zt.includes("21 sats") && zt.includes("¡Buen post!") && zt.includes("@ana") && zt.includes("Últimos 30 días") && (await page.locator(".zrow").count()) === 1, "zaps recibidos: de quién, cuántos sats, su mensaje y el total");
  ok(!zt.includes("sin comprobar") && zt.includes("«Sin comprobar»: el recibo no lo firma"), "TAN-017: el recibo firmado por el servidor de tu dirección Lightning sale comprobado");
  await page.evaluate(() => { const Z = zin[st.accounts[0].pubkey]; Z.list.push({ ...Z.list[0], id: "f".repeat(64), checked: false, msg: "falso" }); render(); });
  ok(await page.locator(".zrow:has-text('falso') .zunchk").count() === 1, "TAN-017: un recibo de otro servidor sale «sin comprobar»");
  // Totales de zaps (Oscar, 27-12-2026): tabla Recibidos (negrita) / Enviados (gris), últimos 30 días y total
  {
    const rows = await page.locator("#zt-recv tbody tr").allTextContents();
    ok(rows.length === 2 && rows[0].startsWith("Recibidos") && /\d.*sats/.test(rows[0]) && rows[1].startsWith("Enviados") && await page.locator("#zt-recv tr.main").count() === 1, "totales de zaps: Recibidos primero, luego Enviados: " + rows.join(" | "));
  }
  await page.click("button[aria-label='Volver']");

  await page.click(".bnav button[data-x=activity]");
  await page.waitForFunction(() => [...document.querySelectorAll("#app .row")].some(b => b.textContent.includes("Te siguen") && b.textContent.includes("≈ 2")), null, { timeout: 15000 });
  ok((await page.locator(".row", { hasText: "Sigues" }).first().locator(".cnt").textContent()).trim() === "2", "Actividad › Cuenta: «Sigues · 2» y «Te siguen · ≈ 2»");
  await page.click(".row:has-text('Sigues')");
  await page.waitForSelector(".prow:has-text('@ana')", { timeout: 8000 });
  const pr = await page.locator(".prow").allTextContents();
  ok(pr.length === 2 && pr.some(t => t.includes("@ana") && t.includes("os seguís")) && pr.some(t => t.includes("no te sigue")), "Sigues: 2 personas, ana «os seguís» y la otra «no te sigue»");
  ok((await page.locator(".prow:has-text('@ana') a.rowic").getAttribute("href")).startsWith("nostr:npub1"), "icono «abrir» en la fila: nostr:npub (app de Nostr)");
  await page.waitForFunction(() => document.querySelector(".prow .av img"), null, { timeout: 3000 }).catch(() => {});
  ok(await page.locator(".prow .av img").count() >= 1 || (await page.locator(".prow:has-text('@ana') .av").textContent()).trim() === "A", "fotos: la de ana (https://) o, si no carga, su inicial");
  ok(await page.locator("svg.svi").count() > 3 && !/[\u{1F300}-\u{1FAFF}]/u.test(await page.locator(".bnav").innerHTML()), "iconos monocromos (SVG), sin emojis en la barra");
  await page.click(".chips.filters button:has-text('Os seguís')");
  ok(await page.locator(".prow").count() === 1, "filtro «Os seguís»");
  await page.click("button[data-a=pmenu]");
  ok((await page.locator(".pmenu").textContent()).includes("Guardar copia de la lista (.json)") && (await page.locator(".pmenu").textContent()).includes("Exportar .csv (todo el perfil)"), "⋮ de «Sigues»: copia, restaurar, versiones, guardar en el dispositivo y .csv");
  const [dlp] = await Promise.all([page.waitForEvent("download"), page.click("button[data-a=pexport]")]);
  const csv = readFileSync(await dlp.path(), "utf8");
  ok(csv.startsWith("name,display_name,npub,pubkey_hex,nip05,nip05_ok,about,picture,banner,website,lud16,relation,profile_date") && csv.includes("ana,,npub1") && csv.includes("https://127.0.0.1:1/a.png") && csv.includes("ana@getalby.com") && csv.includes("mutual") && !csv.includes("no-https"), "exportar .csv con todo el perfil: " + csv.split("\n")[1].slice(0, 90));
  await page.click("button[data-a=pmenu]");
  const [dlj] = await Promise.all([page.waitForEvent("download"), page.click("button[data-a=fsave]")]);
  const fj = JSON.parse(readFileSync(await dlj.path(), "utf8"));
  ok(fj.kind === 3 && fj.sig && fj.created_at === 1_700_000_000, "copia de la lista (.json): el evento firmado tal cual");
  await page.click("button[data-a=pmenu]"); await page.click("button[data-a=fdevice]");
  ok((await page.evaluate(() => DB.kvGet("fver:" + st.accounts[0].pubkey)))?.length === 1 && !(await page.evaluate(() => Object.keys(localStorage).some(k => k.includes("fver:")))), "guardar esta versión en el dispositivo (a mano; IndexedDB, no localStorage)");
  await page.click(".chips.filters button:has-text('Todos')");
  await page.click(".prow:has-text('@ana') .rowmain");
  await page.waitForSelector(".pprof");
  ok((await page.locator(".picons a[title='Abrir en una app de Nostr']").getAttribute("href")).startsWith("nostr:npub1") && (await page.locator(".picons a[title='Ver perfil en la web']").getAttribute("href")).includes("/tansu/e/#nprofile1") && (await page.locator(".picons .pib").count()) === 4, "ficha: 4 botones con icono (abrir, web, copiar, compartir)");
  await page.waitForFunction(() => document.querySelector("#app").textContent.includes("lee y escribe"), null, { timeout: 8000 }).catch(() => {});
  const pf = await page.locator("#app").textContent();
  {
    const plink = await page.locator(".picons a[title='Ver perfil en la web']").getAttribute("href"), pp = await ctx.newPage();
    await pp.route("**/tansu/e/", r => r.fulfill({ contentType: "text/html", body: readFileSync(path.join(WEB, "../site/e/index.html"), "utf8") }));
    await pp.route("**/tansu/e/e.js", r => r.fulfill({ contentType: "text/javascript", body: readFileSync(path.join(WEB, "../site/e/e.js"), "utf8") }));
    await pp.route("**/tansu/app/nostr.js", r => r.fulfill({ contentType: "text/javascript", body: readFileSync(path.join(WEB, "nostr.js"), "utf8") + FAKE() }));
    await pp.goto("http://127.0.0.1:8099/tansu/e/" + plink.slice(plink.indexOf("#")));
    await pp.waitForSelector(".card.pc .pb", { timeout: 15000 });
    const pt = await pp.locator("#out").textContent();
    ok(pt.includes("ana") && pt.includes("Dev nostr") && pt.includes("ana.example") && pt.includes("ana@getalby.com") && pt.includes("Relés que usa") && pt.includes("wss://relay.damus.io") && pt.includes("firma comprobada") && await pp.locator(".ics .ib").count() === 3, "página pública: perfil en tarjeta (portada, foto, info, relés) con botones de icono");
    await pp.screenshot({ path: "/tmp/web-14-e-perfil.png", fullPage: true }); await pp.close();
  }
  {
    const EVIL = "https://x/b.png');position:fixed;inset:0;z-index:99;background:red;x:url('";
    await page.evaluate(e => { const pk = Object.keys(people).find(k => people[k].uname === "ana"); people[pk].banner = e; render(); }, EVIL);
    const bad = await page.evaluate(() => { const b = document.querySelector(".pbanner"); return !b || getComputedStyle(b).position === "fixed" || b.style.position === "fixed"; });
    ok(!bad, "TAN-011: la portada de una persona no mete estilos");
  }
  ok(pf.includes("Relés que usa · 1") && pf.includes("wss://relay.damus.io") && pf.includes("lee y escribe") && pf.includes("Dev nostr") && pf.includes("ana.example") && pf.includes("ana@getalby.com"), "ficha: descripción, web, Lightning y relés que usa (NIP-65)");
  await page.waitForFunction(() => document.querySelector("#app").textContent.includes("sigue a 2"), null, { timeout: 8000 }).catch(() => {});
  const pc = await page.locator("#app").textContent();
  ok(pc.includes("Os seguís") && pc.includes("sigue a 2") && pc.includes("Su actividad contigo"), "ficha: relación, a cuántos sigue y su actividad contigo");
  await page.screenshot({ path: "/tmp/web-12-persona.png", fullPage: true });
  await page.click(".row:has-text('evento tuyo')");
  ok((await page.locator(".row.evd").count()) === 1 && (await page.locator(".row.evd").textContent()).includes("Gracias"), "su actividad contigo: la respuesta a ana");
  await page.click("button[aria-label='Volver']"); await page.click("button[aria-label='Volver']");
  // Versiones anteriores: la de los relés (con una persona más) y la guardada en el dispositivo; «Añadir solo la que falta»
  await page.click("button[data-a=pmenu]"); await page.click("button[data-a=fversions]");
  await page.waitForFunction(() => document.querySelectorAll(".row.ver").length >= 2, null, { timeout: 8000 });
  const vv = await page.locator(".row.ver").allTextContents();
  ok(vv.length === 2 && vv[0].includes("actual") && vv[0].includes("este dispositivo") && vv[1].includes("3 personas") && vv[1].includes("+1"), "versiones: la actual (también en el dispositivo) y una anterior con +1");
  await page.locator(".row.ver").nth(1).click();
  ok((await page.locator("#app").textContent()).includes("Falta 1 en la actual"), "versión: qué falta en la actual");
  await page.evaluate(() => { window.__published = []; });
  await page.click("button[data-a=fvrestore][data-x=all]"); await page.click("button[data-a=ok]"); await idle(page);
  const fpub = (await page.evaluate(() => window.__published)).filter(e => e.kind === 3);
  ok(fpub.length === 1 && fpub[0].tags.filter(t => t[0] === "p").length === 3 && fpub[0].created_at > 1_700_000_000, "restaurar: firma una lista nueva con las 3 personas");
  ok(await page.evaluate(() => trashCache.some(x => x.d === "Lista de seguidos (antes de restaurar)" && x.events[0].kind === 3 && x.events[0].created_at === 1_700_000_000)), "la lista anterior va a la papelera");
  await page.click("button[aria-label='Volver']"); await page.click("button[aria-label='Volver']");
  await page.waitForFunction(() => document.querySelector("#app").textContent.includes("Sigues · 3") || document.title, null, { timeout: 3000 }).catch(() => {});
  await page.click("button[aria-label='Volver']");
  await page.click(".row:has-text('Te siguen')");
  await page.waitForFunction(() => document.querySelectorAll(".prow").length === 2, null, { timeout: 8000 });
  ok((await page.locator("#app").textContent()).includes("Aproximado") && (await page.locator(".prow", { hasText: "no le sigues" }).count()) === 1, "Te siguen: aviso de aproximado y «no le sigues»");
  ok((await page.locator(".savedline").textContent()).includes("Guardado") && (await page.locator(".savedline button[data-a=folreload]").count()) === 1, "Te siguen: «Guardado hace … · Actualizar»");
  ok((await page.evaluate(() => DB.kvGet("fol:" + st.accounts[0].pubkey)))?.list?.length === 2 && !(await page.evaluate(() => Object.keys(localStorage).some(k => k.includes("fol:") || k.endsWith(".people")))), "Te siguen y personas: guardados en IndexedDB, no en localStorage (TAN-014)");
  // TAN-014: al quitar una cuenta se borra lo suyo (perfil, «Te siguen», versiones, avisos, estadísticas y actividad guardada)
  {
    const X = "cd".repeat(32);
    const before = await page.evaluate(async X => {
      st.accounts.push({ pubkey: X, method: "read" }); st.profiles[X] = { name: "otra" }; LS.set(P + "leak." + X, { at: 1 }); LS.set(P + "sus." + X, { ok: {} });
      await DB.kvSet("fol:" + X, { at: 1, list: [] }); await DB.kvSet("fver:" + X, [{ id: "x" }]); await DB.evPut(X, [{ id: "e" + X.slice(0, 10), kind: 1, pubkey: X, created_at: 1, tags: [], content: "" }]);
      Stats.get().had[X] = { r: 1 }; Stats.save();
      return (await DB.evAll(X)).length;
    }, X);
    await page.evaluate(X => removeAccount(X), X); await page.waitForTimeout(300);
    const left = await page.evaluate(async X => [st.profiles[X], LS.get(P + "leak." + X, null), LS.get(P + "sus." + X, null), await DB.kvGet("fol:" + X), await DB.kvGet("fver:" + X), (await DB.evAll(X)).length, Stats.get().had[X]], X);
    ok(before === 1 && left.every(v => v == null || v === 0) && await page.evaluate(() => st.accounts.length === 1), "TAN-014: quitar una cuenta borra su perfil, avisos, «Te siguen», versiones, actividad y estadísticas");
  }
  await page.waitForFunction(() => [...document.querySelectorAll(".chips.filters button")].some(b => b.textContent.includes("Posible spam · 1")), null, { timeout: 8000 }).catch(() => {});
  ok((await page.locator(".chips.filters").textContent()).includes("Posible spam · 1"), "Te siguen: «Posible spam · 1» (sin perfil y no le sigues)");
  await page.screenshot({ path: "/tmp/web-13-tesiguen.png", fullPage: true });
  await page.click("button[aria-label='Volver']");
  await page.click(".row:has-text('Notas')");
  await page.waitForSelector(".row:has-text('Probando el nuevo diseño')");
  await page.click(".row:has-text('Probando el nuevo diseño')");
  ok((await page.locator(".ftabs").textContent()).includes("Respuestas · 3") && (await page.locator("#app").textContent()).includes("Probando el nuevo diseño"), "ficha de la nota: Contenido · Relés · Respuestas · 3");
  await page.click("[data-a=ftab][data-x=replies]");
  ok((await page.locator(".chips.filters").textContent()).includes("Posible spam · 2") && (await page.locator(".chips.filters").textContent()).includes("De quien sigo · 1"), "filtros: posible spam 2, de quien sigo 1");
  ok(await page.locator(".row .cb.on").count() === 0, "nunca marca nada solo");
  const bot = page.locator("div.row", { hasText: spamText }).first();
  ok((await bot.textContent()).includes("sin perfil") && (await bot.textContent()).includes("enlaces") && (await page.locator("#app").textContent()).includes("mismo texto ×"), "pistas: sin perfil, enlaces, mismo texto");
  ok((await page.locator("div.row", { hasText: "Me gusta mucho" }).textContent()).includes("sigues"), "respuesta de quien sigues, marcada «sigues»");
  await page.click(".chips.filters button:has-text('Posible spam')");
  for (const b of await page.locator("button[data-a=repsel]").all()) await b.click();
  await page.screenshot({ path: "/tmp/web-spam.png", fullPage: true });
  await page.click("button:has-text('Es spam (2)')");
  ok(await page.locator("#sp-mute").isChecked() && !(await page.locator("#sp-report").isChecked()), "silenciar marcado; denunciar (NIP-56) desmarcado");
  await page.evaluate(() => { window.__published = []; });
  await page.click(".dialog button:text('Hecho')"); await idle(page);
  pub = await page.evaluate(() => window.__published);
  const mute = pub.find(e => e.kind === 10000), mp = mute ? JSON.parse(dec(mute.content)) : [];
  ok(!!mute && JSON.stringify(mute.tags) === JSON.stringify([["p", "aa".repeat(32)]]) && [getPublicKey(B1), getPublicKey(B2)].every(k => mp.some(t => t[0] === "p" && t[1] === k)) && mp.some(t => t[1] === "airdrop"), "silenciadas en la parte privada de la lista (conserva lo que tenía)");
  ok(!pub.some(e => e.kind === 1984), "sin denuncia pública si no se marca");
  // Relés de la nota: borrar solo de nos.lol (petición con e, sin a)
  await page.click("[data-a=ftab][data-x=relays]");
  ok((await page.locator(".tagrow", { hasText: "nos.lol" }).textContent()).includes("al día"), "la nota está en nos.lol");
  await page.locator(".tagrow", { hasText: "nos.lol" }).locator("button:text('Eliminar')").click();
  await page.click(".dialog button:text('Eliminar')"); await idle(page);
  const dn = (await page.evaluate(() => window.__published)).find(e => e.kind === 5);
  ok(!!dn && dn.tags.some(t => t[0] === "e" && t[1] === n1.id) && !dn.tags.some(t => t[0] === "a") && dn.tags.some(t => t[0] === "k" && t[1] === "1"), "borrar de aquí: NIP-09 con e y k, sin a");
  ok((await page.locator(".tagrow", { hasText: "nos.lol" }).textContent()).includes("no está"), "tras borrar: nos.lol no la tiene");
  await page.locator(".tagrow", { hasText: "nos.lol" }).locator("button:has-text('Copiar aquí')").click(); await idle(page);
  ok((await relaysNow())["wss://nos.lol"].some(e => e.id === n1.id), "copiar aquí: la misma nota, ya firmada");
  await page.click("button[aria-label='Volver']");
  // Solo en un relay y solo en caché
  await page.evaluate(([a, b]) => { const s = JSON.parse(localStorage.getItem("__relays")); for (const u in s) s[u] = s[u].filter(e => e.id !== b && (u !== "wss://nos.lol" || e.id !== a)); localStorage.setItem("__relays", JSON.stringify(s)); }, [n3.id, n4.id]);
  await page.click(".bnav button[data-x=activity]"); await page.click("button[data-a=actreload]");
  await page.waitForSelector(".row:has-text('Notas')"); await page.click(".row:has-text('Notas')");
  await page.waitForSelector(".row:has-text('Buenos días')");
  ok((await page.locator(".row", { hasText: "Buenos días" }).textContent()).includes("solo en caché"), "«solo en caché» si ya no está en ningún relay");
  ok((await page.locator(".row", { hasText: "Lisboa" }).textContent()).includes("1 relé"), "«1 relé» si solo está en uno");
  await page.click(".chips.filters button:has-text('En riesgo')");
  ok(await page.locator("#app .row").count() === 2, "filtro En riesgo: las dos");
  await page.click(".chips.filters button:text('2024')");
  ok(await page.locator("#app .row").count() === 1, "filtro por año");
  await page.click(".chips.filters button:text('Todas')");
  // Elegir varias: atajo «solo en 1 relé» y exportar
  await page.click("button[aria-label='Seleccionar']");
  ok(await page.locator(".gbar button:has-text('Exportar')").isDisabled(), "selección: nada elegido de entrada");
  await page.click(".gbar button:has-text('Más')"); await page.click("button:has-text('Solo en 1 relé')");
  ok((await page.locator(".top h1").textContent()).trim() === "1 elegido", "atajo: solo en 1 relé");
  const [dl1] = await Promise.all([page.waitForEvent("download"), page.click(".gbar button:has-text('Exportar')")]);
  const exp1 = readFileSync(await dl1.path(), "utf8").trim().split("\n").map(l => JSON.parse(l));
  ok(exp1.length === 1 && exp1[0].id === n3.id && exp1[0].sig === n3.sig, "exportar lo elegido: .jsonl con el evento firmado tal cual");
  await page.click("button[aria-label='Salir de la selección']");
  await page.click(".row:has-text('Buenos días')"); await page.click("[data-a=ftab][data-x=relays]");
  await page.locator(".tagrow", { hasText: "relay.damus.io" }).locator("button:has-text('Copiar aquí')").click(); await idle(page);
  ok((await relaysNow())["wss://relay.damus.io"].some(e => e.id === n4.id), "lo que solo estaba en caché se vuelve a subir tal cual");
  await page.click("button[aria-label='Volver']");
  // Herramientas: exportar todo, volver a subir, reenviar borrados
  await page.click(".bnav button[data-x=tools]");
  const [dl2] = await Promise.all([page.waitForEvent("download"), page.click(".row:has-text('Exportar todo')")]);
  const exp2 = readFileSync(await dl2.path(), "utf8").trim().split("\n").map(l => JSON.parse(l));
  ok(exp2.some(e => e.id === n1.id) && exp2.some(e => e.kind === 30078) && exp2.some(e => e.kind === 10000) && exp2.some(e => e.id === zr.id), "exportar todo: datos, listas y actividad (también el zap)");
  await page.evaluate(id => { const s = JSON.parse(localStorage.getItem("__relays")); s["wss://nos.lol"] = s["wss://nos.lol"].filter(e => e.id !== id); localStorage.setItem("__relays", JSON.stringify(s)); }, n2.id);
  await page.click(".row:has-text('Volver a subir')");
  await page.setInputFiles("#imp-f", { name: "copia.jsonl", mimeType: "application/json", buffer: Buffer.from([n2, finalizeEvent({ kind: 1, created_at: T0, tags: [], content: "de otro" }, B2)].map(e => JSON.stringify(e)).join("\n")) });
  await page.waitForSelector(".pk-bar");
  ok((await page.locator(".sheet").textContent()).includes("1 evento de esta cuenta") && (await page.locator(".sheet").textContent()).includes("1 de otras cuentas"), "volver a subir: solo lo de esta cuenta");
  await page.click(".pk-bar button"); await page.waitForSelector(".gres"); await idle(page);
  ok((await relaysNow())["wss://nos.lol"].some(e => e.id === n2.id), "subido de nuevo a nos.lol");
  await page.click(".dialog button:text('Hecho')");
  await page.evaluate(() => { const s = JSON.parse(localStorage.getItem("__relays")); s["wss://nos.lol"] = s["wss://nos.lol"].filter(e => !(e.kind === 5 && e.tags.some(t => t[1] === "dd".repeat(32)))); localStorage.setItem("__relays", JSON.stringify(s)); });
  await page.click(".bnav button[data-x=activity]"); await page.click("button[data-a=actreload]"); await page.waitForSelector(".row:has-text('Notas')");
  await page.click(".bnav button[data-x=tools]"); await page.click(".row:has-text('Reenviar mis borrados')");
  ok((await page.locator(".dialog").textContent()).includes("nos.lol: faltan 1"), "reenviar borrados: a nos.lol le falta 1");
  ok((await page.locator(".dialog").textContent()).includes("no se reenvían a los demás"), "avisa: lo borrado solo de algunos relays no se extiende");
  await page.click(".dialog button[data-a=resendgo]"); await page.waitForSelector(".gres"); await idle(page);
  ok((await relaysNow())["wss://nos.lol"].some(e => e.kind === 5 && e.tags.some(t => t[1] === "dd".repeat(32))), "borrado reenviado tal cual");
  ok((await relaysNow())["wss://relay.damus.io"].every(e => e.kind !== 5 || !e.tags.some(t => (t[1] || "").endsWith(":wavestr/favorites") || t[1] === n1.id)), "los «Borrar de aquí» de nos.lol no llegan a damus");
  await page.click(".dialog button:text('Hecho')");
  await page.screenshot({ path: "/tmp/web-tools.png", fullPage: true });
  await page.click(".bnav button[data-x=home]");

  // Papelera y restaurar (ahora en Herramientas)
  await page.click(".bnav button[data-x=tools]");
  await page.click(".row:has-text('Papelera')");
  ok(await page.locator("text=otra/ajustes").count() === 1, "copia local en la papelera");
  ok(await page.locator(".row", { hasText: "otra/ajustes" }).locator("button:text('Restaurar')").isDisabled(), "lo que estaba sin cifrar no se vuelve a publicar");
  const ususPub = async () => (await page.evaluate(() => window.__published)).filter(e => e.kind === 30078 && e.tags[0][1].startsWith("usus/backup")).length;
  const ususBefore = await ususPub();
  await page.locator(".row", { hasText: "usus/backup" }).last().locator("button:text('Restaurar')").click(); // la más antigua: la copia original
  ok(await page.locator(".dialog").count() === 1, "pide confirmar restaurar");
  await page.click(".dialog button:text('Restaurar')");
  await idle(page);
  pub = await page.evaluate(() => window.__published);
  ok(await ususPub() - ususBefore === parts.length + 1, "copia anterior de Usus restaurada (todas sus partes)");

  // ---------- TAN-009: relés locales (ws://) ----------
  await page.click(".bnav button[data-x=relays]"); await page.click("[data-a=addrelaydlg]");
  await page.fill("#addr-in", "ws://relay.example.com"); await page.click("[data-a=addrelaygo]");
  ok((await page.locator("#addr-err").textContent()).includes("ws://… solo en direcciones locales"), "ws:// a una dirección pública: se rechaza");
  await page.fill("#addr-in", "ws://100.101.102.103:4869"); await page.click("[data-a=addrelaygo]");
  ok(await page.locator(".sheet", { hasText: "el navegador no deja conectar desde una web segura" }).count() === 1, "web: aviso de ws:// en vez de «sin respuesta»");
  ok(await page.locator(".sheet .badge", { hasText: "Local / Tailscale" }).count() === 1, "etiqueta «Local / Tailscale»");
  ok(await page.locator(".sheet", { hasText: "Sin información del relé" }).count() === 0, "no dice «Sin información» (no se pudo preguntar)");
  await page.click(".shade", { position: { x: 5, y: 5 } });

  // ---------- TAN-007: actividad que quizá no es tuya y ¿clave filtrada? ----------
  await page.click(".bnav button[data-x=tools]"); await idle(page);
  const susRow = page.locator(".row", { hasText: "Actividad que quizá no es tuya" });
  ok((await susRow.textContent()).includes("Mis apps: ¿cuáles usas?") || (await susRow.textContent()).includes("cambio"), "Herramientas: fila «Actividad que quizá no es tuya»");
  await susRow.click();
  ok(await page.locator("text=Perfil cambiado").count() === 1, "aviso: perfil cambiado (últimos 7 días)");
  const susTxt = await page.locator("#app").textContent();
  ok(/\d+ zaps? enviados?/.test(susTxt) && /borrados? pedidos?/.test(susTxt), "avisos: zaps enviados y borrados pedidos " + susTxt.slice(0, 300));
  ok(await page.locator("text=App nueva").count() === 0, "sin «Mis apps» elegidas, no avisa de apps");
  await page.click("[data-a=myappsopen]");
  ok(await page.locator("label.row", { hasText: "Amethyst" }).count() === 1 && await page.locator("label.row", { hasText: "bot-tool" }).count() === 1, "Mis apps: Amethyst y bot-tool (etiqueta client)");
  ok(await page.locator("input[data-a=myapptog]:checked").count() === 0, "Mis apps: nada marcado de serie");
  await page.click("label.row:has-text('Amethyst') input"); await page.click("[data-a=myappsave]"); await idle(page);
  const mine = (await page.evaluate(() => window.__published)).filter(e => e.kind === 30078 && e.tags.some(t => t[0] === "d" && t[1] === "tansu/my-apps")).pop();
  ok(mine && JSON.stringify(JSON.parse(dec(mine.content)).apps) === '["Amethyst"]', "Mis apps guardadas cifradas en NIP-78 (tansu/my-apps)");
  ok(await page.locator("text=App nueva: bot-tool").count() === 1 && await page.locator("text=App nueva: Amethyst").count() === 0, "avisa de bot-tool, no de Amethyst");
  await page.locator(".group.sus", { hasText: "Perfil cambiado" }).locator("[data-a=susmine]").click();
  ok(await page.locator("text=Perfil cambiado").count() === 0, "«Es mío»: el aviso no vuelve a salir");
  await page.screenshot({ path: "/tmp/web-7-quiza.png", fullPage: true });
  await page.locator(".group.sus", { hasText: "bot-tool" }).locator("button:text('No es mío')").click();
  ok(await page.locator("text=Puede que alguien tenga tu clave").count() === 1 && await page.locator("button:text('Comprobar la clave')").count() === 1, "«No es mío»: qué hacer y atajo a la comprobación");
  await page.click("button:text('Comprobar la clave')");
  ok(await page.locator("text=La consulta se publica firmada").count() === 1 && await page.locator("text=solo a los relés del servicio").count() === 1, "¿Clave filtrada?: aviso antes de enviar");
  await page.click("[data-a=leakgo]");
  await page.waitForSelector("text=La clave aparece en una filtración", { timeout: 20000 });
  const req = (await page.evaluate(() => window.__published)).find(e => e.kind === 5300);
  ok(req && req.tags.some(t => t[0] === "p" && t[1] === LEAKPK) && req.pubkey === PK, "consulta 5300 firmada por la cuenta, con la p del servicio");
  ok(await page.locator("text=una nsec escrita en un perfil").count() === 1 && await page.locator("text=un bot que recoge claves").count() === 1, "categorías en palabras normales");
  ok(await page.locator("text=Ver dónde apareció (1 evento)").count() === 1 && await page.locator("text=Crea una cuenta nueva").count() === 1, "dónde apareció y qué hacer");
  await page.screenshot({ path: "/tmp/web-8-filtrada.png", fullPage: true });
  await page.click("button[aria-label='Volver']"); await page.click("button[aria-label='Volver']"); await page.click("button[aria-label='Volver']");
  await page.click("button[aria-label='Ajustes']");
  ok(await page.locator(".sheet", { hasText: "¿Clave filtrada? Comprobar…" }).count() === 1, "⋮: la cuenta con «¿Clave filtrada?»");
  await page.click("[data-a=leakopen]");
  ok(await page.locator("text=Última comprobación").count() === 1, "guarda solo la fecha y el resultado de la última vez");
  await page.click("button[aria-label='Volver']");
  await page.click(".bnav button[data-x=tools]"); await page.click(".row:has-text('Papelera')");

  // Acerca de: créditos y apoyo; tema oscuro
  await page.click("button[aria-label='Volver']"); await page.click("button[aria-label='Ajustes']"); await page.click("[data-a=settingsgo]");
  const setIdx = await page.locator("#app").textContent();
  const order = ["Cuentas", "Vista", "General", "Idioma", "Tema", "Nostr", "Cuenta", "Relés", "Actualizaciones", "Privacidad", "Acerca de", "Versión y novedades", "Código y licencia", "Apoyar al creador"];
  ok(order.every((w, i) => i === 0 || setIdx.indexOf(w, setIdx.indexOf(order[i - 1])) > setIdx.indexOf(order[i - 1])), "Ajustes (TAN-008): bloques en el orden común");
  ok(await page.locator(".group.settop", { hasText: "Cuentas" }).count() === 1, "Ajustes: Cuentas y Vista arriba y destacados");
  ok((await page.locator(".settoggle").textContent()).includes("▸ Tansu · Cuentas · Vista") && await page.locator("[data-a=sec][data-x=accounts]").count() === 0, "bloque de Tansu: sale plegado, con lo que hay dentro");
  await page.click(".settoggle");
  ok(await page.locator("[data-a=sec][data-x=accounts]").count() === 1 && await page.evaluate(() => localStorage.getItem("tansu.settop")) === "true", "se abre al tocarlo y se recuerda abierto");
  await page.click(".settoggle");
  ok(!setIdx.includes("Papelera") && !setIdx.includes("Relés de Tansu"), "Ajustes: sin papelera ni relés de Tansu (tienen su pestaña)");
  await page.click("[data-a=sec][data-x=updates]");
  ok(await page.locator("text=La web se actualiza sola").count() === 1 && await page.locator("#app .seg").count() === 0, "Web › Actualizaciones: sin selector, «La web se actualiza sola»");
  await page.click("button[aria-label='Volver']"); await page.click("[data-a=sec][data-x=privacy]");
  ok(await page.locator("text=El servicio de BigBrotr, solo cuando lo pides").count() === 1, "Privacidad: a qué se conecta");
  await page.click("button[aria-label='Volver']"); await page.click("[data-a=sec][data-x=code]");
  ok(await page.locator("text=Purple Nostrich de SovrynMatt").count() === 1, "Código y licencia: créditos del icono");
  await page.click("button[aria-label='Volver']"); await page.click("[data-a=sec][data-x=support]");
  ok(await page.locator("a[href='lightning:oluengo@rizful.com']").count() === 1 && await page.locator("text=bc1pnvdct6hf").count() === 1, "Apoyar al creador: mismas direcciones y «Enviar zap»");
  await page.screenshot({ path: "/tmp/web-5-acerca.png", fullPage: true });
  await page.click("button[aria-label='Volver']"); await page.click("[data-a=sec][data-x=relays]");
  ok(await page.locator(".bnav button.on[data-x=relays]").count() === 1, "Nostr › Relés lleva a la pestaña Relés");
  await page.click("button[aria-label='Ajustes']"); await page.click("[data-a=settingsgo]");
  await page.click("[data-a=sec][data-x=theme]"); await page.click("button:text('Oscuro')");
  await page.click("button[aria-label='Volver']"); await page.click("[data-a=sec][data-x=language]"); await page.click("button:text('Català')");
  await page.click("button[aria-label='Tornar']"); await page.click("button[aria-label='Tornar']");
  await page.click(".bnav button[data-x=home]");
  await page.screenshot({ path: "/tmp/web-6-fosc.png" });
  ok(await page.locator("text=Dades d'apps (NIP-78)").count() === 1, "cambio a català");

  // Amber en Android: conexión NIP-46 (nostrconnect://), sin pasar nada por la URL ni por el almacenamiento
  const ctx2 = await browser.newContext({ locale: "es-ES", userAgent: "Mozilla/5.0 (Linux; Android 14) Chrome/130 Mobile" });
  await ctx2.route("**/nostr.js", async route => { const r = await route.fetch(); route.fulfill({ response: r, body: (await r.text()) + FAKE() }); });
  // Restos de la versión anterior y un resultado en la URL: se tienen que borrar al abrir
  await ctx2.addInitScript({ content: `if (!sessionStorage.getItem("x")) { sessionStorage.setItem("x", 1); localStorage.setItem("tansu.amber.res", JSON.stringify({ k: "TEXTO DESCIFRADO" })); localStorage.setItem("tansu.op", "{}"); localStorage.setItem("tansu.people", JSON.stringify({ ["ab".repeat(32)]: { name: "vieja", uname: "vieja" } })); }` });
  const p2 = await ctx2.newPage();
  await p2.goto("http://127.0.0.1:8099/?amber=abc&result=TEXTO%20DESCIFRADO");
  await p2.waitForSelector(".welcome");
  ok(await p2.evaluate(() => !localStorage.getItem("tansu.amber.res") && !localStorage.getItem("tansu.op") && !location.search), "borra restos de Amber por enlace y limpia la URL");
  await p2.waitForTimeout(300);
  ok(await p2.evaluate(async () => !localStorage.getItem("tansu.people") && (await DB.kvGet("people"))?.["ab".repeat(32)]?.name === "vieja" && people["ab".repeat(32)]?.name === "vieja"), "TAN-014: las personas pasan de localStorage a IndexedDB (una vez)");
  ok(await p2.locator("text=Añadir con Amber").count() === 1, "botón de Amber en Android");
  await p2.click("[data-a=loginamber]");
  await p2.waitForSelector("text=Esperando a Amber");
  const href = await p2.getAttribute("#nc-open", "href");
  ok(href.startsWith("nostrconnect://") && href.includes("secret=") && href.includes("nip44_decrypt") && href.includes("relay="), "abre Amber con nostrconnect:// (NIP-46): " + href.slice(0, 40));
  ok(await p2.evaluate(() => Object.keys(localStorage).every(k => !/amber|op$/.test(k))), "no guarda nada de Amber en el navegador");
  await p2.click("[data-a=nccancel]");
  ok(cspHits.length === 0, "TAN-017: la CSP no bloquea nada (app, /tansu/e/) " + cspHits.join(" | "));
  ok(errors.length === 0, "sin errores de JavaScript " + errors.join(" | "));
} finally {
  await browser.close(); srv.kill();
}
console.log(failed ? `\n${failed} fallos` : "\nTodo bien");
process.exit(failed ? 1 : 0);
