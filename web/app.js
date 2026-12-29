/* Tansu web: lo mismo que la app Android, en el navegador (PWA opcional).
   - Cuentas: Amber (como firmante remoto NIP-46 con nostrconnect://, en Android), extensión (NIP-07),
     bunker (NIP-46) o npub en solo lectura. Nunca se ve ni se guarda una nsec.
   - Todo lo que se publica va cifrado con NIP-44 para la propia cuenta (docs/decisions/0001).
   - Lo descifrado solo vive en memoria: nunca se guarda en el navegador ni pasa por la dirección de la página.
     (Por eso Amber no usa NIP-55 por enlace en la web: devolvía el texto descifrado en la URL, que queda en el historial.) */
"use strict";
const I18N = window.TANSU_I18N;
// TAN-009: una página HTTPS no puede abrir ws:// (sin cifrar): esos relés ni se intentan y se explica por qué.
const relayHost = u => { const r = String(u).split("://")[1]?.split("/")[0].split("@").pop() || ""; return (r.startsWith("[") ? r.slice(1, r.indexOf("]")) : r.split(":")[0]).toLowerCase(); };
const isLocalRelay = u => {
  const h = relayHost(u).replace(/\.$/, "");
  if (h === "localhost" || h === "::1" || h.endsWith(".ts.net")) return true;
  const p = h.split("."); if (p.length !== 4 || p.some(x => !/^\d{1,3}$/.test(x) || +x > 255)) return false;
  const [a, b] = p.map(Number);
  return a === 10 || a === 127 || (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168) || (a === 100 && b >= 64 && b <= 127);
};
const wsBlocked = u => String(u).startsWith("ws://") && (location.protocol === "https:" || window.__TANSU_HTTPS === true); // __TANSU_HTTPS: solo pruebas
const N = (R => Object.assign({}, R, {
  query: (relays, ...a) => R.query(relays.filter(u => !wsBlocked(u)), ...a),
  queryEach: async (relays, ...a) => { const ok = relays.filter(u => !wsBlocked(u)), r = ok.length ? await R.queryEach(ok, ...a) : []; return relays.map(u => r.find(x => x.url === u) || { url: u, reached: false, events: [], blocked: wsBlocked(u) }); },
  publish: (relays, ...a) => R.publish(relays.filter(u => !wsBlocked(u)), ...a),
  relayInfo: u => wsBlocked(u) ? Promise.resolve(null) : R.relayInfo(u),
}))(window.TansuNostr);
const $ = s => document.querySelector(s);
const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const LS = {
  get(k, d) { try { const v = localStorage.getItem(k); return v == null ? d : JSON.parse(v); } catch { return d; } },
  set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch {} },
  del(k) { try { localStorage.removeItem(k); } catch {} },
};
const BETA = location.pathname.includes("/beta/");
const P = BETA ? "tansu-beta." : "tansu."; // los datos de la beta van aparte
const VERSION = "0.5.8" + (BETA ? " beta" : "");

// ---------- Idioma ----------
const LANGS = ["ca", "es", "en"];
let lang = "en";
function pickLang() {
  const s = LS.get(P + "lang", null);
  if (LANGS.includes(s)) return s;
  for (const l of navigator.languages || [navigator.language || "en"]) { const b = String(l).slice(0, 2).toLowerCase(); if (LANGS.includes(b)) return b; }
  return "en";
}
function T(k, ...a) {
  const s = I18N.s[lang][k] ?? I18N.s.en[k] ?? k;
  let i = 0;
  return s.replace(/%(\d+)\$[sd]|%[sd]/g, (m, n) => String(n ? a[n - 1] : a[i++]));
}
const TP = (k, n) => { const p = I18N.p[lang][k] || I18N.p.en[k]; return (n === 1 ? p[0] : p[1]).replace("%d", n); };

// ---------- Constantes ----------
// ---------- Iconos monocromos (Oscar, 26-12-2026: «o todos en color, o todos monocromáticos») ----------
// Líneas del color del texto (currentColor), nunca emojis de colores.
const ICONS = {
  users: '<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.9M16 3.1a4 4 0 0 1 0 7.8"/>',
  user: '<circle cx="12" cy="8" r="4"/><path d="M4 21v-1a6 6 0 0 1 6-6h4a6 6 0 0 1 6 6v1"/>',
  lock: '<rect x="4" y="11" width="16" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="m21 21-4.3-4.3"/>',
  folder: '<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>',
  file: '<path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z"/><path d="M14 3v5h5"/>',
  key: '<circle cx="7.5" cy="15.5" r="4.5"/><path d="m10.7 12.3 8.8-8.8M16 7l3 3M14 9l2 2"/>',
  download: '<path d="M12 3v12M7 10l5 5 5-5M5 21h14"/>',
  upload: '<path d="M12 21V9M7 14l5-5 5 5M5 3h14"/>',
  link: '<path d="M10 13a5 5 0 0 0 7.5.5l3-3a5 5 0 0 0-7-7l-1.7 1.7"/><path d="M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.7-1.7"/>',
  hourglass: '<path d="M6 2h12M6 22h12M7 2v4a5 5 0 0 0 10 0V2M7 22v-4a5 5 0 0 1 10 0v4"/>',
  trash: '<path d="M3 6h18M8 6V4h8v2M6 6l1 15h10l1-15"/>',
  signal: '<path d="M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0"/><circle cx="12" cy="19.5" r="1"/>',
  database: '<ellipse cx="12" cy="5" rx="8" ry="3"/><path d="M4 5v14c0 1.7 3.6 3 8 3s8-1.3 8-3V5M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3"/>',
  checks: '<rect x="3" y="3" width="18" height="18" rx="3"/><path d="m8 12 3 3 5-6"/>',
  square: '<rect x="3" y="3" width="18" height="18" rx="3"/>',
  palette: '<path d="M12 21a9 9 0 1 1 9-9c0 2.5-2 4-4.5 4H15a2 2 0 0 0-1.5 3.3A1.7 1.7 0 0 1 12 21z"/><circle cx="7.5" cy="11" r="1"/><circle cx="10.5" cy="7" r="1"/><circle cx="15.5" cy="8" r="1"/>',
  globe: '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18"/>',
  shield: '<path d="M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6z"/>',
  bug: '<rect x="8" y="7" width="8" height="13" rx="4"/><path d="M9.5 7a2.5 2.5 0 0 1 5 0M3 13h5M16 13h5M4 8l4 2M20 8l-4 2M4 19l4-2M20 19l-4-2"/>',
  idea: '<path d="M9 18h6M10 21h4M12 3a6 6 0 0 0-4 10.5c.8.8 1 1.5 1 2.5h6c0-1 .2-1.7 1-2.5A6 6 0 0 0 12 3z"/>',
  gear: '<circle cx="12" cy="12" r="3"/><path d="M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9 7 7M17 17l2.1 2.1M4.9 19.1 7 17M17 7l2.1-2.1"/>',
  zap: '<path d="M13 2 4 14h7l-1 8 9-12h-7z"/>',
  heart: '<path d="M12 20s-7-4.5-9-9a4.5 4.5 0 0 1 9-3 4.5 4.5 0 0 1 9 3c-2 4.5-9 9-9 9z"/>',
  warn: '<path d="M12 3 2 20h20z"/><path d="M12 10v4M12 17h.01"/>',
  mail: '<rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 7 9 6 9-6"/>',
  open: '<path d="M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"/>',
  copy: '<rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15V5a1 1 0 0 1 1-1h10"/>',
  share: '<circle cx="18" cy="5" r="2.5"/><circle cx="6" cy="12" r="2.5"/><circle cx="18" cy="19" r="2.5"/><path d="m8.2 10.8 7.6-4.4M8.2 13.2l7.6 4.4"/>',
  history: '<path d="M3 12a9 9 0 1 0 3-6.7L3 8"/><path d="M3 3v5h5M12 7v5l3 2"/>',
  table: '<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M3 10h18M3 15h18M9 4v16"/>',
  phone: '<rect x="7" y="2" width="10" height="20" rx="2"/><path d="M11 18h2"/>',
  pulse: '<path d="M3 12h4l3-8 4 16 3-8h4"/>',
  wrench: '<path d="M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.8-3.8a6 6 0 0 1-7.9 7.9l-6.9 6.9a2.1 2.1 0 0 1-3-3l6.9-6.9a6 6 0 0 1 7.9-7.9z"/>',
  relay: '<rect x="3" y="4" width="18" height="7" rx="2"/><rect x="3" y="13" width="18" height="7" rx="2"/><path d="M7 7.5h.01M7 16.5h.01"/>',
  // TAN-016: los que antes eran caracteres (✎ ❡ ▤ ⟲ ⌫ ⇩ ⇧ ⌕ ⟳ ← ⋮ ＋ ✕ ☰ ◉ ◎ ◐ ℹ ▾), del mismo estilo que el resto
  edit: '<path d="M4 20h4L19 9l-4-4L4 16z"/><path d="m13.5 6.5 4 4"/>',
  article: '<path d="M6 3h9l4 4v14H6z"/><path d="M14 3v5h5M9 12h7M9 16h7"/>',
  image: '<rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="9" cy="10" r="2"/><path d="m21 17-5-5-9 8"/>',
  repost: '<path d="m17 3 3 3-3 3"/><path d="M4 12V9a3 3 0 0 1 3-3h13M7 21l-3-3 3-3"/><path d="M20 12v3a3 3 0 0 1-3 3H4"/>',
  erase: '<path d="M8 5h12a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H8l-6-7z"/><path d="m11 9 6 6M17 9l-6 6"/>',
  refresh: '<path d="M20 11a8 8 0 0 0-14.6-4.4L4 8"/><path d="M4 3v5h5M4 13a8 8 0 0 0 14.6 4.4L20 16"/><path d="M20 21v-5h-5"/>',
  back: '<path d="M19 12H5M11 18l-6-6 6-6"/>',
  more: '<circle cx="12" cy="5" r="1.2"/><circle cx="12" cy="12" r="1.2"/><circle cx="12" cy="19" r="1.2"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  x: '<path d="M6 6l12 12M18 6 6 18"/>',
  list: '<path d="M8 6h13M8 12h13M8 18h13M3.5 6h.01M3.5 12h.01M3.5 18h.01"/>',
  contrast: '<circle cx="12" cy="12" r="9"/><path d="M12 3a9 9 0 0 1 0 18z"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7.5h.01"/>',
  code: '<path d="m8 7-5 5 5 5M16 7l5 5-5 5"/>',
  chevdown: '<path d="m6 9 6 6 6-6"/>',
  question: '<circle cx="12" cy="12" r="9"/><path d="M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.7.3-1 .9-1 1.7M12 17h.01"/>',
};
const ic = (n, cls = "") => `<svg class="svi ${cls}" viewBox="0 0 24 24" aria-hidden="true">${ICONS[n] || ""}</svg>`;
const BUILTIN = ["wss://relay.damus.io", "wss://nos.lol", "wss://relay.primal.net"];
const INDEXERS = ["wss://purplepag.es"];
// Zaps: los recibos los guarda el servidor Lightning en los relés que pide quien paga (a menudo los de quien cobra),
// así que se buscan también en estos y en los que salen en los recibos encontrados (2.ª vuelta)
const ZAP_EXTRA = ["wss://nostr.mom", "wss://relay.snort.social", "wss://offchain.pub"];
const zapRelays = sn => [...new Set([...(sn?.relays || []), ...appRelays(), ...ZAP_EXTRA])];
/** Relés que piden las peticiones de zap encontradas (etiqueta «relays»), los 10 que más salen y que aún no se miraron. */
function zapHintRelays(requests, seen) {
  const n = new Map();
  for (const z of requests) for (const u of (z.tags.find(t => t[0] === "relays") || []).slice(1)) { const r = String(u || "").trim().replace(/\/+$/, ""); if (/^wss:\/\/[^\s/]+/i.test(r) && !seen.has(r)) n.set(r, (n.get(r) || 0) + 1); }
  return [...n.entries()].sort((a, b) => b[1] - a[1]).slice(0, 10).map(x => x[0]);
}
const zapReq = rc => { try { const z = JSON.parse(tag(rc, "description") || ""); return z?.kind === 9734 ? z : null; } catch { return null; } };
const APP_DATA = 30078, DELETION = 5, RELAY_LIST = 10002;
const PART_SIZE = 40000;
const KNOWN = { wavestr: "Wavestr", usus: "Usus", kiroku: "Kiroku", bitacora: "Bitácora" };
const LIST_KINDS = {
  10000: "mute", 10001: "pins", 10003: "bookmarks", 10004: "communities", 10005: "chats", 10006: "blocked_relays",
  10007: "search_relays", 10009: "groups", 10015: "interests", 10030: "emojis", 10050: "dm_relays", 10063: "blossom",
  30000: "follow_set", 30002: "relay_set", 30003: "bookmark_set", 30004: "curation", 30005: "video_set", 30015: "interest_set", 30030: "emoji_set",
};
// Actividad (TAN-006): todo lo firmado por la cuenta, en 5 grupos y sus carpetas (kinds de cada una)
const AGROUPS = [
  ["pub", [["notes", [1]], ["articles", [30023, 30024]], ["media", [1063, 20, 21, 22]]]],
  ["inter", [["reposts", [6, 16]], ["reactions", [7]], ["zaps", [9734]]]],
  ["priv", [["dms", [4, 1059]]]],
  ["acct", [["account", [0, 3, 10002, 10050]]]],
  ["sys", [["deletions", [5]], ["other", null]]],
];
const AFOLDERS = Object.fromEntries(AGROUPS.flatMap(([, fs]) => fs));
const AICON = { notes: ic("edit"), articles: ic("article"), media: ic("image"), reposts: ic("repost"), reactions: ic("heart"), zaps: ic("zap"), dms: ic("mail"), account: ic("user"), deletions: ic("erase"), other: ic("question") };
/** Reemplazables (0, 3, 10000–19999) y direccionables (30000–39999): se identifican por dirección, no por id. */
const isRepl = k => k === 0 || k === 3 || (k >= 10000 && k < 20000) || (k >= 30000 && k < 40000);
const folderOf = e => { for (const [k, ks] of Object.entries(AFOLDERS)) if (ks && ks.includes(e.kind)) return k; return "other"; };
/** Etiquetas de una petición de borrado NIP-09: e de cada evento, a solo de los direccionables/reemplazables, y k. */
/** Datos de apps o listas sin cifrar: Tansu nunca los reenvía (la actividad pública sí se reenvía tal cual, ya firmada). */
const noResend = ev => ev.some(e => (e.kind === APP_DATA || LIST_KINDS[e.kind]) && encoding(e.content) === "plain");
const delTags = events => [...events.flatMap(x => isRepl(x.kind) ? [["e", x.id], ["a", address(x)]] : [["e", x.id]]), ...[...new Set(events.map(x => x.kind))].map(k => ["k", String(k)])];
const META = new Set(["d", "title", "name", "description", "image", "summary", "alt"]);
const ACCENTS = {
  indigo: ["#3D4FA8", "#E9ECF8", "#9AA8F0", "#1F2440"], violet: ["#6D28D9", "#EDE6FB", "#A78BFA", "#2A2142"],
  green: ["#0E7C6B", "#DCEFEA", "#3FBFA6", "#1D332E"], coral: ["#D9480F", "#FDE9DF", "#FF8A5B", "#3A2318"],
  raspberry: ["#BE185D", "#FBE4EE", "#F472B6", "#3B1A2B"],
};
const AV_COLORS = ["#3D4FA8", "#B07A4A", "#7B4FD6", "#2E8A5A", "#C2410C", "#9D174D", "#334155"];
const REPO = "https://github.com/oluengo/tansu", NOSTRICH = "https://github.com/SovrynMatt/Nostr-Website-Button-Design";
const BTC = "bc1pnvdct6hfnh67p7dcg2e5mdveyz8jlxuzv4yflkxqccc72qkuc8ls8raspa", LN = "oluengo@rizful.com";

// ---------- Estado ----------
const st = {
  accounts: LS.get(P + "accounts", []),   // [{pubkey, method: amber|nip07|bunker|read, label?, bp?, sk?}]
  active: LS.get(P + "active", null),
  settings: Object.assign({ theme: "system", accent: "indigo", relays: null }, LS.get(P + "settings", {})),
  profiles: LS.get(P + "profiles", {}),
  snaps: {}, loading: false, failed: false, info: {}, unsealed: {}, mon: {}, monAsked: {}, follows: {},
  opened: {}, listPriv: {}, myApps: {}, leak: null, myPick: null,
  route: [{ v: "home" }], q: "",
  busy: null, draft: null, edit: null, install: null,
};
const acc = () => st.accounts.find(a => a.pubkey === st.active) || st.accounts[0] || null;
const appRelays = () => st.settings.relays || BUILTIN;
const saveAccounts = () => { LS.set(P + "accounts", st.accounts); LS.set(P + "active", st.active); };
const snap = () => acc() && st.snaps[acc().pubkey];
const okey = (pk, d) => pk + "|" + d;

// ---------- Utilidades ----------
/** npub de una clave; si no es una clave válida (etiquetas «p» de otros), el texto tal cual: nunca falla. */
const npub = hex => { try { return /^[0-9a-f]{64}$/i.test(hex || "") ? N.npub(String(hex).toLowerCase()) : String(hex || "?"); } catch { return String(hex || "?"); } };
const shortNpub = hex => { const n = npub(hex); return n.startsWith("npub1") ? n.slice(0, 10) + "…" + n.slice(-6) : n.slice(0, 12); };
const nameOf = a => a.label || st.profiles[a.pubkey]?.name || shortNpub(a.pubkey);
const avColor = pk => { let h = 0; for (const c of pk) h = (h * 31 + c.charCodeAt(0)) | 0; return AV_COLORS[Math.abs(h) % AV_COLORS.length]; };
const avatar = (a, cls = "") => {
  if (!a) return "";
  // TAN-011: la foto va en <img src> (nunca dentro de un estilo) y solo por https://; si no carga, la inicial
  const p = st.profiles[a.pubkey], name = nameOf(a), pic = /^https:\/\//i.test(p?.picture || "") ? p.picture : "";
  return `<span class="av acct ${cls}" style="background-color:${avColor(a.pubkey)}">${esc(name[0]?.toUpperCase() || "?")}${pic ? `<img src="${esc(encodeURI(pic))}" alt="" loading="lazy" referrerpolicy="no-referrer" data-rm>` : ""}</span>`;
};
const methodLabel = m => T({ amber: "method_amber", nip07: "method_nip07", bunker: "method_bunker", read: "method_readonly" }[m]);
const canSign = a => !!a && a.method !== "read" && (a.method === "nip07" || !!(a.bp && a.sk));
const ago = sec => {
  const d = sec * 1000 - Date.now(), rtf = new Intl.RelativeTimeFormat(lang, { numeric: "auto" });
  const abs = Math.abs(d) / 1000;
  if (abs < 60) return rtf.format(Math.round(d / 1000), "second");
  if (abs < 3600) return rtf.format(Math.round(d / 60000), "minute");
  if (abs < 86400) return rtf.format(Math.round(d / 3600000), "hour");
  if (abs < 86400 * 45) return rtf.format(Math.round(d / 86400000), "day");
  return rtf.format(Math.round(d / (86400000 * 30)), "month");
};
const fullDate = sec => new Intl.DateTimeFormat(lang, { dateStyle: "medium", timeStyle: "short" }).format(new Date(sec * 1000));
const size = n => n < 1024 ? n + " B" : n < 1048576 ? (n / 1024).toFixed(n < 10240 ? 1 : 0) + " kB" : (n / 1048576).toFixed(1) + " MB";
const appName = app => app ? (KNOWN[app] || app) : T("folder_other");
const normRelay = input => {
  const t = String(input || "").trim().replace(/\/+$/, "").toLowerCase();
  if (!t || /\s/.test(t)) return null;
  const u = t.includes("://") ? t : "wss://" + t;
  const h = u.split("://")[1] || "";
  // wss:// siempre; ws:// (sin cifrar) solo a direcciones privadas: Tailscale, red de casa, el propio equipo (TAN-009)
  return (u.startsWith("wss://") || (u.startsWith("ws://") && isLocalRelay(u))) && (h.includes(".") || h.startsWith("localhost")) ? u : null;
};
const tag = (e, n) => e.tags.find(t => t[0] === n)?.[1];
// Como NIP-01: "kind:pubkey:d" (las listas reemplazables llevan la d vacía, con los dos puntos)
const address = e => `${e.kind}:${e.pubkey}:${e.kind >= 30000 ? tag(e, "d") || "" : ""}`;
const now = () => Math.floor(Date.now() / 1000);
let toastT = 0;
function toast(msg, ms = 2600) { const t = $("#toast"); t.textContent = msg; t.classList.add("on"); clearTimeout(toastT); toastT = setTimeout(() => t.classList.remove("on"), ms); }
const pretty = text => { try { return JSON.stringify(JSON.parse(text), null, 2); } catch { return text; } };
const isJson = text => { try { JSON.parse(text); return true; } catch { return false; } };

// ---------- Contenido: cifrado, partes, gzip ----------
function encoding(content) {
  const t = String(content || "").trim();
  if (!t) return "empty";
  if (t.includes("?iv=")) return "nip04";
  if (t[0] === "{" || t[0] === "[") return "plain";
  try { const b = atob(t); return b.length >= 99 && b.charCodeAt(0) === 2 ? "nip44" : "plain"; } catch { return "plain"; }
}
async function gzB64(text) {
  const z = new Uint8Array(await new Response(new Blob([new TextEncoder().encode(text)]).stream().pipeThrough(new CompressionStream("gzip"))).arrayBuffer());
  let s = ""; for (let i = 0; i < z.length; i += 0x8000) s += String.fromCharCode(...z.subarray(i, i + 0x8000)); return btoa(s);
}
async function gunB64(b64) {
  const z = Uint8Array.from(atob(b64.trim()), c => c.charCodeAt(0));
  return new TextDecoder().decode(new Uint8Array(await new Response(new Blob([z]).stream().pipeThrough(new DecompressionStream("gzip"))).arrayBuffer()));
}
const chunks = (t, n = PART_SIZE) => { if (!t) return [""]; const o = []; for (let i = 0; i < t.length; i += n) o.push(t.slice(i, i + n)); return o; };
function latestByAddress(events) {
  const m = new Map();
  for (const e of events) { const a = address(e), o = m.get(a); if (!o || e.created_at > o.created_at || (e.created_at === o.created_at && e.id < o.id)) m.set(a, e); }
  return [...m.values()];
}
/**
 * Agrupa los datos de apps (30078) en entradas; las partes se unen a su índice d (formato por partes de Usus).
 * Formato nuevo (USU-016, TAN-012): el índice lleva ["set","<id>"] (8 cifras hexadecimales) y solo valen sus partes
 * d/<id>/0…N; sin «set», d/0…N (formato antiguo). Las demás partes de esa entrada son restos (leftovers).
 * Lo mismo que AppData.group en Android.
 */
const SET_ID = /^[0-9a-f]{8}$/;
function group(events) {
  const byD = new Map();
  for (const e of latestByAddress(events.filter(e => e.kind === APP_DATA && tag(e, "d") != null))) byD.set(tag(e, "d"), e);
  const legacy = new Map(), sets = new Map(), mains = [];
  const push = (m, k, v) => { if (!m.has(k)) m.set(k, []); m.get(k).push(v); };
  for (const [d, e] of byD) {
    const sm = d.match(/^(.+)\/([0-9a-f]{8})\/(\d+)$/), m = d.match(/^(.+)\/(\d+)$/);
    if (sm && byD.has(sm[1])) { if (!sets.has(sm[1])) sets.set(sm[1], new Map()); push(sets.get(sm[1]), sm[2], [+sm[3], e]); }
    else if (m && byD.has(m[1])) push(legacy, m[1], [+m[2], e]);
    else mains.push(e);
  }
  const sorted = l => (l || []).sort((a, b) => a[0] - b[0]).map(x => x[1]);
  return mains.map(e => {
    const d = tag(e, "d"), app = d.includes("/") ? d.split("/")[0] : "", set = SET_ID.test(tag(e, "set") || "") ? tag(e, "set") : null;
    const mine = sets.get(d) || new Map();
    const ps = set ? sorted(mine.get(set)) : sorted(legacy.get(d));
    const leftovers = set ? [...sorted(legacy.get(d)), ...[...mine].filter(([k]) => k !== set).flatMap(([, l]) => sorted(l))] : [...mine.values()].flatMap(l => sorted(l));
    const all = [...ps, e];
    return { app, d, main: e, parts: ps, set, leftovers, events: all, name: app ? (d.slice(app.length + 1) || d) : d, enc: encoding(e.content),
      updated: Math.max(...all.map(x => x.created_at)), bytes: all.reduce((s, x) => s + x.content.length, 0) };
  }).sort((a, b) => (a.app === "") - (b.app === "") || a.app.localeCompare(b.app) || b.updated - a.updated);
}
const newSetId = avoid => { for (;;) { const id = [...crypto.getRandomValues(new Uint8Array(4))].map(b => b.toString(16).padStart(2, "0")).join(""); if (id !== avoid) return id; } };
const listsOf = events => latestByAddress(events.filter(e => LIST_KINDS[e.kind])).sort((a, b) => (a.kind >= 30000) - (b.kind >= 30000) || a.kind - b.kind || b.created_at - a.created_at);
const publicItems = e => e.tags.filter(t => t.length > 1 && !META.has(t[0]));
const metaTags = e => e.tags.filter(t => t.length && (t.length < 2 || META.has(t[0])));
const listTitle = e => { const k = T("list_" + (LIST_KINDS[e.kind] || "other")), t = tag(e, "title") || tag(e, "name") || (e.kind >= 30000 ? tag(e, "d") : ""); return t ? `${t} · ${k}` : k; };
function parsePrivate(plain) { try { const a = JSON.parse(plain); return Array.isArray(a) ? a.filter(t => Array.isArray(t) && t.length > 1).map(t => t.map(String)) : null; } catch { return null; } }
function onlyRemovesPublic(orig, pub) { const before = publicItems(orig).map(t => JSON.stringify(t)); return pub.every(t => { const i = before.indexOf(JSON.stringify(t)); if (i < 0) return false; before.splice(i, 1); return true; }); }
const SUGGESTED = k => ({ 10000: ["p", "t", "word", "e"], 10001: ["e"], 10003: ["e", "a", "t", "r"], 30003: ["e", "a", "t", "r"], 10004: ["a"], 10005: ["e"],
  10006: ["relay"], 10007: ["relay"], 10050: ["relay"], 30002: ["relay"], 10009: ["group", "r"], 10015: ["t", "a"], 30015: ["t", "a"], 10030: ["emoji", "a"],
  30030: ["emoji", "a"], 10063: ["server"], 30000: ["p"], 30004: ["a", "e"], 30005: ["e"] }[k] || ["p", "e", "a", "t", "r"]);

// ---------- Errores ----------
class TErr extends Error { constructor(code) { super(code); this.code = code; } }
function errText(e) {
  const c = e?.code || e?.message || "";
  if (c === "nip07") return T("nip07_missing");
  if (c === "nip07-otra") return T("nip07_other");
  if (c === "nip07-44") return T("nip07_no44");
  return T({ signer: "err_signer", read: "err_readonly", offline: "err_offline", unreadable: "err_unreadable", big: "err_too_big",
    notenc: "err_not_encrypted", public: "err_would_publish", partial: "err_partial", wrongpass: "err_wrong_password", nokeys: "err_no_keys" }[c] || (/reject|denied|cancel|firma/i.test(c) ? "err_signer" : "err_offline"));
}

// Restos de la versión anterior (Amber por enlace NIP-55): se borran siempre al abrir.
const LEGACY = [P + "amber.res", P + "amber.req", P + "op", P + "route"];
const isAndroid = /Android/i.test(navigator.userAgent);
const onAuth = url => { try { window.open(url, "_blank", "noopener"); } catch {} toast(T("bunker_auth"), 6000); };
function signerOf(a) {
  if (!canSign(a)) throw new TErr("read");
  // Amber en la web va como bunker (nostrconnect), con su conexión guardada (bp/sk)
  return N.signer(a.method === "amber" ? { ...a, method: "bunker" } : a, onAuth);
}

// ---------- Relays y lectura ----------
async function relaysFor(pk) { return [...new Set([...(await nip65(pk)).slice(0, 6), ...appRelays()])]; }
/** Relays de la lista NIP-65 de la cuenta. */
async function nip65(pk) {
  const ev = (await N.query([...INDEXERS, ...appRelays()], [{ kinds: [RELAY_LIST], authors: [pk], limit: 1 }], 5000))
    .filter(e => e.pubkey === pk).sort((a, b) => b.created_at - a.created_at)[0];
  return [...new Set((ev?.tags || []).filter(t => t[0] === "r" && t[1]).map(t => normRelay(t[1])).filter(Boolean))];
}
async function load(pk) {
  const own = await nip65(pk);
  const relays = [...new Set([...own.slice(0, 6), ...appRelays()])];
  const res = await N.queryEach(relays, [
    { kinds: [APP_DATA], authors: [pk], limit: 500 },
    { kinds: Object.keys(LIST_KINDS).map(Number), authors: [pk], limit: 200 },
  ], 8000);
  const ok = new Map(), good = e => { if (!ok.has(e.id)) ok.set(e.id, e.pubkey === pk && N.verify(e)); return ok.get(e.id); };
  // Por relay: dirección → versión más nueva que tiene ese relay (para saber dónde está cada dato)
  const index = {};
  for (const r of res) {
    const m = {};
    for (const e of r.events.filter(good)) { const a = address(e), o = m[a]; if (!o || e.created_at > o.at || (e.created_at === o.at && e.id < o.id)) m[a] = { id: e.id, at: e.created_at }; }
    index[r.url] = m;
  }
  const all = new Map(); for (const r of res) for (const e of r.events) if (good(e)) all.set(e.id, e);
  const evs = [...all.values()];
  return { relays, entries: group(evs), lists: listsOf(evs), at: Date.now(), reached: new Set(res.filter(r => r.reached).map(r => r.url)), index,
    latency: Object.fromEntries(res.filter(r => r.ms != null).map(r => [r.url, r.ms])), own: new Set(own), pubkey: pk,
    truncated: new Set(res.filter(r => r.events.filter(e => e.kind === APP_DATA).length >= 450 || r.events.filter(e => e.kind !== APP_DATA).length >= 190).map(r => r.url)) };
}
/** Estado de unos eventos (entrada o lista) en cada relay: current | older | partial | missing | unknown. */
function copiesOf(sn, events) {
  return sn.relays.map(relay => {
    if (!sn.reached?.has(relay)) return { relay, state: "unknown" };
    const idx = sn.index?.[relay] || {}, ids = sn.act?.at?.[relay];
    const found = events.map(e => [isRepl(e.kind) ? idx[address(e)] : ids?.has(e.id) ? { id: e.id, at: e.created_at } : undefined, e]);
    if (found.every(([h, e]) => h?.id === e.id)) return { relay, state: "current" };
    if (found.every(([h]) => !h)) return { relay, state: "missing" };
    if (found.every(([h]) => h)) return { relay, state: "older", at: Math.min(...found.map(([h]) => h.at)) };
    return { relay, state: "partial" };
  });
}
const needsSync = c => c.state === "older" || c.state === "partial" || c.state === "missing";
function relaysBadge(sn, events) {
  const c = copiesOf(sn, events), cur = c.filter(x => x.state === "current").length, tot = c.filter(x => x.state !== "unknown").length;
  return cur < tot ? `<span class="badge lock">${T("relays_badge", cur, tot)}</span>` : "";
}
const host = r => r.replace(/^wss:\/\//, "");
const paidOf = i => !!i && (i.payment === true || i.fees.length > 0);
const delOf = i => i?.nips ? i.nips.includes(9) : null;
/** Avisos de un relay; con [events], para esa entrada (tamaño). */
function warnings(r, events) {
  const i = st.info[r], out = [], rej = N.rejections[r];
  const big = events ? Math.max(...events.map(e => e.content.length)) : null, lim = i?.maxContent ?? i?.maxMessage;
  if (big != null && lim != null && big > lim) out.push(T("ri_w_small", size(lim)));
  if (delOf(i) === false) out.push(T("ri_w_nodel"));
  if (i?.auth === true) out.push(T("ri_w_auth"));
  if (!events && paidOf(i)) out.push(T("ri_w_paid"));
  if (rej) out.push(T("ri_w_reject", rej.slice(0, 120)));
  return out;
}
/** (al día, antiguos o incompletos, faltan) de la cuenta en un relay; null si no respondió. */
function statsOf(sn, r) {
  if (!sn.reached.has(r)) return null;
  const items = [...sn.entries.map(e => e.events), ...sn.lists.map(l => [l])];
  const s = items.map(ev => copiesOf({ ...sn, relays: [r] }, ev)[0].state);
  return [s.filter(x => x === "current").length, s.filter(x => x === "older" || x === "partial").length, s.filter(x => x === "missing").length];
}
function missingAt(sn, r) {
  if (!sn.reached.has(r)) return [];
  return [...sn.entries.map(e => e.events), ...sn.lists.map(l => [l])].filter(ev => needsSync(copiesOf({ ...sn, relays: [r] }, ev)[0]));
}
const roleOf = (sn, r) => sn?.own?.has(r) ? T("ri_role_nip65") : appRelays().includes(r) ? T("ri_role_tansu") : T("ri_role_other");
function relayChips(r, sn) {
  const i = st.info[r], inAcc = sn?.relays.includes(r), b = [];
  if (isLocalRelay(r)) b.push(`<span class="badge accent">${T("ri_local")}</span>`);
  if (wsBlocked(r)) b.push(`<span class="badge lock">${T("ri_ws_short")}</span>`);
  else if (inAcc && !sn.reached.has(r)) b.push(`<span class="badge plain">${T("relay_unknown")}</span>`);
  if (sn?.latency?.[r] != null) b.push(`<span class="badge">${T("ri_ms", sn.latency[r])}</span>`);
  if (i) {
    if (paidOf(i)) b.push(`<span class="badge lock">${T("ri_paid")}</span>`); else if (i.payment === false) b.push(`<span class="badge ok-b">${T("ri_free")}</span>`);
    if (i.auth) b.push(`<span class="badge lock">${T("ri_auth")}</span>`);
    if (i.restricted) b.push(`<span class="badge lock">${T("ri_restricted")}</span>`);
    if (delOf(i) === false) b.push(`<span class="badge lock">${T("ri_nodel")}</span>`);
    const m = i.maxContent ?? i.maxMessage; if (m != null) b.push(`<span class="badge">${T("ri_max", size(m))}</span>`);
  }
  return `<div class="chips">${b.join("")}</div>`;
}
function feeText(f) {
  const k = T(f.kind === "admission" ? "ri_fee_admission" : f.kind === "subscription" ? "ri_fee_subscription" : "ri_fee_publication");
  const amt = f.unit === "msats" ? `${Math.floor(f.amount / 1000)} sats` : `${f.amount} ${f.unit}`;
  return `${k}: ${amt}${f.period ? ` / ${Math.max(1, Math.round(f.period / 86400))} d` : ""}`;
}
/** Ficha del relay (NIP-11) + lo que sabemos de él en esta cuenta. */
function relaySheet(r, curKey) {
  const sn = snap(), known = r in st.info, i = st.info[r], inAcc = sn?.relays.includes(r), unk = T("ri_unknown");
  const row = (k, v) => `<dt>${esc(k)}</dt><dd>${v}</dd>`;
  const yn = b => b === true ? T("ri_required") : b === false ? T("ri_not_required") : unk;
  const link = u => `<a href="${esc(u)}" target="_blank" rel="noopener noreferrer">${esc(u)}</a>`;
  let h = `<h3>${esc(i?.name || host(r))}</h3><div class="mono small muted">${esc(r)}</div><div style="margin:8px 0">${relayChips(r, sn)}</div>`;
  if (i?.description) h += `<p>${esc(i.description)}</p>`;
  if (!known) h += `<p class="muted">${T("loading")}</p>`;
  else if (!i && !wsBlocked(r)) h += `<p class="muted">${T("ri_none")}</p>`;
  if (wsBlocked(r)) h += `<p class="err">${T("ri_ws_web")}</p>`;
  else if (inAcc && !sn.reached.has(r)) h += `<p class="err">${T("ri_down")}</p><button class="btn t" data-a="relayretry" data-x="${esc(r)}">${T("retry")}</button>`;
  h += [...warnings(r), ...(signalsOf(r).lost > 0 ? [T("rel_w_lost")] : [])].map(w => `<div class="warn small">${ic("warn")} ${esc(w)}</div>`).join("");
  h += reliability(r);
  if (i) {
    h += `<div class="sec">${T("ri_access")}</div><dl class="info">`
      + row(T("ri_payment"), paidOf(i) ? T("ri_paid") : i.payment === false ? T("ri_free") : unk)
      + (i.fees.length ? row(T("ri_fees"), i.fees.map(f => esc(feeText(f))).join("<br>")) : "")
      + (i.payUrl ? row(T("ri_pay_link"), link(i.payUrl)) : "")
      + row(T("ri_login"), yn(i.auth))
      + row(T("ri_writes"), i.restricted === true ? T("ri_restricted") : i.restricted === false ? T("ri_writes_open") : unk)
      + (i.pow ? row(T("ri_pow"), T("ri_pow_v", i.pow)) : "") + `</dl>`;
    h += `<div class="sec">${T("ri_limits")}</div><dl class="info">`
      + row(T("ri_max_msg"), i.maxMessage != null ? size(i.maxMessage) : unk)
      + row(T("ri_max_content"), i.maxContent != null ? size(i.maxContent) : unk)
      + (i.lower != null ? row(T("ri_oldest"), i.lower > 1e9 ? fullDate(i.lower) : T("ri_days", Math.round(i.lower / 86400))) : "") + `</dl>`;
    if (i.nips) h += `<div class="sec">${T("ri_nips")}</div><div class="chips">${[...i.nips].sort((a, b) => a - b).map(n => `<span class="badge ${[9, 42, 44, 51, 65, 78].includes(n) ? "acc" : ""}">${[9, 42, 44, 51, 65, 78].includes(n) ? "NIP-" : ""}${String(n).padStart(2, "0")}</span>`).join("")}</div>`;
    h += `<div class="sec">${T("ri_who")}</div><dl class="info">`
      + (i.pubkey ? row(T("ri_operator"), `<button class="btn t small mono" data-a="copytext" data-x="${esc(N.npub(i.pubkey))}">${esc(shortNpub(i.pubkey))}</button>`) : "")
      + (i.contact ? row(T("ri_contact"), esc(i.contact)) : "")
      + (i.terms ? row(T("ri_terms"), link(i.terms)) : "")
      + (i.software ? row(T("ri_software"), esc([i.software.split("/").pop(), i.version].filter(Boolean).join(" "))) : "") + `</dl>`;
  }
  if (inAcc) {
    const s = statsOf(sn, r);
    h += `<div class="sec">${T("ri_account")}</div><dl class="info">` + row(T("ri_role"), roleOf(sn, r))
      + (s ? row(T("ri_data"), T("ri_stats", ...s)) : "") + (sn.latency?.[r] != null ? row(T("ri_latency"), T("ri_ms", sn.latency[r])) : "") + `</dl>`;
  }
  if (sn) {
    // Lo que estás viendo, primero; elegir otros datos, aparte. Nunca se copia todo de golpe.
    const ev = curKey ? (() => { try { return eventsOf(curKey); } catch { return null; } })() : null;
    const here = ev ? copiesOf({ ...sn, relays: [r] }, ev)[0].state : null, todo = sn.reached.has(r) ? missingAt(sn, r).length : 0;
    h += `<div class="stack">`;
    if (ev && here !== "current") h += `<button class="btn block p" data-a="copythis" data-x='${J({ key: curKey, relay: r })}'>${T("ri_copy_this")}<span class="sub">${esc(labelOf(ev))} · ${size(ev.reduce((a, e) => a + e.content.length, 0))}</span></button>`;
    h += `<button class="btn block" data-a="pickopen" data-x='${J({ relay: r, cur: curKey || null })}'>${T("ri_pick")}${todo ? `<span class="sub">${TP("ri_pick_sub", todo)}</span>` : ""}</button></div>`;
  }
  const mine = appRelays();
  h += `<div class="stack"><button class="btn block" data-a="copytext" data-x="${esc(r)}">${T("ri_copy_url")}</button>`
    + (mine.includes(r) ? (mine.length > 1 ? `<button class="btn block danger" data-a="rmrelay" data-x="${esc(r)}">${T("ri_remove_tansu")}</button>` : "")
      : `<button class="btn block" data-a="addrelayx" data-x="${esc(r)}">${T("ri_add_tansu")}</button>`) + `</div>`;
  return h + `<p class="small muted">${T("ri_note")}</p>`;
}
function openRelay(r, k) { sheet(`<div id="ri" data-r="${esc(r)}" data-k="${esc(k || "")}">${relaySheet(r, k)}</div>`); if (!(r in st.info)) infoOf(r).then(() => { const el = $("#ri"); if (el) el.innerHTML = relaySheet(r, k); }); }
function labelOf(ev) { const m = ev[ev.length - 1], e = snap()?.entries.find(x => x.main.id === m.id); return e ? e.d : listTitle(m); }

// ---------- Elegir qué copiar a un relay ----------
// Pensado para mucho contenido: solo lo que no está al día (o todo), por carpetas plegadas, buscador y resumen fijo.
function pickItems(sn, r) {
  const i = st.info[r], lim = i?.maxContent ?? i?.maxMessage;
  const block = ev => noResend(ev) ? T("pk_w_plain") : lim != null && ev.some(e => e.content.length > lim) ? T("pk_w_big", size(lim)) : null;
  const mk = (key, label, group, ev, parts) => { const state = copiesOf({ ...sn, relays: [r] }, ev)[0].state;
    return { key, label, group, ev, parts, bytes: ev.reduce((a, e) => a + e.content.length, 0), state, needs: state !== "current", blocked: block(ev) }; };
  return [...sn.entries.map(e => mk("e:" + e.d, e.d, appName(e.app), e.events, e.parts.length)),
    ...sn.lists.map(l => mk("l:" + address(l), listTitle(l), T("drawer_lists"), [l], 0))];
}
const stLabel = s => s === "current" ? `<span class="badge ok-b">✓ ${T("relay_current")}</span>` : s === "missing" ? `<span class="badge plain">${ic("x", "sm")} ${T("relay_missing")}</span>`
  : s === "older" ? `<span class="badge lock">${esc(T("relay_older", "").split(" (")[0])}</span>` : s === "partial" ? `<span class="badge lock">${T("relay_partial")}</span>` : "";
function pickOpen(relay, cur) {
  const sn = snap(), known = sn.reached.has(relay), all = pickItems(sn, relay), c = all.find(x => x.key === cur);
  st.pk = { relay, cur, miss: known, q: "", sel: new Set(c && !c.blocked ? [cur] : []), open: new Set(c ? [c.group] : []), more: new Set() };
  pickRender();
}
function pickRender() {
  const p = st.pk, sn = snap(); if (!p || !sn) return;
  const known = sn.reached.has(p.relay), all = pickItems(sn, p.relay), okMiss = all.filter(x => x.needs && !x.blocked);
  sheet(`<div class="pk"><div class="pk-head"><div style="display:flex;align-items:center;gap:6px"><button class="icon-btn" data-a="pickback" aria-label="${T("back")}">${ic("back")}</button><h3 style="margin:0">${esc(T("pk_title", host(p.relay)))}</h3></div>
    ${known ? `<div class="seg"><button class="${p.miss ? "on" : ""}" data-a="pkmode" data-x="1">${T("pk_mode_miss", all.filter(x => x.needs).length)}</button><button class="${p.miss ? "" : "on"}" data-a="pkmode" data-x="">${T("pk_mode_all", all.length)}</button></div>` : ""}
    <input id="pk-q" class="in" placeholder="${T("pk_search")}" value="${esc(p.q)}" autocapitalize="off">
    <div class="pk-links">${known && okMiss.length ? `<button class="btn t small" data-a="pkallmiss">${T("pk_select_missing", okMiss.length)}</button>` : "<span></span>"}<span id="pk-clear"></span></div></div>
    <div class="pk-body" id="pk-body"></div><div class="pk-bar" id="pk-bar"></div></div>`);
  $(".sheet").classList.add("tall");
  pickBody();
}
function pickBody() {
  const p = st.pk, sn = snap(), all = pickItems(sn, p.relay), needle = p.q.trim().toLowerCase();
  const shown = all.filter(x => (!p.miss || x.needs) && (!needle || x.label.toLowerCase().includes(needle)));
  const groups = [...new Set(shown.map(x => x.group))];
  let h = groups.length ? "" : `<p class="muted">${T("pk_nothing")}</p>`;
  for (const g of groups) {
    const items = shown.filter(x => x.group === g), can = items.filter(x => !x.blocked), on = can.filter(x => p.sel.has(x.key)).length;
    const cls = on === 0 ? "" : on === can.length ? "on" : "mid", open = p.open.has(g) || !!needle, tot = all.filter(x => x.group === g);
    const sub = (p.miss ? TP("pk_group_miss", items.length) : T("pk_group_all", tot.length, tot.filter(x => x.needs && sn.reached.has(p.relay)).length)) + (on ? ` · <b class="acc-t">${T("pk_chosen", on)}</b>` : "");
    h += `<div class="fold"><div class="fh"><button class="cb ${cls}" data-a="pkgroup" data-x="${esc(g)}" ${can.length ? "" : "disabled"} aria-label="${esc(g)}">${cls === "on" ? "✓" : cls === "mid" ? "–" : ""}</button>
      <button class="fn" data-a="pkfold" data-x="${esc(g)}"><b>${esc(g)}</b><span>${sub}</span></button><button class="chev ${open ? "open" : ""}" data-a="pkfold" data-x="${esc(g)}" aria-label="${esc(g)}">›</button></div>`;
    if (open) {
      const lim = p.more.has(g) ? items.length : 6;
      h += items.slice(0, lim).map(x => `<button class="it ${x.key === p.cur ? "here" : ""}" ${x.blocked ? "disabled" : `data-a="pksel" data-x="${esc(x.key)}"`}>
        <span class="cb ${p.sel.has(x.key) ? "on" : ""}">${p.sel.has(x.key) ? "✓" : ""}</span>
        <span class="n"><b>${esc(x.label)}${x.key === p.cur ? ` <span class="badge acc">${T("pk_here")}</span>` : ""}</b><span>${esc([x.parts ? TP("parts", x.parts) : null, size(x.bytes)].filter(Boolean).join(" · "))}${x.blocked ? `<span class="why">${ic("warn")} ${esc(x.blocked)}</span>` : ""}</span></span>${stLabel(x.state)}</button>`).join("");
      if (items.length > lim) h += `<button class="more" data-a="pkmore" data-x="${esc(g)}">${T("pk_more", items.length - lim)}</button>`;
    }
    h += `</div>`;
  }
  $("#pk-body").innerHTML = h;
  const ch = all.filter(x => p.sel.has(x.key)), ev = ch.reduce((a, x) => a + x.ev.length, 0);
  $("#pk-clear").innerHTML = p.sel.size ? `<button class="btn t small muted" data-a="pkclear">${T("pk_clear")}</button>` : "";
  $("#pk-bar").innerHTML = `<div class="small muted">${ch.length ? `${TP("pk_items", ch.length)} · ${TP("pk_events", ev)} · ${size(ch.reduce((a, x) => a + x.bytes, 0))}` : T("pk_choose")}</div>
    <button class="btn p block" data-a="pkgo" ${ch.length ? "" : "disabled"}>${ch.length ? T("pk_go", ch.length, host(p.relay)) : T("pk_choose")}</button>`;
}
const FILTERS = [["all", "ri_f_all"], ["paid", "ri_f_paid"], ["auth", "ri_f_auth"], ["nodel", "ri_f_nodel"], ["down", "ri_f_down"], ["low", "rel_f_low"]];
// ---------- Buscar en todas las cuentas y carpetas (TAN-004) ----------
// Por nombre y, si se pide, dentro del contenido (descifrado con el firmante de cada cuenta). Solo en memoria:
// st.scache (cuenta|clave → texto) se vacía al salir de esta pantalla; nunca se guarda un índice.
st.scache = {};
async function searchAll(q, content) {
  const needle = q.trim().toLowerCase(); if (!needle) return;
  if (st.sa) st.sa.cancel = true;
  const sa = st.sa = { q, content, running: true, hits: [], notes: {}, done: 0, total: st.accounts.length, cur: null };
  render();
  for (const [i, a] of st.accounts.entries()) {
    if (sa.cancel) return;
    sa.cur = a.pubkey; sa.done = i; render();
    let sn = st.snaps[a.pubkey];
    if (!sn) { try { sn = st.snaps[a.pubkey] = await load(a.pubkey); } catch { sa.notes[a.pubkey] = "sa_note_offline"; continue; } }
    let dec = content && canSign(a);
    if (content && !canSign(a)) sa.notes[a.pubkey] = "sa_note_readonly";
    const items = [...sn.entries.map(e => ["e:" + e.d, e.d, e.app, e.events]), ...sn.lists.map(l => ["l:" + address(l), listTitle(l), "", [l]])];
    for (const [key, label, app, ev] of items) {
      if (sa.cancel) return;
      if (label.toLowerCase().includes(needle) || (app && appName(app).toLowerCase().includes(needle))) { sa.hits.push({ pk: a.pubkey, key, label, app, snippet: null }); continue; }
      if (!dec) continue;
      const ck = a.pubkey + "|" + key;
      let text = st.scache[ck];
      if (text == null) { try { text = st.scache[ck] = await comparable(a, ev); } catch (e) { if (e?.code !== "unreadable") { sa.notes[a.pubkey] = "sa_note_signer"; dec = false; } continue; } }
      const at = text.toLowerCase().indexOf(needle);
      if (at >= 0) { const f = Math.max(0, at - 30), t = Math.min(text.length, at + needle.length + 50); sa.hits.push({ pk: a.pubkey, key, label, app, snippet: (f ? "…" : "") + text.slice(f, t).replace(/\n/g, " ") + (t < text.length ? "…" : "") }); }
    }
    // Actividad (TAN-006): notas, artículos y archivos, que ya son públicos (de la cuenta abierta, o de otra si ya se leyó)
    if (a.pubkey === st.active && !sn.act) await loadActivity(a.pubkey);
    for (const e of st.snaps[a.pubkey]?.act?.events.values() || []) {
      if (sa.cancel) return;
      if (![1, 30023, 30024, 1063, 20, 21, 22].includes(e.kind)) continue;
      const text = evTitle(e) + " · " + e.content, at = text.toLowerCase().indexOf(needle);
      if (at >= 0) { const f = Math.max(0, at - 30), t = Math.min(text.length, at + needle.length + 50); sa.hits.push({ pk: a.pubkey, key: "v:" + e.id, label: evTitle(e).slice(0, 80), act: true, snippet: (f ? "…" : "") + text.slice(f, t).replace(/\n/g, " ") + (t < text.length ? "…" : "") }); }
    }
    if (st.sa === sa) render();
  }
  sa.running = false; sa.cur = null; sa.done = sa.total; if (st.sa === sa) render();
}
function searchView(sn, r) {
  const sa = st.sa && st.sa.q === r.q ? st.sa : null, content = r.content ?? sa?.content ?? false;
  let h = `<label class="search">${ic("search")}<input id="sa-q" placeholder="${T("sa_hint")}" value="${esc(r.q || "")}" autocomplete="off"></label>
    <label class="chk" style="display:flex;gap:8px;align-items:center;padding:6px 10px"><input type="checkbox" id="sa-c" ${content ? "checked" : ""} data-a="sacontent"> ${T("sa_content")}</label>
    ${content ? `<p class="small muted" style="padding:0 10px">${T("sa_content_note")}</p>` : ""}
    <div class="stack" style="padding:0 6px"><button class="btn block p" data-a="sago" ${sa?.running ? "disabled" : ""}>${T("sa_go")}</button></div>`;
  if (sa?.running) { const w = st.accounts.find(a => a.pubkey === sa.cur); h += `<p class="small muted" style="padding:6px 10px">${w ? esc(T("sa_progress", nameOf(w), sa.done + 1, sa.total)) : T("loading")}</p>`; }
  if (!sa) return h;
  h += `<div class="sec">${TP("results", sa.hits.length)}</div>`;
  if (!sa.running && !sa.hits.length) h += `<p class="muted" style="padding:10px">${T("search_none")}</p>`;
  for (const a of st.accounts) {
    const hs = sa.hits.filter(x => x.pk === a.pubkey); if (!hs.length && !sa.notes[a.pubkey]) continue;
    h += `<div class="sahead">${avatar(a)}<b>${esc(nameOf(a))}</b>${sa.notes[a.pubkey] ? `<span class="small muted">${T(sa.notes[a.pubkey])}</span>` : ""}</div>`;
    h += hs.map(x => `<button class="row" data-a="saopen" data-x='${J({ pk: x.pk, key: x.key })}'><span class="t"><div class="n">${esc(x.label)}</div><div class="m">${esc([x.act ? T("tab_activity") : x.app ? appName(x.app) : null, x.snippet == null ? T("sa_in_name") : null].filter(Boolean).join(" · "))}</div>${x.snippet ? `<div class="small">${esc(x.snippet)}</div>` : ""}</span></button>`).join("");
  }
  if (sa.content) h += `<p class="small muted" style="padding:10px">${T("sa_kiroku")}</p>`;
  return h;
}

// ---------- Datos en riesgo (TAN-003) ----------
/** Solo en un relay, solo en relays de 1–2★, o que algún relay perdió (y sigue sin tener). Solo relays que respondieron. */
function riskOf(sn) {
  if (sn._risk && sn._riskAct === sn.act && sn._riskDone === !!sn.act?.done) return sn._risk;
  const pk = sn.pubkey, lost = Stats.get().lost || {}, out = [];
  const items = [...sn.entries.map(e => ["e:" + e.d, e.events]), ...sn.lists.map(l => ["l:" + address(l), [l]])];
  for (const [key, ev] of items) {
    const cs = copiesOf(sn, ev).filter(c => sn.reached.has(c.relay));
    const holders = cs.filter(c => c.state !== "missing" && c.state !== "unknown").map(c => c.relay);
    if (!holders.length) continue;
    const addrs = new Set(ev.map(address));
    const lostBy = cs.filter(c => c.state === "missing" && Object.keys(lost[c.relay] || {}).some(a => addrs.has(a) && a.split(":")[1] === pk)).map(c => c.relay);
    const why = [];
    if (holders.length === 1) why.push(T("risk_only_one", host(holders[0])));
    if (holders.every(r => (ratingOf(signalsOf(r))?.stars ?? 3) <= 2)) why.push(T("risk_low"));
    if (lostBy.length) why.push(T("risk_lost", lostBy.map(host).join(", ")));
    if (why.length) out.push({ key, why });
  }
  // Actividad (TAN-006): lo que solo está en un relay, solo en relays de 1–2★ o ya en ninguno (solo en caché)
  if (sn.act?.done) for (const e of sn.act.events.values()) {
    const key = "v:" + e.id;
    if (sn.act.cacheOnly.has(e.id)) { out.push({ key, why: [T("risk_cache")] }); continue; }
    const holders = holdersOf(sn, e); if (!holders.length) continue;
    const why = [];
    if (holders.length === 1) why.push(T("risk_only_one", host(holders[0])));
    if (holders.every(r => (ratingOf(signalsOf(r))?.stars ?? 3) <= 2)) why.push(T("risk_low"));
    if (why.length) out.push({ key, why });
  }
  sn._risk = out; sn._riskAct = sn.act; sn._riskDone = !!sn.act?.done;
  return out;
}
function risk(sn) {
  const items = riskOf(sn);
  let h = `<p class="small muted" style="padding:4px 10px">${T("risk_intro")}</p>`;
  if (!selOn() && items.length) h += `<div class="stack" style="padding:0 6px"><button class="btn block" data-a="selstart">${T("risk_choose")}</button></div>`;
  if (!items.length) return h + `<p class="muted" style="padding:10px">${T("risk_none")}</p>`;
  for (const x of items) {
    const v = x.key.startsWith("v:") ? actEv(x.key.slice(2)) : null;
    const e = x.key.startsWith("e:") ? sn.entries.find(y => "e:" + y.d === x.key) : null, l = e || v ? null : sn.lists.find(y => "l:" + address(y) === x.key);
    h += (v ? evRow(sn, v) : e ? entryRow(e, true) : l ? listRow(l) : "") + `<div class="small riskwhy">${ic("warn")} ${esc(x.why.join(" · "))}</div>`;
  }
  return h;
}

// ---------- Actividad (TAN-006) ----------
// Todo lo firmado por la cuenta, por carpetas. Se carga al entrar en Actividad, Relés o Herramientas (no al abrir Tansu).
// Por relay: qué ids tiene (puntos y %). Copia local (IndexedDB) de lo firmado, tal cual, para saber qué ya no está en ningún relay.
const PAGE = 500, MAX_PAGES = 20, LINK = /https?:\/\/|www\.|t\.me\/|\.onion\b/i;
const normText = t => String(t || "").toLowerCase().replace(/https?:\/\/\S+/g, "url").replace(/\s+/g, " ").trim();
/** Lee un filtro de un relay página a página (cada relay con su «until»), hasta que no llegue nada nuevo. */
async function pageRelay(url, filter) {
  const got = new Map(); let until = null, reached = false;
  for (let i = 0; i < MAX_PAGES; i++) {
    const [r] = await N.queryEach([url], [{ ...filter, limit: PAGE, ...(until != null ? { until } : {}) }], 9000);
    if (!r?.reached) break;
    reached = true;
    const fresh = r.events.filter(e => !got.has(e.id));
    fresh.forEach(e => got.set(e.id, e));
    if (!fresh.length) break;
    const oldest = Math.min(...r.events.map(e => e.created_at));
    until = until === oldest ? oldest - 1 : oldest;
  }
  return { url, reached, events: [...got.values()] };
}
async function pageEach(relays, filter) { return Promise.all(relays.map(u => pageRelay(u, filter))); }
const isActKind = k => k !== APP_DATA && (!LIST_KINDS[k] || k === 10050);
async function loadActivity(pk, force) {
  const sn = st.snaps[pk]; if (!sn) return;
  if (sn.act && !force && (sn.act.loading || sn.act.done)) return;
  const act = sn.act = { loading: true, done: false, events: new Map(), at: {}, reached: new Set(), cacheOnly: new Set(), folders: {}, counts: sn.act?.counts || {}, rep: sn.act?.rep || null };
  if (st.active === pk) render();
  const relays = sn.relays, add = (url, e) => { act.events.set(e.id, e); (act.at[url] ||= new Set()).add(e.id); };
  try {
    const zr = zapRelays(sn);
    const [mine, wraps, receipts] = await Promise.all([pageEach(relays, { authors: [pk] }), pageEach(relays, { kinds: [1059], "#p": [pk] }), pageEach(zr, { kinds: [9735], "#P": [pk] })]);
    // 2.ª vuelta: los relés que piden las peticiones encontradas
    const more = zapHintRelays(receipts.flatMap(r => r.events).map(zapReq).filter(Boolean), new Set(zr));
    if (more.length) receipts.push(...await pageEach(more, { kinds: [9735], "#P": [pk] }));
    act.zapRelays = receipts.filter(r => r.reached).length;
    const ok = new Map(), good = e => { if (!ok.has(e.id)) ok.set(e.id, N.verify(e)); return ok.get(e.id); };
    for (const r of mine) { if (r.reached) act.reached.add(r.url); for (const e of r.events) if (e.pubkey === pk && isActKind(e.kind) && good(e)) add(r.url, e); }
    // NIP-17: los sobres (1059) van firmados con una clave de un solo uso; se cuentan los dirigidos a esta cuenta
    for (const r of wraps) for (const e of r.events) if (e.tags.some(t => t[0] === "p" && t[1] === pk) && good(e)) add(r.url, e);
    // Zaps enviados: la petición (9734) firmada por la cuenta va dentro del recibo (9735, etiqueta P)
    for (const r of receipts) for (const rc of r.events) {
      if (!good(rc)) continue;
      let z; try { z = JSON.parse(tag(rc, "description") || ""); } catch { continue; }
      // Solo cuenta como «está en este relé» si es uno de los tuyos; los demás sirven para encontrarlo (y sumarlo)
      if (z?.kind === 9734 && z.pubkey === pk && good(z)) { if (relays.includes(r.url)) add(r.url, z); else if (!act.events.has(z.id)) act.events.set(z.id, z); (act.receipt ||= {})[z.id] = rc; }
    }
    // Reemplazables (perfil, seguidos, relays…): solo la versión más nueva, y por dirección en el índice de cada relay
    act.addr = {};
    for (const [url, ids] of Object.entries(act.at)) {
      const m = act.addr[url] = {};
      for (const id of ids) { const e = act.events.get(id); if (!isRepl(e.kind)) continue; const a = address(e), o = m[a]; if (!o || e.created_at > o.at || (e.created_at === o.at && e.id < o.id)) m[a] = { id: e.id, at: e.created_at }; }
    }
    mergeAddr(sn);
    const newest = new Map(); for (const e of act.events.values()) if (isRepl(e.kind)) { const a = address(e), o = newest.get(a); if (!o || e.created_at > o.created_at) newest.set(a, e); }
    for (const e of [...act.events.values()]) if (isRepl(e.kind) && newest.get(address(e)) !== e) act.events.delete(e.id);
    // Lo que tenemos guardado y ya no devuelve ningún relay: se pregunta por id (puede que solo no entrase en las páginas)
    const store = [...act.events.values()].filter(e => !isRepl(e.kind));
    try { await DB.evPut(pk, store); } catch {}
    let cached = []; try { cached = (await DB.evAll(pk)).filter(e => !isRepl(e.kind) && !act.events.has(e.id)); } catch {}
    if (cached.length) {
      for (let i = 0; i < cached.length; i += 200) {
        const res = await N.queryEach(relays, [{ ids: cached.slice(i, i + 200).map(e => e.id) }], 8000);
        for (const r of res) for (const e of r.events) if (good(e)) add(r.url, e);
      }
      const deleted = new Set([...act.events.values()].filter(e => e.kind === DELETION).flatMap(e => e.tags.filter(t => t[0] === "e").map(t => t[1])));
      const gone = cached.filter(e => !act.events.has(e.id));
      try { await DB.evDel(gone.filter(e => deleted.has(e.id)).map(e => e.id)); } catch {}
      for (const e of gone) if (!deleted.has(e.id) && N.verify(e)) { act.events.set(e.id, e); act.cacheOnly.add(e.id); }
    }
    act.folders = {};
    for (const e of [...act.events.values()].sort((a, b) => b.created_at - a.created_at)) (act.folders[folderOf(e)] ||= []).push(e);
    act.done = true;
  } catch { act.failed = true; }
  act.loading = false;
  if (st.active === pk) render();
}
/** Las direcciones de la actividad (perfil, seguidos, relays…) van al índice por relay de la instantánea. */
function mergeAddr(sn) { for (const [url, m] of Object.entries(sn.act?.addr || {})) { const t = sn.index[url] ||= {}; for (const [a, v] of Object.entries(m)) if (!t[a] || v.at > t[a].at) t[a] = v; } }
/** Tras copiar o borrar en un relay, se apunta ahí mismo (sin volver a leer toda la actividad). */
function markAt(relay, events, has) {
  const sn = snap(), act = sn?.act; if (!act) return;
  for (const e of events) {
    if (!act.events.has(e.id)) continue;
    const s = act.at[relay] ||= new Set(); has ? s.add(e.id) : s.delete(e.id);
    if (has) act.cacheOnly.delete(e.id);
    if (isRepl(e.kind)) { const m = act.addr[relay] ||= {}; if (has) m[address(e)] = { id: e.id, at: e.created_at }; else delete m[address(e)]; const t = sn.index[relay] ||= {}; if (has) t[address(e)] = { id: e.id, at: e.created_at }; else if (t[address(e)]?.id === e.id) delete t[address(e)]; }
  }
  sn._risk = null;
}
const actOf = () => snap()?.act;
const actEv = id => actOf()?.events.get(id);
/** Relays de la cuenta que tienen el evento (de los que respondieron). */
const holdersOf = (sn, e) => sn.relays.filter(r => sn.reached.has(r) && copiesOf({ ...sn, relays: [r] }, [e])[0].state !== "missing");
const isReply = e => e.kind === 1 && e.tags.some(t => t[0] === "e");
/** Seguidos (kind 3 de la cuenta) y silenciados (10000: público y, si ya se descifró, privado). */
function followsSet() { const c = (actOf()?.folders.account || []).find(e => e.kind === 3); return new Set((c?.tags || []).filter(t => t[0] === "p" && typeof t[1] === "string").map(t => t[1].trim().toLowerCase()).filter(pk => /^[0-9a-f]{64}$/.test(pk))); }
function mutedSet() {
  const sn = snap(), l = sn?.lists.find(e => e.kind === 10000); if (!l) return new Set();
  return new Set([...l.tags, ...(st.listPriv[address(l)] || [])].filter(t => t[0] === "p").map(t => t[1]));
}

// ---------- Respuestas y pistas de spam (dentro de la ficha de cada nota; nunca se marca nada solo) ----------
async function loadReplies(pk, evs) {
  const sn = st.snaps[pk], act = sn?.act; if (!act) return;
  const R = act.rep ||= { by: {}, loaded: new Set(), profiles: {}, old: {}, same: {}, text: {} };
  const todo = evs.filter(e => !R.loaded.has(e.id) && (e.kind === 1 || e.kind === 30023)); if (!todo.length) return;
  todo.forEach(e => R.loaded.add(e.id));
  const notes = todo.filter(e => e.kind === 1), arts = todo.filter(e => e.kind !== 1), got = [];
  try {
    for (let i = 0; i < notes.length; i += 100) got.push(...await N.query(sn.relays, [{ kinds: [1], "#e": notes.slice(i, i + 100).map(e => e.id), limit: 3000 }], 8000));
    for (let i = 0; i < arts.length; i += 100) { const as = arts.slice(i, i + 100).map(address); got.push(...await N.query(sn.relays, [{ kinds: [1, 1111], "#a": as, limit: 3000 }, { kinds: [1111], "#A": as, limit: 3000 }], 8000)); }
  } catch {}
  const ids = new Set(todo.map(e => e.id)), addrs = new Map(arts.map(e => [address(e), e.id]));
  for (const r of got) {
    const to = new Set();
    for (const t of r.tags) { if (t[0] === "e" && ids.has(t[1])) to.add(t[1]); if ((t[0] === "a" || t[0] === "A") && addrs.has(t[1])) to.add(addrs.get(t[1])); }
    if (!to.size || !N.verify(r)) continue;
    for (const id of to) { const l = R.by[id] ||= []; if (!l.some(x => x.id === r.id)) l.push(r); }
  }
  R.text = {}; for (const l of Object.values(R.by)) for (const r of l) { const k = normText(r.content); if (k.length >= 8) R.text[k] = (R.text[k] || 0) + 1; }
  if (st.active === pk) render();
  await loadReplyAuthors(pk);
}
/** Perfil (kind 0), si la cuenta tiene algo de hace más de 30 días y cuánto repite el mismo texto en sus últimas notas. */
async function loadReplyAuthors(pk) {
  const sn = st.snaps[pk], R = sn?.act?.rep; if (!R) return;
  const fol = followsSet(), who = [...new Set(Object.values(R.by).flat().map(r => r.pubkey))].filter(x => x !== pk && !(x in R.profiles));
  if (!who.length) return;
  const rel = [...new Set([...sn.relays, ...INDEXERS])];
  try {
    for (let i = 0; i < who.length; i += 100) {
      const b = who.slice(i, i + 100), evs = await N.query(rel, [{ kinds: [0], authors: b }], 7000);
      for (const x of b) { const e = evs.filter(y => y.pubkey === x).sort((p, q) => q.created_at - p.created_at)[0]; let o = null; try { o = e ? JSON.parse(e.content || "{}") : null; } catch {}
        R.profiles[x] = o ? { name: (o.display_name || o.name || "").trim() || null, picture: o.picture || null, about: o.about || "", web: o.website || "" } : null; }
    }
    const cut = now() - 30 * 86400, susp = who.filter(x => !fol.has(x));
    for (let i = 0; i < susp.length; i += 20) {
      const b = susp.slice(i, i + 20);
      const [recent, old] = await Promise.all([N.query(sn.relays, [{ kinds: [1], authors: b, limit: 500 }], 7000), N.query(rel, [{ authors: b, until: cut, limit: 60 }], 7000)]);
      for (const x of b) {
        R.old[x] = old.some(e => e.pubkey === x);
        const c = {}; for (const e of recent) if (e.pubkey === x) { const k = normText(e.content); if (k.length >= 8) c[k] = (c[k] || 0) + 1; }
        R.same[x] = Math.max(0, ...Object.values(c));
      }
    }
  } catch {}
  if (st.active === pk) render();
}
/** Pistas de una respuesta: sin perfil, cuenta nueva, el mismo texto muchas veces, enlaces. */
function hintsOf(r) {
  const R = actOf()?.rep, h = []; if (!R) return h;
  if (R.profiles[r.pubkey] === null) h.push(["noprof"]);
  if (R.old[r.pubkey] === false) h.push(["new"]);
  const same = Math.max(R.text[normText(r.content)] || 0, R.same[r.pubkey] || 0);
  if (same >= 3) h.push(["same", same]);
  if (LINK.test(r.content) || LINK.test(R.profiles[r.pubkey]?.about || "")) h.push(["link"]);
  return h;
}
/** «Posible spam»: de alguien a quien no sigues y con dos pistas o más (o el mismo texto repetido). Solo una sugerencia. */
const maybeSpam = (r, fol = followsSet(), me = acc()?.pubkey) => r.pubkey !== me && !fol.has(r.pubkey) && (h => h.length >= 2 || h.some(x => x[0] === "same"))(hintsOf(r));
const repliesOf = id => actOf()?.rep?.by[id] || null;
async function loadCounts(e) {
  const act = actOf(); if (!act || act.counts[e.id]) return;
  act.counts[e.id] = { loading: true };
  const f = e.kind === 1 ? { "#e": [e.id] } : { "#a": [address(e)] };
  try {
    const got = (await N.query(snap().relays, [{ kinds: [7, 6, 16, 9735], ...f, limit: 3000 }], 8000)).filter(x => x.pubkey !== e.pubkey || x.kind === 9735);
    let sats = 0; for (const z of got.filter(x => x.kind === 9735)) { try { sats += Math.floor(+(JSON.parse(tag(z, "description") || "{}").tags || []).find(t => t[0] === "amount")?.[1] / 1000 || 0); } catch {} }
    act.counts[e.id] = { likes: got.filter(x => x.kind === 7).length, reposts: got.filter(x => x.kind === 6 || x.kind === 16).length, zaps: got.filter(x => x.kind === 9735).length, sats };
  } catch { act.counts[e.id] = {}; }
  render();
}

// ---------- Actividad más completa y enlace a cada evento (TAN-010) ----------
// Nombres de las personas a las que respondes, reaccionas o haces zap (perfil, kind 0; NIP-05 solo si se comprueba),
// la nota a la que va cada cosa (un trozo) y un enlace público a cada evento: oluengo.github.io/tansu/e/#nevent1…
const SITE = "https://oluengo.github.io/tansu";
const people = {}, peopleAsk = new Map(), refs = new Map(), refsAsk = new Set();
const PEOPLE_MAX = 2000;
let peopleT = 0;
const savePeople = () => { const k = Object.keys(people); if (k.length > PEOPLE_MAX) k.slice(0, k.length - PEOPLE_MAX).forEach(x => delete people[x]); clearTimeout(peopleT); peopleT = setTimeout(() => kvSave("people", people), 300); };
// después de cargar el script (DB se define más abajo)
const peopleReady = Promise.resolve().then(() => kvLoad("people", {})).then(o => { for (const [k, v] of Object.entries(o || {})) if (!people[k]) people[k] = v; render(); });
function personName(pk) {
  if (!pk) return "?";
  const a = st.accounts.find(x => x.pubkey === pk); if (a) return nameOf(a);
  const p = people[pk] || actOf()?.rep?.profiles?.[pk];
  return p?.name ? "@" + p.name : shortNpub(pk);
}
const personNip05 = pk => people[pk]?.nip05ok ? people[pk].nip05.replace(/^_@/, "") : null;
/** Nombre y npub juntos («@ana (npub1abc…wxyz)»); sin nombre, solo la npub. */
const personLabel = pk => { const n = personName(pk), s = shortNpub(pk || ""); return !pk ? "?" : n === s ? s : `${n} (${s})`; };
const personHtml = pk => !pk ? "<b>?</b>" : `<b>${esc(personName(pk))}</b>${personName(pk) !== shortNpub(pk) ? ` <span class="muted">(${esc(shortNpub(pk))})</span>` : ""}${personNip05(pk) ? ` <span class="muted">· ${esc(personNip05(pk))} ✓</span>` : ""}`;
/** Comprueba NIP-05: el dominio dice que ese nombre es esta clave. Si no se puede comprobar, no se enseña. */
async function checkNip05(pk) {
  const p = people[pk], m = /^([^@\s]+)@([a-z0-9.-]+\.[a-z]{2,})$/i.exec(p?.nip05 || "");
  if (!m) return;
  try {
    const ctl = new AbortController(), t = setTimeout(() => ctl.abort(), 5000);
    const r = await fetch(`https://${m[2]}/.well-known/nostr.json?name=${encodeURIComponent(m[1])}`, { signal: ctl.signal, credentials: "omit", referrerPolicy: "no-referrer" });
    clearTimeout(t);
    const j = await r.json(); p.nip05ok = j?.names?.[m[1]] === pk || j?.names?.[m[1].toLowerCase()] === pk;
  } catch { p.nip05ok = false; }
}
/** Perfiles (kind 0) de las personas que salen, por tandas y en caché (en este navegador). */
const str = v => typeof v === "string" ? v.trim() : "";
/** El evento más reciente con firma válida (solo se comprueba lo necesario, no todas las copias de todos los relés). */
const latestValid = l => [...new Map(l.map(e => [e.id, e])).values()].sort((a, b) => b.created_at - a.created_at).find(e => N.verify(e));
async function loadPeople(pks) {
  // Solo claves válidas (una «p» mal formada hace que el relé rechace la tanda entera) y en tandas de 50
  const DAY = 864e5, miss = [...new Set(pks.map(pk => String(pk || "").trim().toLowerCase()))].filter(pk => /^[0-9a-f]{64}$/.test(pk) && Date.now() - (peopleAsk.get(pk) || 0) > 120e3 && (!people[pk] || !("uname" in people[pk]) || (!people[pk].name && Date.now() - (people[pk].at || 0) > DAY)));
  if (!miss.length) return;
  miss.forEach(pk => peopleAsk.set(pk, Date.now()));
  const sn = snap(), relays = [...new Set([...INDEXERS, ...(sn?.relays || []), ...appRelays()])], nips = [];
  for (let i = 0; i < miss.length; i += 50) {
    const part = miss.slice(i, i + 50);
    let evs = [];
    try { evs = await N.query(relays, [{ kinds: [0], authors: part }], 8000); } catch {}
    // Si no llega nada de la tanda (relés que no contestan), no se apunta como «sin nombre»: se vuelve a pedir pasados 2 minutos
    if (!evs.length) continue;
    for (const pk of part) {
      const e = latestValid(evs.filter(x => x.pubkey === pk && x.kind === 0));
      let o = null; try { o = JSON.parse(e?.content || "{}"); } catch {}
      if (!o || typeof o !== "object") o = {};
      // Todo el perfil (para la ficha y el .csv); fotos y portada solo por https://
      const https = v => /^https:\/\//i.test(str(v)) ? str(v).slice(0, 500) : null;
      people[pk] = { name: (str(o.display_name) || str(o.name)).slice(0, 60) || null, uname: str(o.name).slice(0, 60) || null, dname: str(o.display_name).slice(0, 60) || null,
        nip05: str(o.nip05).slice(0, 100) || null, about: str(o.about).slice(0, 600), picture: https(o.picture), banner: https(o.banner),
        website: str(o.website).slice(0, 200) || null, lud16: str(o.lud16).slice(0, 120) || null, pdate: e?.created_at || null, at: Date.now() };
      if (people[pk].nip05) nips.push(pk);
    }
    render(); // los nombres, en cuanto llegan
  }
  savePeople(); render();
  // El NIP-05 después, sin retrasar los nombres
  for (let i = 0; i < nips.length; i += 20) { await Promise.all(nips.slice(i, i + 20).map(pk => checkNip05(pk).catch(() => {}))); render(); }
  savePeople(); render();
}
/** A qué evento va cada cosa: la nota respondida, reaccionada, compartida o con zap. */
function refOf(e) {
  const es = e.tags.filter(t => t[0] === "e" && t[1]);
  if (!es.length) return null;
  return (es.find(t => t[3] === "reply") || es.find(t => t[3] === "root" && e.kind === 1 && es.length === 1) || es[es.length - 1])[1];
}
function refEvent(e) {
  if (e.kind === 6) { try { const o = JSON.parse(e.content); if (o?.id && N.verify(o)) refs.set(o.id, o); } catch {} }
  const id = refOf(e); return id ? refs.get(id) || actEv(id) || null : null;
}
/** ¿Se buscó ya la nota a la que va (y no estaba)? */
function refMissing(e) { const id = refOf(e); return !!id && refs.has(id) && refs.get(id) === null && !actEv(id);
}
async function loadRefs(evs) {
  evs.forEach(e => refEvent(e));
  const ids = [...new Set(evs.map(refOf).filter(id => id && !refs.has(id) && !actEv(id) && !refsAsk.has(id)))];
  if (!ids.length) return;
  ids.forEach(id => refsAsk.add(id));
  // Las notas de otros suelen estar en sus relés: los de la cuenta, las pistas de la etiqueta «e» y los de Tansu
  const sn = snap(), hints = evs.flatMap(e => e.tags.filter(t => t[0] === "e" && /^wss:\/\//.test(t[2] || "")).map(t => t[2]));
  const relays = [...new Set([...sn.relays, ...hints.slice(0, 20), ...BUILTIN])].filter(u => !wsBlocked(u));
  for (let i = 0; i < ids.length; i += 150) {
    try { (await N.query(relays, [{ ids: ids.slice(i, i + 150) }], 6000)).filter(x => N.verify(x)).forEach(x => refs.set(x.id, x)); } catch {}
  }
  ids.forEach(id => { if (!refs.has(id)) refs.set(id, null); });
  loadPeople([...refs.values()].filter(Boolean).map(x => x.pubkey)); render();
}
/** Texto con las menciones nostr: cambiadas por nombres. */
function richText(t) {
  return esc(t).replace(/nostr:((?:npub|nprofile|note|nevent|naddr)1[02-9ac-hj-np-z]+)/g, (m, code) => {
    const d = N.decodeCode(code);
    if (d?.type === "npub" || d?.type === "nprofile") { const pk = d.type === "npub" ? d.data : d.data.pubkey; return `<span class="mention">${esc(personName(pk))}</span>`; }
    return `<a class="mention" href="${SITE}/e/#${code}" target="_blank" rel="noopener">${esc(code.slice(0, 12))}…</a>`;
  });
}
const plain = t => String(t || "").replace(/nostr:((?:npub|nprofile)1[02-9ac-hj-np-z]+)/g, (m, code) => { const d = N.decodeCode(code); return d ? personName(d.type === "npub" ? d.data : d.data.pubkey) : m; });
const LINKED = new Set([0, 1, 6, 7, 16, 20, 21, 22, 1063, 30023, 9734]);
/** Enlace público al evento (nunca a los mensajes privados ni a los borradores). Hasta 3 relés (wss://) que lo tienen. */
function eventLink(sn, e) {
  if (!LINKED.has(e.kind)) return null;
  const relays = holdersOf(sn, e).filter(r => r.startsWith("wss://"));
  if (e.kind === 9734) { const rc = sn.act?.receipt?.[e.id]; return rc ? `${SITE}/e/#${N.eventCode(rc, relays)}` : null; }
  return `${SITE}/e/#${N.eventCode(e, relays)}`;
}
// ---------- «Sigues» y «Te siguen» (pedido por Oscar el 25-12-2026; sin ID) ----------
// Solo para ver y abrir: Tansu no cambia la lista de seguidos. «Te siguen» es aproximado: Nostr no guarda seguidores,
// así que se buscan las listas de seguidos (kind 3) que incluyen tu npub, en tus relés y en los de Tansu (hasta 2.000).
const FOL_MAX = 2000, fol = {}, theirFollows = {};
// «Te siguen» se guarda en este navegador con su fecha: al entrar se enseña lo guardado y solo se vuelve a buscar
// si tiene más de 1 día (o al tocar «Actualizar»).
const FOL_DAY = 864e5, folRead = new Set();
async function loadFollowers(pk, force) {
  if (!pk) return;
  if (!fol[pk] && !folRead.has(pk)) { folRead.add(pk); const c = await kvLoad("fol:" + pk, null); if (c?.list && !fol[pk]) fol[pk] = { done: true, list: new Map(c.list), capped: !!c.capped, at: c.at }; }
  const F = fol[pk];
  if (F?.loading || (F?.done && !force && !F.failed && Date.now() - (F.at || 0) < FOL_DAY) || (F?.failed && !force)) return;
  fol[pk] = { loading: true, done: !!F?.done, list: F?.list || new Map(), at: F?.at, capped: F?.capped };
  const sn = snap(), relays = [...new Set([...(sn?.relays || []), ...appRelays()])];
  try {
    const evs = (await N.query(relays, [{ kinds: [3], "#p": [pk], limit: FOL_MAX }], 8000)).filter(e => e.pubkey !== pk && e.kind === 3);
    const by = new Map(); for (const e of evs) (by.get(e.pubkey) || by.set(e.pubkey, []).get(e.pubkey)).push(e);
    const m = new Map(); for (const [a, l] of by) { const e = latestValid(l); if (e) m.set(a, e.created_at); }
    if (!m.size && F?.list?.size) throw new Error("empty"); // los relés no contestan: se queda lo guardado
    fol[pk] = { done: true, list: m, capped: by.size >= FOL_MAX, at: Date.now() };
    kvSave("fol:" + pk, { at: fol[pk].at, capped: fol[pk].capped, list: [...m] });
  } catch { fol[pk] = F?.list?.size ? { ...F, loading: false, done: true, stale: true } : { done: true, failed: true, list: new Map() }; }
  render();
}
async function loadTheirFollows(pk) {
  if (theirFollows[pk] !== undefined) return;
  theirFollows[pk] = null;
  try {
    const e = (await N.query([...new Set([...INDEXERS, ...(snap()?.relays || []), ...appRelays()])], [{ kinds: [3], authors: [pk], limit: 1 }], 6000)).filter(N.verify).sort((a, b) => b.created_at - a.created_at)[0];
    theirFollows[pk] = e ? e.tags.filter(t => t[0] === "p").length : -1;
  } catch { theirFollows[pk] = -1; }
  render();
}
const followersOf = () => fol[acc()?.pubkey]?.list || new Map();
const npubUri = pk => "nostr:" + npub(pk);
const profileLink = pk => `${SITE}/e/#${N.eventCode({ kind: 0, pubkey: pk }, (snap()?.relays || []).filter(r => r.startsWith("wss://")))}`;
/** Personas de «Sigues» o «Te siguen», con su relación («os seguís», «no te sigue», «no le sigues»). */
function peopleOf(k) {
  const me = acc()?.pubkey, mine = followsSet(), theirs = followersOf();
  const pks = k === "follows" ? [...mine].filter(pk => /^[0-9a-f]{64}$/.test(pk) && pk !== me) : [...theirs.keys()];
  return pks.map(pk => ({ pk, mutual: mine.has(pk) && theirs.has(pk), iFollow: mine.has(pk), followsMe: theirs.has(pk) }));
}
// Posible spam (en «Te siguen»): no le sigues y no tiene perfil con nombre. Es una pista: nunca se marca nada solo.
const pSpam = p => !p.iFollow && !!people[p.pk] && !people[p.pk].name;
const P_FILTERS = k => k === "follows" ? ["all", "mutual", "notback", "nonip"] : ["all", "mutual", "notback", "spam"];
function peopleList(r) {
  const q = (r.q || "").trim().toLowerCase(), f = r.f || "all";
  return peopleOf(r.k).filter(p => (f === "all" || (f === "mutual" && p.mutual) || (f === "notback" && (r.k === "follows" ? !p.followsMe : !p.iFollow))
    || (f === "nonip" && !personNip05(p.pk)) || (f === "spam" && pSpam(p)))
    && (!q || (personLabel(p.pk) + " " + npub(p.pk) + " " + (people[p.pk]?.nip05 || "")).toLowerCase().includes(q)))
    .sort((a, b) => personName(a.pk).replace(/^@/, "").localeCompare(personName(b.pk).replace(/^@/, ""), lang));
}
const relTag = (k, p) => p.mutual ? `<span class="ok">${T("pp_mutual")}</span>` : k === "follows" ? `<span class="muted">${T("pp_notback_one")}</span>` : `<span class="warn-t">${T("pp_notfollowed_one")}</span>`;
// Fotos de todas las personas (de serie, sí; se quitan en Ajustes › Vista). Solo https://; si no carga, la inicial.
const photosOn = () => st.settings.photos !== false;
const pInitial = pk => esc(personName(pk).replace("@", "").slice(0, 1).toUpperCase() || "?");
const pAv = (pk, cls = "") => {
  const a = st.accounts.find(x => x.pubkey === pk); if (a) return avatar(a, cls);
  const pic = photosOn() ? people[pk]?.picture : null;
  return `<span class="av ${cls}">${pInitial(pk)}${pic ? `<img src="${esc(encodeURI(pic))}" alt="" loading="lazy" referrerpolicy="no-referrer" data-rm>` : ""}</span>`;
};
const personRow = (k, p) => `<div class="row prow"><button class="rowmain" data-a="go" data-x='${J({ v: "person", pk: p.pk })}'>${pAv(p.pk)}<span class="t"><div class="n">${personHtml(p.pk).replace(/ <span class="muted">· [^<]*✓<\/span>/, "")}</div><div class="m">${people[p.pk]?.nip05 ? esc(people[p.pk].nip05.replace(/^_@/, "")) + (personNip05(p.pk) ? " ✓" : " " + T("pp_nip_unchecked")) : T("pp_no_nip")} · ${relTag(k, p)}</div></span></button><a class="rowic" href="${esc(npubUri(p.pk))}" title="${T("pp_open_app")}" aria-label="${T("pp_open_app")}">${ic("open")}</a></div>`;
function peopleView(sn, r) {
  const w = actLoading(sn); if (w) return w;
  const me = acc().pubkey; loadFollowers(me);
  const F = fol[me], all = peopleOf(r.k), f = r.f || "all";
  const cnt = c => all.filter(p => c === "mutual" ? p.mutual : c === "notback" ? (r.k === "follows" ? !p.followsMe : !p.iFollow) : c === "nonip" ? !personNip05(p.pk) : c === "spam" ? pSpam(p) : true).length;
  let h = r.searching ? `<label class="search">${ic("search")}<input id="aq" data-in="aq" placeholder="${T("pp_q")}" value="${esc(r.q || "")}" autocomplete="off"></label>` : "";
  if (r.k === "followers" && F?.at) h += `<div class="savedline small muted">${F.loading ? T("pp_updating") : T("pp_saved", ago(Math.floor(F.at / 1000)))}${F.stale ? " · " + T("pp_saved_offline") : ""} · <button class="btn t small" data-a="folreload" ${F.loading ? "disabled" : ""}>${T("pp_refresh")}</button></div>`;
  h += `<div class="chips filters scroll">${P_FILTERS(r.k).map(c => `<button class="${c === f ? "on" : ""}" data-a="actf" data-x="${c}">${T("pp_c_" + (c === "notback" ? (r.k === "follows" ? "notback" : "notfollowed") : c))}${c === "all" ? "" : " · " + cnt(c)}</button>`).join("")}</div>`;
  if (r.k === "followers") h += `<p class="note warnbox">${T("pp_approx")}${F?.capped ? " " + T("pp_capped", FOL_MAX) : ""}</p>`;
  if (r.k === "followers" && F?.loading && !F.done) h += `<div class="center"><div class="spin" style="margin:16px auto 8px"></div><p class="small muted">${T("pp_loading")}</p></div>`;
  if (r.k === "followers" && F?.failed) h += `<p class="muted" style="padding:10px">${T("load_failed")} <button class="btn t" data-a="folreload">${T("retry")}</button></p>`;
  const l = peopleList(r), LIM = r.lim || 300;
  if (all.length) setTimeout(() => loadPeople(all.slice(0, 2000).map(p => p.pk)), 0);
  if (!l.length && !(r.k === "followers" && F?.loading && !F.done)) return h + `<p class="muted" style="padding:10px">${T(all.length ? "act_none_filter" : r.k === "follows" ? "pp_none_follows" : "pp_none_followers")}</p>`;
  h += l.slice(0, LIM).map(p => personRow(r.k, p)).join("");
  if (l.length > LIM) h += `<button class="btn t" style="margin:8px" data-a="actmore">${T("act_more", l.length - LIM)}</button>`;
  return h + `<p class="small muted" style="padding:10px">${T("pp_sorted")}</p>`;
}
/** Menú ⋮ de «Sigues» (copia, restaurar, versiones, versión en el dispositivo, .csv) y de «Te siguen» (solo .csv). */
function peopleMenu() {
  const r = cur(), mi = (a, i, t, x = "") => `<button class="row" data-a="${a}"${x}><span class="mic">${ic(i)}</span><span class="t"><div class="n">${t}</div></span></button>`;
  let h = "";
  if (r.k === "follows") {
    const n = followVersions().length;
    h += mi("fsave", "download", T("fv_save_json")) + mi("frestore", "upload", T("fv_restore_file")) + mi("fversions", "history", T("fv_versions") + (n ? " · " + n : ""))
      + mi("fdevice", "phone", T("fv_save_device")) + `<hr class="divider">`;
  }
  sheet(`<div class="pmenu">${h}${mi("pexport", "table", T("pp_export_all"))}</div>`);
}
/** Lo tuyo que va a esa persona: respuestas, reacciones, zaps y menciones (etiqueta p). */
const actWith = (sn, pk) => Object.values(sn.act?.folders || {}).flat().filter(e => e.kind !== 3 && e.tags.some(t => t[0] === "p" && t[1] === pk)).sort((a, b) => b.created_at - a.created_at);
// Relés que usa cada persona: su lista NIP-65 (kind 10002), «lee», «escribe» o las dos.
const relaysOf = {};
async function loadRelaysOf(pk) {
  if (relaysOf[pk] !== undefined) return;
  relaysOf[pk] = null;
  try {
    const e = latestValid((await N.query([...new Set([...INDEXERS, ...(snap()?.relays || []), ...appRelays()])], [{ kinds: [10002], authors: [pk], limit: 3 }], 6000)).filter(x => x.pubkey === pk && x.kind === 10002));
    relaysOf[pk] = e ? nip65rw(e) : [];
  } catch { relaysOf[pk] = []; }
  render();
}
const nip65rw = e => { const m = new Map(); for (const t of e.tags) if (t[0] === "r" && /^wss?:\/\//i.test(t[1] || "")) { const u = t[1].trim().replace(/\/+$/, ""), o = m.get(u) || { url: u, read: false, write: false }; if (t[2] === "read") o.read = true; else if (t[2] === "write") o.write = true; else o.read = o.write = true; m.set(u, o); } return [...m.values()].slice(0, 30); };
const rwText = x => T(x.read && x.write ? "pp_rw" : x.write ? "pp_w" : "pp_r");
const safeUrl = u => { const v = String(u || "").trim(); return /^https?:\/\//i.test(v) ? v : v && /^[a-z0-9.-]+\.[a-z]{2,}(\/\S*)?$/i.test(v) ? "https://" + v : null; };
function personView(sn, r) {
  const pk = r.pk; setTimeout(() => { loadPeople([pk]); loadTheirFollows(pk); loadRelaysOf(pk); if (sn.act?.done) loadFollowers(acc().pubkey); }, 0);
  const mine = followsSet(), theirs = followersOf(), p = people[pk] || {}, n = theirFollows[pk], withMe = sn.act?.done ? actWith(sn, pk) : [], rl = relaysOf[pk];
  const rel = mine.has(pk) && theirs.has(pk) ? T("pp_mutual_long") : mine.has(pk) ? T("pp_you_follow") : theirs.has(pk) ? T("pp_follows_you") : "";
  const web = safeUrl(p.website), ib = (i, t, tag) => tag.replace("%", `class="pib" title="${t}" aria-label="${t}"`).replace("$", ic(i));
  const banner = photosOn() && /^https:\/\//i.test(p.banner || "") ? `<img src="${esc(encodeURI(p.banner))}" alt="" loading="lazy" referrerpolicy="no-referrer" data-rm>` : "";
  let h = `<div class="pbanner">${banner}</div><div class="pprof">${pAv(pk, "xl")}
    <div class="pname">${esc(personName(pk))}</div>
    <div class="small muted">${p.nip05 ? esc(p.nip05.replace(/^_@/, "")) + (personNip05(pk) ? " ✓" : " " + T("pp_nip_unchecked")) + " · " : ""}<span class="mono">${esc(shortNpub(pk))}</span></div>
    <div class="picons">${ib("open", T("pp_open_app"), `<a % href="${esc(npubUri(pk))}">$</a>`)}${ib("globe", T("pp_open_web"), `<a % href="${esc(profileLink(pk))}" target="_blank" rel="noopener">$</a>`)}${ib("copy", T("pp_copy_npub"), `<button % data-a="copytext" data-x="${npub(pk)}">$</button>`)}${ib("share", T("pp_share"), `<button % data-a="evshare" data-x="${esc(profileLink(pk))}">$</button>`)}</div>
    ${p.about ? `<p class="pabout">${esc(plain(p.about))}</p>` : ""}
    ${web ? `<div class="pkv">${ic("link")} <a href="${esc(web)}" target="_blank" rel="noopener nofollow">${esc(web.replace(/^https?:\/\//, "").replace(/\/$/, ""))}</a></div>` : ""}
    ${p.lud16 ? `<div class="pkv">${ic("zap")} <span>${esc(p.lud16)}</span></div>` : ""}
    <div class="small muted">${[rel, n > 0 ? T("pp_they_follow", n.toLocaleString(lang)) : "", p.pdate ? T("pp_profile_of", fmtDay(p.pdate)) : ""].filter(Boolean).join(" · ")}</div></div>`;
  h += `<div class="sec">${T("pp_relays")}${rl?.length ? " · " + rl.length : ""}</div>`;
  h += rl === null || rl === undefined ? `<p class="small muted" style="padding:6px 14px">${T("pp_relays_wait")}</p>` : !rl.length ? `<p class="small muted" style="padding:6px 14px">${T("pp_relays_none")}</p>`
    : `<div class="group prls">${rl.map(x => `<div class="prl">${ic("relay")}<span class="mono">${esc(x.url)}</span><span class="small muted">${rwText(x)}</span></div>`).join("")}</div>`;
  if (withMe.length) h += `<div class="sec">${T("pp_with_you")}</div><button class="row" data-a="go" data-x='${J({ v: "pact", pk })}'><span class="t"><div class="n">${TP("pp_with_n", withMe.length)}</div><div class="m">${T("pp_last", ago(withMe[0].created_at))}</div></span><span class="chev">›</span></button>`;
  return h;
}
const fmtDay = sec => new Date(sec * 1000).toLocaleDateString(lang, { day: "2-digit", month: "2-digit", year: "numeric" });
// ---------- Copia y versiones de tu lista de seguidos (pedido por Oscar el 26-12-2026; sin ID) ----------
// Versiones: las que guardan los relés (tuyos, de Tansu e índices) y las que guardas tú en este dispositivo (solo a mano, hasta 20).
// Restaurar siempre enseña qué cambia; firma una lista nueva (la actual va antes a la papelera); solo lectura: ver, no restaurar.
const FV_MAX = 20;
const myFollows = () => (actOf()?.folders.account || []).find(e => e.kind === 3) || null;
// Versiones guardadas a mano en el dispositivo (IndexedDB, TAN-014); en memoria mientras la app está abierta
const fverCache = {};
const devVersions = pk => { if (!(pk in fverCache)) { fverCache[pk] = []; kvLoad("fver:" + pk, []).then(l => { fverCache[pk] = l || []; render(); }); } return fverCache[pk]; };
const setDevVersions = (pk, l) => { fverCache[pk] = l; kvSave("fver:" + pk, l); };
const fvState = {};
function followVersions() {
  const pk = acc()?.pubkey, cur0 = myFollows(), m = new Map();
  const add = (e, where) => { if (!e || e.kind !== 3 || e.pubkey !== pk) return; const o = m.get(e.id) || { ev: e, relays: new Set(), device: false }; if (where === "device") o.device = true; else if (where) o.relays.add(where); m.set(e.id, o); };
  if (cur0) add(cur0, null);
  for (const [url, l] of Object.entries(fvState[pk]?.byRelay || {})) l.forEach(e => add(e, url));
  devVersions(pk).forEach(e => add(e, "device"));
  if (cur0) { const sn = snap(); holdersOf(sn, cur0).forEach(u => m.get(cur0.id).relays.add(u)); }
  return [...m.values()].sort((a, b) => b.ev.created_at - a.ev.created_at);
}
async function loadFollowVersions(force) {
  const pk = acc()?.pubkey; if (!pk || (fvState[pk] && !force)) return;
  fvState[pk] = { loading: true, byRelay: {} };
  const sn = snap(), relays = [...new Set([...(sn?.relays || []), ...BUILTIN, ...INDEXERS])].filter(u => !wsBlocked(u)), byRelay = {};
  try {
    const res = await N.queryEach(relays, [{ kinds: [3], authors: [pk], limit: 50 }], 8000);
    for (const r of res) byRelay[r.url] = r.events.filter(e => e.pubkey === pk && e.kind === 3 && N.verify(e));
  } catch {}
  fvState[pk] = { done: true, byRelay }; render();
}
const pset = e => new Set((e?.tags || []).filter(t => t[0] === "p" && typeof t[1] === "string").map(t => t[1].trim().toLowerCase()).filter(x => /^[0-9a-f]{64}$/.test(x)));
const fvDiff = (e, cur0) => { const a = pset(e), b = pset(cur0); return { missing: [...a].filter(x => !b.has(x)), extra: [...b].filter(x => !a.has(x)), n: a.size }; };
function fversionsView(sn, r) {
  const w = actLoading(sn); if (w) return w;
  loadFollowVersions();
  const pk = acc().pubkey, cur0 = myFollows(), l = followVersions(), F = fvState[pk];
  let h = `<p class="small muted" style="padding:10px 14px 4px">${T("fv_intro")}</p>`;
  if (F?.loading) h += `<div class="center"><div class="spin" style="margin:10px auto"></div></div>`;
  if (!l.length && F?.done) return h + `<p class="muted" style="padding:10px">${T("fv_none")}</p>`;
  h += l.map(v => {
    const d = fvDiff(v.ev, cur0), isCur = cur0 && v.ev.id === cur0.id;
    const where = [...v.relays].map(host).slice(0, 4).join(", ") + (v.device ? (v.relays.size ? ", " : "") + T("fv_on_device") : "");
    const delta = isCur ? T("fv_current") : [d.missing.length ? "+" + d.missing.length : "", d.extra.length ? "−" + d.extra.length : ""].filter(Boolean).join(" ") || T("fv_same");
    return `<button class="row ver${isCur ? " cur" : ""}" data-a="go" data-x='${J({ v: "fversion", id: v.ev.id })}'><span class="t"><div class="n">${fmtDay(v.ev.created_at)} · ${TP("fv_people", d.n)}</div><div class="m">${esc(delta)} · ${T("fv_in", esc(where || "—"))}</div></span>${isCur ? "" : `<span class="chev">›</span>`}</button>`;
  }).join("");
  return h;
}
const nameList = (pks, max = 6) => pks.slice(0, max).map(x => esc(personName(x))).join(", ") + (pks.length > max ? ", …" : "");
function fversionView(sn, r) {
  const w = actLoading(sn); if (w) return w;
  const cur0 = myFollows(), file = r.id === "file" ? st.fvFile : null, v = file ? { ev: file, relays: new Set(), device: false } : followVersions().find(x => x.ev.id === r.id);
  if (!v) return `<p class="muted" style="padding:10px">${T("fv_none")}</p>`;
  const d = fvDiff(v.ev, cur0), isCur = cur0 && v.ev.id === cur0.id, can = canSign(acc());
  setTimeout(() => loadPeople([...d.missing, ...d.extra].slice(0, 400)), 0);
  let h = `<div class="group"><b>${file ? T("fv_file") : fmtDay(v.ev.created_at)}</b> · ${TP("fv_people", d.n)}${file ? ` <span class="muted">(${fmtDay(v.ev.created_at)})</span>` : ""}
    <div class="small muted">${isCur ? T("fv_is_current") : T("fv_vs_current")}</div>`;
  if (d.missing.length) h += `<div class="fvd"><b class="ok">${TP("fv_missing", d.missing.length)}</b><div class="small">${nameList(d.missing, r.all ? 400 : 6)}</div></div>`;
  if (d.extra.length) h += `<div class="fvd"><b class="warn-t">${TP("fv_extra", d.extra.length)}</b><div class="small">${nameList(d.extra, r.all ? 400 : 6)}</div></div>`;
  if ((d.missing.length > 6 || d.extra.length > 6) && !r.all) h += `<button class="btn t small" data-a="fvall">${T("fv_see_all")}</button>`;
  h += `</div>`;
  if (!isCur && can && (d.missing.length || d.extra.length)) {
    h += `<div class="stack" style="padding:0 12px"><button class="btn p block" data-a="fvrestore" data-x="all">${T("fv_restore_this")}</button>`;
    if (d.missing.length && d.extra.length) h += `<button class="btn block" data-a="fvrestore" data-x="add">${TP("fv_add_missing", d.missing.length)}</button>`;
    h += `</div><p class="small muted" style="padding:8px 14px">${T("fv_sign_note")}</p>`;
  } else if (!isCur && !can) h += `<p class="small muted" style="padding:8px 14px">${T("fv_readonly")}</p>`;
  if (v.device) h += `<div style="padding:0 12px 12px"><button class="btn t d" data-a="fvforget" data-x="${v.ev.id}">${T("fv_forget")}</button></div>`;
  return h;
}
/** Lee un archivo con tu lista de seguidos: un evento kind 3 firmado por esta cuenta (o una lista / .jsonl con alguno). */
function parseFollowFile(text, pk) {
  const t = String(text || "").trim(); let raw = [];
  try { const o = JSON.parse(t); raw = Array.isArray(o) ? o : [o]; } catch { raw = t.split("\n").map(l => { try { return JSON.parse(l); } catch { return null; } }); }
  return raw.filter(e => e && e.kind === 3 && e.pubkey === pk && typeof e.sig === "string" && N.verify(e)).sort((a, b) => b.created_at - a.created_at)[0] || null;
}
function pactView(sn, r) {
  const w = actLoading(sn); if (w) return w;
  const l = actWith(sn, r.pk).slice(0, 300);
  setTimeout(() => { loadRefs(l); loadPeople([r.pk]); }, 0);
  return l.length ? l.map(e => evRow(sn, e)).join("") : `<p class="muted" style="padding:10px">${T("act_none")}</p>`;
}
// ---------- Zaps recibidos (pedido por Oscar el 26-12-2026; sin ID) ----------
// Los recibos (9735) con tu npub en «p»: los firma el servidor Lightning de quien cobra; dentro va la petición (9734) de quien paga.
// Solo se ven: no son eventos tuyos (no van a la actividad, ni a exportar, ni a «En riesgo»). Lo mismo que Android (ZapsIn.kt).
const zin = {};
function bolt11Sats(inv) {
  const m = /^ln(?:bcrt|bc|tbs|tb)(\d+)([munp]?)1/i.exec(String(inv || "").trim()); if (!m) return null;
  const d = { m: 1e5, u: 100, n: 0.1, p: 1e-4 }[m[2].toLowerCase()] ?? 1e8; return Math.floor(+m[1] * d);
}
function parseZapsIn(receipts, pk, server = null) {
  const seen = new Set(), out = [];
  for (const rc of receipts) {
    if (seen.has(rc.id) || rc.kind !== 9735 || !rc.tags.some(t => t[0] === "p" && t[1] === pk) || !N.verify(rc)) continue;
    seen.add(rc.id);
    let req = null; try { req = JSON.parse(tag(rc, "description") || ""); } catch {}
    if (req?.kind !== 9734) req = null;
    const rp = (req?.tags || []).filter(t => t[0] === "p").map(t => t[1]);
    if (rp.length && !rp.includes(pk)) continue;
    const sats = bolt11Sats(tag(rc, "bolt11")) ?? Math.floor(+((req?.tags || []).find(t => t[0] === "amount")?.[1] || 0) / 1000);
    out.push({ id: rc.id, at: rc.created_at, sats: sats || 0, from: req && N.verify(req) ? req.pubkey : null, msg: String(req?.content || "").trim().slice(0, 500), note: tag(rc, "e") || (req?.tags || []).find(t => t[0] === "e")?.[1] || null, rc, checked: !!server && rc.pubkey === server });
  }
  return out.sort((a, b) => b.at - a.at);
}
/** Sats de los zaps enviados (lo pedido en cada 9734 de tu actividad): últimos 30 días y siempre. */
const zoutTotals = sn => { const since = Date.now() / 1000 - 30 * 86400, l = sn?.act?.folders?.zaps || [], s = e => Math.floor(Number(e.tags.find(t => t[0] === "amount")?.[1] || 0) / 1000) || 0;
  return [l.filter(e => e.created_at >= since).reduce((t, e) => t + s(e), 0), l.reduce((t, e) => t + s(e), 0), l.length]; };
/** Pedido por Oscar (27-12-2026, sin ID): arriba de «Zaps enviados» y «Zaps recibidos», los dos totales; el de la pantalla, en negrita. */
function zapTotals(sn, main) {
  const pk = acc().pubkey; loadZapsIn(pk);
  const Z = zin[pk], R = Z?.done && !Z.failed ? zinTotals(Z.list) : null, S = sn?.act?.done ? zoutTotals(sn) : null;
  // Una tabla pequeña: filas Enviados / Recibidos (la de esta pantalla, primero y en negrita), columnas 30 días / total
  const n = (v, i) => v ? v[i].toLocaleString(lang) : "…";
  const rows = main === "sent" ? [["zt_sent", S], ["zt_recv", R]] : [["zt_recv", R], ["zt_sent", S]];
  return `<table class="zttab" id="zt-${main}"><thead><tr><th></th><th>${T("zt_month")}</th><th>${T("zt_all")}</th></tr></thead><tbody>${rows.map(([k, v], i) =>
    `<tr class="${i ? "muted" : "main"}"><th scope="row">${T(k)}</th><td>${n(v, 0)} sats</td><td>${n(v, 1)} sats</td></tr>`).join("")}</tbody></table>
    <p class="small muted" style="padding:0 10px">${T("zt_note", Math.max(sn?.act?.zapRelays || 0, zinReached[pk] || 0))}</p>`;
}
const zinTotals = l => { const since = Date.now() / 1000 - 30 * 86400; return [l.filter(z => z.at >= since).reduce((t, z) => t + z.sats, 0), l.reduce((t, z) => t + z.sats, 0)]; };
const lnurlUrl = a => { const m = /^([a-z0-9._+-]+)@([a-z0-9.-]+\.[a-z]{2,})$/i.exec(String(a || "").trim()); return m ? `https://${m[2].toLowerCase()}/.well-known/lnurlp/${m[1]}` : null; };
/** NIP-57: «nostrPubkey» del servidor LNURL (si «allowsNostr»); null si no se puede saber. */
async function lnServerKey(lud16) {
  const u = lnurlUrl(lud16); if (!u) return null;
  const ctl = new AbortController(), t = setTimeout(() => ctl.abort(), 6000);
  try {
    const r = await fetch(u, { signal: ctl.signal, credentials: "omit", referrerPolicy: "no-referrer" }); if (!r.ok) return null;
    const txt = await r.text(); if (txt.length > 65536) return null;
    const o = JSON.parse(txt), k = String(o.nostrPubkey || "").toLowerCase();
    return o.allowsNostr === true && /^[0-9a-f]{64}$/.test(k) ? k : null;
  } catch { return null; } finally { clearTimeout(t); }
}
const zinReached = {};
async function loadZapsIn(pk, force) {
  if (!pk || (zin[pk] && !force)) return;
  zin[pk] = { loading: true, list: zin[pk]?.list || [] };
  const sn = snap(), relays = zapRelays(sn);
  try {
    const each = await N.queryEach(relays, [{ kinds: [9735], "#p": [pk], limit: 2000 }, { kinds: [0], authors: [pk], limit: 3 }], 8000);
    const more = zapHintRelays(each.flatMap(r => r.events).filter(e => e.kind === 9735).map(zapReq).filter(Boolean), new Set(relays));
    if (more.length) each.push(...await N.queryEach(more, [{ kinds: [9735], "#p": [pk], limit: 2000 }], 8000));
    const seen = new Set(), evs = each.flatMap(r => r.events).filter(e => !seen.has(e.id) && seen.add(e.id));
    zinReached[pk] = each.filter(r => r.reached).length;
    // TAN-017: la clave del servidor Lightning de la dirección (lud16) actual de la cuenta, para comprobar los recibos
    const k0 = evs.filter(e => e.kind === 0 && e.pubkey === pk && N.verify(e)).sort((a, b) => b.created_at - a.created_at)[0];
    let lud16 = null; try { lud16 = String(JSON.parse(k0?.content || "{}").lud16 || ""); } catch {}
    zin[pk] = { done: true, list: parseZapsIn(evs.filter(e => e.kind === 9735), pk, await lnServerKey(lud16)) };
  }
  catch { zin[pk] = { done: true, failed: true, list: [] }; }
  render();
}
function zapsInView(sn, r) {
  const pk = acc().pubkey; loadZapsIn(pk);
  const Z = zin[pk];
  if (!Z?.done) return `<div class="center"><div class="spin" style="margin:30px auto 8px"></div></div>`;
  if (Z.failed) return `<p class="muted" style="padding:10px">${T("load_failed")} <button class="btn t" data-a="zinreload">${T("retry")}</button></p>`;
  const [month, all] = zinTotals(Z.list);
  setTimeout(() => { loadPeople(Z.list.slice(0, 600).map(z => z.from).filter(Boolean)); loadRefs(Z.list.slice(0, 300).filter(z => z.note).map(z => ({ kind: 9735, tags: [["e", z.note]] }))); }, 0);
  let h = zapTotals(sn, "recv");
  if (!Z.list.length) return h + `<p class="muted" style="padding:10px">${T("zi_none")}</p>`;
  const LIM = r.lim || 300;
  h += Z.list.slice(0, LIM).map(z => {
    const ref = z.note ? refs.get(z.note) || actEv(z.note) : null;
    const who = z.from ? personHtml(z.from) : `<b>${T("zi_anon")}</b>`;
    const quote = ref ? `<div class="quote small">${esc(plain(ref.content).slice(0, 160))}</div>` : "";
    const body = `<span class="t"><div class="small">${who} · <b>${z.sats.toLocaleString(lang)} sats</b></div>${quote}${z.msg ? `<div class="evtxt">${esc(plain(z.msg))}</div>` : ""}<div class="m">${esc(ago(z.at))}${z.checked ? "" : ` · <span class="zunchk">${T("zi_unchecked")}</span>`}</div></span>`;
    return z.from ? `<button class="row evd zrow" data-a="go" data-x='${J({ v: "person", pk: z.from })}'>${pAv(z.from)}${body}</button>` : `<div class="row evd zrow"><span class="av">?</span>${body}</div>`;
  }).join("");
  if (Z.list.length > LIM) h += `<button class="btn t" style="margin:8px" data-a="actmore">${T("act_more", Z.list.length - LIM)}</button>`;
  return h + `<p class="small muted" style="padding:10px 10px 0">${T("zi_check_note")}</p><p class="small muted" style="padding:10px">${T("zi_note")}</p>`;
}
// TAN-017: lo que empieza por = + - @ o tabulador lleva «'» delante (que la hoja de cálculo no lo tome por fórmula)
const csvCell = v0 => { const v = /^[=+\-@\t\r]/.test(v0) ? "'" + v0 : v0; return /[",\n;]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v; };
/** Cuándo y con qué app (va al pie de cada evento). */
const whenApp = e => esc(ago(e.created_at)) + (clientOf(e) ? " · " + esc(clientOf(e)) : "");
/** Línea «quién y a quién» de cada evento (sin la fecha: [tail] la añade si se pide). */
function whoLine(e, withTail = true) {
  const me = `<b>${T("det_you")}</b>`, to = pTo(e);
  const tail = withTail ? " · " + whenApp(e) : "";
  const ref = refEvent(e), who = ref ? ref.pubkey : to;
  if (e.kind === 1 && isReply(e)) return T("det_reply_to", me, who ? personHtml(who) : "?") + tail;
  if (e.kind === 7) return T("det_reacted", who ? personHtml(who) : "?") + tail;
  if (e.kind === 6 || e.kind === 16) return T("det_repost", who ? personHtml(who) : "?") + tail;
  if (e.kind === 9734) { const m = +(tag(e, "amount") || 0); return T("det_zap", `<b>${m ? Math.floor(m / 1000).toLocaleString(lang) : "?"} sats</b>`, to ? personHtml(to) : "?") + tail; }
  if (e.kind === 4) return T("det_dm_to", to ? personHtml(to) : "?") + tail;
  if (e.kind === 1059) return T("det_dm17") + tail;
  return me + tail;
}
function bodyOf(e) {
  const k = e.kind;
  if (k === 1 || k === 1063 || k === 20 || k === 21 || k === 22) return plain(e.content).trim();
  if (k === 30023 || k === 30024) return [tag(e, "title"), tag(e, "summary")].filter(Boolean).join(" — ");
  if (k === 9734) return e.content ? T("det_zap_comment", e.content) : "";
  if (k === 7) return !e.content || e.content === "+" ? "♥\uFE0E" : e.content.slice(0, 40);
  return "";
}

// ---------- Vistas de Actividad ----------
const firstLine = t => String(t || "").split("\n").map(x => x.trim()).find(Boolean) || "";
const pTo = e => tag(e, "p");
function evTitle(e) {
  const k = e.kind, c = e.content || "";
  if (k === 1) return firstLine(c) || T("act_t_empty");
  if (k === 30023 || k === 30024) return tag(e, "title") || tag(e, "d") || T("act_t_article");
  if (k === 1063) return tag(e, "alt") || tag(e, "summary") || firstLine(c) || T("act_t_file");
  if (k === 20 || k === 21 || k === 22) return tag(e, "title") || firstLine(c) || T("act_t_media");
  if (k === 6) return T("act_t_repost");
  if (k === 16) return T("act_t_repost_k", tag(e, "k") || "?");
  if (k === 7) return T("act_t_reaction", !c || c === "+" ? "♥\uFE0E" : c.slice(0, 20));
  if (k === 9734) { const m = +(e.tags.find(t => t[0] === "amount")?.[1] || 0); return T("act_t_zap", m ? Math.floor(m / 1000).toLocaleString(lang) : "?"); }
  if (k === 4 || k === 1059) return T("act_t_dm");
  if (k === 0) { let o = {}; try { o = JSON.parse(c); } catch {} return T("act_t_profile", o.display_name || o.name || "—"); }
  if (k === 3) return T("act_t_follows", e.tags.filter(t => t[0] === "p").length);
  if (k === 10002) return T("act_t_relays", e.tags.filter(t => t[0] === "r").length);
  if (k === 10050) return T("act_t_dmrelays", e.tags.filter(t => t[0] === "relay").length);
  if (k === 5) return T("act_t_deletion", e.tags.filter(t => t[0] === "e" || t[0] === "a").length);
  return T("act_t_kind", k);
}
function evMeta(e) {
  const p = [fullDate(e.created_at)], to = pTo(e);
  if (e.kind === 1 && isReply(e)) p.push(to ? T("act_m_reply_to", shortNpub(to)) : T("act_m_reply"));
  if ((e.kind === 7 || e.kind === 6 || e.kind === 16 || e.kind === 9734) && to) p.push(T("act_m_to", shortNpub(to)));
  if (e.kind === 4 && to) p.push(T("act_m_to", shortNpub(to)));
  if (e.kind === 1059) p.push(T("act_m_wrap"));
  if (e.kind === 30024) p.push(T("act_m_draft"));
  const R = repliesOf(e.id); if (R?.length) p.push("↳ " + TP("act_replies", R.length));
  return p.join(" · ");
}
function dotsOf(sn, e) {
  // TAN-016: solo los puntos (ya no «2/2» al lado); el número va en el nombre accesible
  const h = holdersOf(sn, e).length, tot = sn.relays.filter(r => sn.reached.has(r)).length;
  return `<span class="dots" role="img" aria-label="${esc(T("dots_label", h, tot))}" title="${esc(T("dots_label", h, tot))}">${sn.relays.map(r => { const s = !sn.reached.has(r) ? "u" : copiesOf({ ...sn, relays: [r] }, [e])[0].state === "missing" ? "x" : ""; return `<i class="${s}" title="${esc(host(r))}"></i>`; }).join("")}</span>`;
}
function evBadge(sn, e) {
  const act = sn.act;
  if (act?.cacheOnly.has(e.id)) return `<span class="badge d">${T("act_b_cache")}</span>`;
  const fol = followsSet(), sp = (repliesOf(e.id) || []).filter(r => maybeSpam(r, fol)).length;
  if (sp) return `<span class="badge lock">${T("act_b_spam", sp)}</span>`;
  const h = holdersOf(sn, e).length, tot = sn.relays.filter(r => sn.reached.has(r)).length;
  if (h === 1 && tot > 1) return `<span class="badge lock">${T("act_b_one")}</span>`;
  return "";
}
// TAN-010: quién y a quién, cuándo y con qué app; un trozo de la nota a la que va; hasta 3 líneas de texto
const RICH = new Set([1, 6, 7, 16, 9734, 4, 1059, 20, 21, 22, 1063, 30023, 30024]);
const evRow = (sn, e) => { const k = "v:" + e.id;
  if (!RICH.has(e.kind)) return `<button ${selAttrs(k, { v: "ev", id: e.id })}>${selOn() ? cbx(st.sel.has(k) ? "on" : "") : ""}<span class="t"><div class="n">${esc(evTitle(e).slice(0, 140))}</div><div class="m">${esc(evMeta(e))}</div>${dotsOf(sn, e)}</span>${evBadge(sn, e)}</button>`;
  const ref = refEvent(e), body = bodyOf(e), c = sn.act.counts[e.id], R = repliesOf(e.id);
  const nums = [c && !c.loading ? `${ic("heart")} ${c.likes || 0} · ${ic("zap")} ${(c.sats || 0).toLocaleString(lang)} · ${ic("repost")} ${c.reposts || 0}` : "", R?.length ? "↳ " + R.length : ""].filter(Boolean).join(" · ");
  // Bien estructurado: 1) quién y a quién · 2) la nota a la que va · 3) el mensaje · 4) cuándo, app, recuentos y relés
  const quote = ref && e.kind !== 1059 ? `<div class="quote"><span class="qwho">${esc(personLabel(ref.pubkey))}</span>${esc(plain(ref.content).slice(0, 280))}</div>`
    : refOf(e) && e.kind !== 1059 ? `<div class="quote muted">${T(refMissing(e) ? "det_ref_none" : "det_ref_loading")}</div>` : "";
  const msg = e.kind === 4 || e.kind === 1059 ? `<div class="m">${T("det_dm_note")}</div>` : `<div class="txt">${esc((body || evTitle(e)).slice(0, 600))}</div>`;
  return `<button ${selAttrs(k, { v: "ev", id: e.id }).replace('class="row', 'class="row evd')}>${selOn() ? cbx(st.sel.has(k) ? "on" : "") : ""}<span class="t"><div class="who">${whoLine(e, false)}</div>${quote}${msg}<div class="mini"><span>${whenApp(e)}</span>${nums ? `<span>${nums}</span>` : ""}${dotsOf(sn, e)}</div></span>${evBadge(sn, e)}</button>`; };
function actLoading(sn) {
  const a = sn.act;
  if (!a || a.loading) return `<div class="center"><div class="spin" style="margin:24px auto 10px"></div><p class="small muted">${T("act_loading")}</p></div>`;
  if (a.failed && !a.done) return `<div class="center"><p class="muted">${T("load_failed")}</p><button class="btn" data-a="actreload">${T("retry")}</button></div>`;
  return null;
}
function activity(sn) {
  const w = actLoading(sn); if (w) return w;
  const f = sn.act.folders;
  let h = `<p class="small muted" style="padding:4px 10px">${T("act_intro")}</p>`;
  for (const [g, fs] of AGROUPS) {
    h += `<div class="sec">${T("act_g_" + g)}</div>`;
    if (g === "acct") {
      const F = fol[acc().pubkey]; setTimeout(() => loadFollowers(acc().pubkey), 0);
      h += `<button class="row" data-a="go" data-x='${J({ v: "people", k: "follows" })}'><span class="ico n">${ic("users")}</span><span class="t"><div class="n">${T("pp_follows")}</div><div class="m">${T("pp_s_follows")}</div></span><span class="cnt">${peopleOf("follows").length.toLocaleString(lang)}</span></button>`;
      h += `<button class="row" data-a="go" data-x='${J({ v: "people", k: "followers" })}'><span class="ico n">${ic("user")}</span><span class="t"><div class="n">${T("pp_followers")}</div><div class="m">${T("pp_s_followers")}</div></span><span class="cnt">${F?.done ? (F.failed ? "?" : "≈ " + F.list.size.toLocaleString(lang)) : "…"}</span></button>`;
    }
    for (const [k] of fs) {
      const l = f[k] || [], sub = k === "articles" ? T("act_s_articles", l.filter(e => e.kind === 30023).length, l.filter(e => e.kind === 30024).length) : k === "other" ? [...new Set(l.map(e => e.kind))].sort((a, b) => a - b).slice(0, 8).join(", ") : T("act_s_" + k);
      h += `<button class="row" data-a="go" data-x='${J({ v: "act", k })}'><span class="ico ${g === "pub" || g === "inter" ? "g" : g === "priv" ? "" : "n"}">${AICON[k]}</span><span class="t"><div class="n">${T("act_f_" + k)}</div>${sub ? `<div class="m">${esc(sub)}</div>` : ""}</span><span class="cnt">${l.length.toLocaleString(lang)}</span></button>`;
    }
    if (g === "inter") {
      const Z = zin[acc().pubkey]; setTimeout(() => loadZapsIn(acc().pubkey), 0);
      h += `<button class="row" data-a="go" data-x='{"v":"zapsin"}'><span class="ico g">${ic("zap")}</span><span class="t"><div class="n">${T("zi_title")}</div><div class="m">${Z?.done ? T("zi_sub", zinTotals(Z.list)[1].toLocaleString(lang)) : T("zi_s")}</div></span><span class="cnt">${Z?.done ? (Z.failed ? "?" : Z.list.length.toLocaleString(lang)) : "…"}</span></button>`;
    }
  }
  if (sn.act.cacheOnly.size) h += `<p class="small muted" style="padding:8px 10px">${TP("act_cache_note", sn.act.cacheOnly.size)}</p>`;
  return h + `<p class="small muted" style="padding:14px 10px">${T("act_cache_where")} · <button class="btn t small" data-a="actreload">${ic("refresh")} ${T("refresh_now")}</button></p>`;
}
const ACT_FILTERS = k => k === "notes" ? ["all", "posts", "replies", "withreplies"] : ["all"];
function actList(sn, r) {
  const act = sn.act, all = act?.folders[r.k] || [], f = r.f || "all", q = (r.q || "").trim().toLowerCase();
  const risky = new Set(riskOf(sn).map(x => x.key));
  return all.filter(e => (f === "all" || (f === "posts" && !isReply(e)) || (f === "replies" && isReply(e)) || (f === "withreplies" && (repliesOf(e.id) || []).length)
    || (f === "risk" && risky.has("v:" + e.id)) || (/^\d{4}$/.test(f) && new Date(e.created_at * 1000).getFullYear() === +f))
    && (!q || (e.kind !== 4 && e.kind !== 1059 && (evTitle(e) + " " + e.content).toLowerCase().includes(q))));
}
function actFolder(sn, r) {
  const w = actLoading(sn); if (w) return w;
  const all = sn.act.folders[r.k] || [], f = r.f || "all", years = [...new Set(all.map(e => new Date(e.created_at * 1000).getFullYear()))].sort((a, b) => b - a);
  if ((r.k === "notes" || r.k === "articles") && all.length) setTimeout(() => loadReplies(acc().pubkey, all), 0);
  const chips = [...ACT_FILTERS(r.k), ...years.map(String), "risk"];
  let h = r.searching ? `<label class="search">${ic("search")}<input id="aq" data-in="aq" placeholder="${T(r.k === "dms" ? "act_q_dms" : "act_q")}" value="${esc(r.q || "")}" autocomplete="off" ${r.k === "dms" ? "disabled" : ""}></label>` : "";
  h += `<div class="chips filters scroll">${chips.map(c => `<button class="${c === f ? "on" : ""}" data-a="actf" data-x="${c}">${/^\d{4}$/.test(c) ? c : c === "risk" ? ic("warn") + " " + T("act_c_risk") : T("act_c_" + c)}</button>`).join("")}</div>`;
  if (r.k === "dms") h += `<p class="small muted" style="padding:4px 10px">${T("act_dms_note")}</p>`;
  if (r.k === "zaps") h += zapTotals(sn, "sent");
  if (r.k === "other") h += `<p class="small muted" style="padding:4px 10px">${T("act_other_note")}</p>`;
  const l = actList(sn, r), LIM = r.lim || 200;
  if (l.length) setTimeout(() => { const v = l.slice(0, LIM); loadRefs(v); loadPeople(v.map(pTo).filter(Boolean)); }, 0);
  if (!l.length) return h + `<p class="muted" style="padding:10px">${T(all.length ? "act_none_filter" : "act_none")}</p>`;
  if (r.k === "other") { for (const k of [...new Set(l.map(e => e.kind))].sort((a, b) => a - b)) { const ks = l.filter(e => e.kind === k); h += `<div class="sec">kind ${k} · ${ks.length}</div>` + ks.slice(0, LIM).map(e => evRow(sn, e)).join(""); } }
  else h += l.slice(0, LIM).map(e => evRow(sn, e)).join("");
  if (l.length > LIM) h += `<button class="btn t" style="margin:8px" data-a="actmore">${T("act_more", l.length - LIM)}</button>`;
  return h;
}
const FTABS = (r, tabs) => `<div class="seg ftabs">${tabs.map(([k, l]) => `<button class="${(r.tab || "content") === k ? "on" : ""}" data-a="ftab" data-x="${k}">${esc(l)}</button>`).join("")}</div>`;
function relTabLabel(sn, events) { const c = copiesOf(sn, events), cur = c.filter(x => x.state === "current").length, tot = c.filter(x => x.state !== "unknown").length; return `${T("f_relays")} · ${cur}/${tot}`; }
function evVisual(e) {
  const k = e.kind, list = (n, l) => l.length ? `<div class="jv">${jvChips(l.slice(0, 300))}${l.length > 300 ? ` <span class="small muted">+${l.length - 300}</span>` : ""}</div>` : `<p class="small muted">${T("none")}</p>`;
  if (k === 4 || k === 1059) return `<p class="small muted">${T("act_dm_body")}</p>`;
  if (k === 0) { try { return `<div class="jv">${jvNode(JSON.parse(e.content))}</div>`; } catch { return `<pre class="content">${esc(e.content)}</pre>`; } }
  if (k === 3) return `<b>${T("act_t_follows", e.tags.filter(t => t[0] === "p").length)}</b>` + list("p", e.tags.filter(t => t[0] === "p").map(t => shortNpub(t[1])));
  if (k === 10002 || k === 10050) return list("r", e.tags.filter(t => t[0] === "r" || t[0] === "relay").map(t => t[1] + (t[2] ? ` (${t[2]})` : "")));
  if (k === 5) return `<p>${esc(evTitle(e))}</p>` + list("e", e.tags.filter(t => t[0] === "e" || t[0] === "a").map(t => t[1].length > 30 ? t[1].slice(0, 14) + "…" + t[1].slice(-8) : t[1]));
  if (k === 9734) return `<p><b>${esc(evTitle(e))}</b></p>${pTo(e) ? `<p class="small">${T("act_m_to", personHtml(pTo(e)))}</p>` : ""}${e.content ? `<p class="note">${esc(e.content)}</p>` : ""}`;
  if (k === 7 || k === 6 || k === 16) return `<p class="note">${esc(evTitle(e))}</p>${tag(e, "e") ? `<p class="small muted mono">${esc(T("act_m_to_note", tag(e, "e").slice(0, 16) + "…"))}</p>` : ""}`;
  if (k === 30023 || k === 30024) return `<h3 style="margin:0 0 6px">${esc(tag(e, "title") || "")}</h3>${tag(e, "summary") ? `<p class="small muted">${esc(tag(e, "summary"))}</p>` : ""}<div class="note">${esc(e.content)}</div>`;
  return `<div class="note">${esc(e.content || evTitle(e))}</div>`;
}
function evItem(sn, r) {
  const e = actEv(r.id);
  if (!e) return actLoading(sn) || `<p class="muted">${T("item_gone")}</p>`;
  const a = acc(), key = "v:" + e.id, hasRep = e.kind === 1 || e.kind === 30023, tab = r.tab || "content";
  if (hasRep) setTimeout(() => { loadReplies(a.pubkey, [e]); loadCounts(e); }, 0);
  const R = repliesOf(e.id);
  let h = FTABS(r, [["content", T("f_content")], ["relays", relTabLabel(sn, [e])], ...(hasRep ? [["replies", `${T("f_replies")}${R ? " · " + R.length : ""}`]] : [])]);
  if (tab === "relays") return h + relaysGroup(sn, [e], key);
  if (tab === "replies" && hasRep) return h + repliesView(sn, r, e);
  const view = LS.get(P + "view", "visual"), c = sn.act.counts[e.id];
  setTimeout(() => { loadRefs([e]); loadPeople([e.pubkey, pTo(e), ...e.tags.filter(t => t[0] === "p").map(t => t[1])].filter(Boolean).slice(0, 50)); }, 0);
  // TAN-010: autor, a qué va, texto entero con menciones, recuentos, enlace y «Detalles»
  const author = e.kind === 1059 ? null : e.pubkey, ref = refEvent(e), link = eventLink(sn, e);
  h += `<div class="group">`;
  if (author) h += `<div class="row" style="padding:0">${st.accounts.find(x => x.pubkey === author) ? avatar(st.accounts.find(x => x.pubkey === author), "l") : `<span class="av l">${esc(personName(author).replace("@", "").slice(0, 1).toUpperCase())}</span>`}<span class="t"><div class="n">${esc(personName(author))}</div><div class="m">${personNip05(author) ? esc(personNip05(author)) + " ✓ · " : ""}${shortNpub(author)}</div></span></div>`;
  if (ref) h += `<div class="small muted" style="margin-top:8px">${whoLine(e)}</div><div class="quote">${esc(personLabel(ref.pubkey))}: ${esc(plain(ref.content).slice(0, 400))}</div>`;
  if (e.kind === 1 || e.kind === 1063 || e.kind === 20 || e.kind === 21 || e.kind === 22) h += `<p class="note" style="white-space:pre-wrap">${richText(e.content)}</p>`;
  if (c && !c.loading && hasRep) h += `<div class="small muted">${ic("heart")} ${c.likes || 0} · ${ic("zap")} ${(c.sats || 0).toLocaleString(lang)} sats · ${ic("repost")} ${c.reposts || 0}${R ? " · ↳ " + TP("act_replies", R.length) : ""} <span class="muted">(${T("act_counts_note")})</span></div>`;
  if (link) h += `<div class="evlink">${ic("link")} <span class="mono">${esc(link.replace("https://", "").slice(0, 44))}…</span></div><div class="acts"><button class="btn" data-a="copytext" data-x="${esc(link)}">${T("det_copy_link")}</button><button class="btn" data-a="evshare" data-x="${esc(link)}">${T("det_share")}</button><a class="btn" href="${esc(link)}" target="_blank" rel="noopener">${T("det_open")}</a></div>`;
  else if (e.kind === 4 || e.kind === 1059) h += `<p class="small muted">${T("det_no_link_dm")}</p>`;
  h += `</div>`;
  const ment = [...new Set(e.tags.filter(t => t[0] === "p" && t[1]).map(t => t[1]))], tt = [...new Set(e.tags.filter(t => t[0] === "t" && t[1]).map(t => "#" + t[1]))];
  h += `<div class="group"><b>${T("det_details")}</b><div class="kv">
    <span>${T("det_date")}</span><span>${esc(new Date(e.created_at * 1000).toLocaleString(lang, { dateStyle: "medium", timeStyle: "medium" }))}</span>
    <span>${T("det_type")}</span><span>${esc(T("act_f_" + folderOf(e)))} (kind ${e.kind})</span>
    ${clientOf(e) ? `<span>${T("det_app")}</span><span>${esc(clientOf(e))}</span>` : ""}
    ${ment.length && e.kind !== 3 ? `<span>${T("det_mentions")}</span><span>${ment.slice(0, 12).map(pk => esc(personLabel(pk))).join(", ")}${ment.length > 12 ? " +" + (ment.length - 12) : ""}</span>` : ""}
    ${tt.length ? `<span>${T("det_tags")}</span><span>${esc(tt.slice(0, 20).join(" "))}</span>` : ""}
    <span>Id</span><span><button class="btn t mono small" data-a="copytext" data-x="${e.id}">${e.id.slice(0, 8)}…${e.id.slice(-6)} ⧉</button></span>
    <span>${T("det_sig")}</span><span class="${N.verify(e) ? "ok" : "danger"}">${N.verify(e) ? "✓ " + T("det_sig_ok") : "✗ " + T("det_sig_bad")}</span>
  </div></div>`;
  h += `<div class="group"><div class="small muted">${esc(fullDate(e.created_at))} · ${esc(T("act_f_" + folderOf(e)))} · kind ${e.kind}${sn.act.cacheOnly.has(e.id) ? ` · <span class="danger">${T("act_b_cache")}</span>` : ""}</div>`;
  h += `<div class="seg mini" style="margin:8px 0">${["visual", "code"].map(m => `<button class="${(m === "visual") === (view !== "code") ? "on" : ""}" data-a="view" data-x="${m}">${T(m === "visual" ? "view_visual" : "view_code")}</button>`).join("")}</div>`;
  // El texto de notas y medios ya sale arriba (con las menciones): aquí, solo el código si se pide
  h += view === "code" ? `<pre class="content mono">${esc(JSON.stringify(e, null, 2))}</pre>` : [1, 1063, 20, 21, 22].includes(e.kind) ? "" : evVisual(e);
  h += `</div>`;
  if (sn.act.cacheOnly.has(e.id)) h += `<p class="small muted" style="padding:0 6px">${T("act_cache_body")}</p>`;
  h += `<div class="acts">${canSign(a) ? `<button class="btn" data-a="evcopy" data-x="${e.id}">${T("act_copy_to")}</button>` : ""}<button class="btn" data-a="evexport" data-x="${e.id}">${T("export")}</button>${canSign(a) ? `<button class="btn d" data-a="evdel" data-x="${e.id}">${T("act_delete")}</button>` : ""}</div>`;
  if (!canSign(a)) h += `<p class="small muted">${T("act_readonly")}</p>`;
  return h;
}
function repliesView(sn, r, e) {
  const R = repliesOf(e.id), a = acc(), signer = canSign(a);
  if (!R) return `<div class="center"><div class="spin" style="margin:20px auto 8px"></div><p class="small muted">${T("rep_loading")}</p></div>`;
  const fol = followsSet(), muted = mutedSet(), f = r.rf || "all", sel = r.rsel ||= new Set();
  const spam = R.filter(x => maybeSpam(x, fol)), mine = R.filter(x => fol.has(x.pubkey));
  const shown = (f === "spam" ? spam : f === "fol" ? mine : R).slice().sort((x, y) => y.created_at - x.created_at);
  let h = `<div class="chips filters scroll">${[["all", T("rep_all", R.length)], ["spam", T("rep_spam", spam.length)], ["fol", T("rep_fol", mine.length)]].map(([k, l]) => `<button class="${k === f ? "on" : ""}" data-a="repf" data-x="${k}">${esc(l)}</button>`).join("")}</div>`;
  h += `<p class="small muted" style="padding:2px 10px">${T("rep_intro")}</p>`;
  if (!shown.length) h += `<p class="muted" style="padding:10px">${T(R.length ? "act_none_filter" : "rep_none")}</p>`;
  const prof = actOf().rep.profiles;
  for (const x of shown) {
    const on = sel.has(x.pubkey), me = x.pubkey === a.pubkey, hints = hintsOf(x);
    const badges = [fol.has(x.pubkey) ? `<span class="badge acc">${T("rep_b_fol")}</span>` : "", muted.has(x.pubkey) ? `<span class="badge">${T("rep_b_muted")}</span>` : "",
      ...hints.map(([k, n]) => `<span class="badge lock">${esc(T("rep_h_" + k, n))}</span>`)].join(" ");
    const who = prof[x.pubkey]?.name ? `@${prof[x.pubkey].name} (${shortNpub(x.pubkey)})` : shortNpub(x.pubkey);
    h += `<div class="row${on ? " sel" : ""}">${signer && !me ? `<button class="cbw" data-a="repsel" data-x="${x.pubkey}" aria-label="${esc(who)}">${cbx(on ? "on" : "")}</button>` : `<span class="cbw"></span>`}<span class="t"><div class="n ml">${esc(x.content.slice(0, 280))}</div><div class="m">${esc(who)} · ${esc(ago(x.created_at))}</div>${badges ? `<div class="hints">${badges}</div>` : ""}</span></div>`;
  }
  if (signer && sel.size) h += `<div class="stack" style="padding:0 6px"><button class="btn block p" data-a="spamask">${T("rep_is_spam", sel.size)}</button></div>`;
  if (!signer) h += `<p class="small muted">${T("act_readonly")}</p>`;
  return h;
}

// ---------- Relés (pestaña) ----------
/** % de lo firmado por la cuenta (datos, listas y actividad cargada) que tiene cada relay. */
function shareOf(sn, r) {
  if (!sn.reached.has(r)) return null;
  const items = [...sn.entries.map(e => e.events), ...sn.lists.map(l => [l]), ...(sn.act?.done ? [...sn.act.events.values()].filter(e => !sn.act.cacheOnly.has(e.id)).map(e => [e]) : [])];
  if (!items.length) return null;
  const one = { ...sn, relays: [r] };
  return Math.round(items.filter(ev => copiesOf(one, ev)[0].state === "current").length * 100 / items.length);
}
function relaysTab(sn, r) {
  const f = r.f || "all", all = [...new Set([...sn.relays, ...appRelays()])];
  const shown = all.filter(u => { const i = st.info[u]; return f === "all" || (f === "paid" && paidOf(i)) || (f === "auth" && i?.auth === true) || (f === "nodel" && delOf(i) === false) || (f === "down" && sn.relays.includes(u) && !sn.reached.has(u)) || (f === "low" && (ratingOf(signalsOf(u))?.stars ?? 5) <= 2); });
  let h = `<div class="sec">${T("rt_title")}</div><p class="small muted" style="padding:0 10px">${T(sn.act?.done ? "rt_note" : "rt_note_loading")}</p>`;
  // TAN-017: solo se leen los 6 primeros de la lista NIP-65; se dice cuando hay más
  if (sn.own?.size > 6) h += `<p class="small muted" id="used6" style="padding:0 10px">${T("rt_used6", sn.own.size)}</p>`;
  h += `<div class="chips filters scroll">${FILTERS.map(([k, l]) => `<button class="${k === f ? "on" : ""}" data-a="rfilter" data-x="${k}">${T(l)}</button>`).join("")}</div>`;
  if (!shown.length) h += `<p class="muted" style="padding:10px">${T("ri_empty_filter")}</p>`;
  h += shown.map(u => {
    const i = st.info[u], pc = sn.relays.includes(u) ? shareOf(sn, u) : null, g = ratingOf(signalsOf(u)), rej = N.rejections[u];
    const bits = [pc != null ? pc + " %" : wsBlocked(u) ? T("ri_ws_short") : sn.relays.includes(u) ? T("relay_unknown") : T("rt_not_account"), isLocalRelay(u) ? T("ri_local") : null, paidOf(i) ? T("ri_paid") : i?.payment === false ? T("ri_free") : null, i?.auth ? T("ri_auth") : null, delOf(i) === false ? T("ri_nodel") : null].filter(Boolean);
    return `<button class="row rrow rcard" data-a="relayinfo" data-x="${esc(u)}"><span class="t"><div class="n">${esc(i?.name && i.name !== host(u) ? `${i.name} · ${host(u)}` : host(u))}</div>${pc != null ? `<div class="meter"><i style="width:${pc}%"></i></div>` : ""}<div class="m">${esc(bits.join(" · "))}</div>${summaryLine(signalsOf(u))}${rej ? `<div class="warn small">${ic("warn")} ${esc(T("ri_w_reject", rej.slice(0, 100)))}</div>` : ""}</span>${starsHtml(g?.stars)}<span class="chev">›</span></button>`;
  }).join("");
  const mine = appRelays();
  h += `<div class="stack" style="padding:0 4px"><button class="btn block" data-a="addrelaydlg"><span>${ic("plus")} ${T("ri_add_relay")}</span></button></div>`;
  h += `<div class="sec">${T("relays_app")}</div><div class="group"><p class="small muted">${T("relays_app_sub")}</p>${mine.map(u => `<div class="tagrow"><div class="v mono">${esc(u)}</div>${mine.length > 1 ? `<button class="icon-btn" data-a="rmrelay" data-x="${esc(u)}" aria-label="${esc(T("relay_remove", u))}">${ic("x")}</button>` : ""}</div>`).join("")}
    <div style="display:flex;gap:8px;margin-top:8px"><input id="relay-in" class="in mono" placeholder="wss://relay.example.com" autocapitalize="off"><button class="btn" data-a="addrelay">${T("add")}</button></div><div id="relay-err" class="err"></div>
    ${st.settings.relays ? `<button class="btn t" data-a="resetrelays">${T("relays_restore")}</button>` : ""}</div>`;
  return h + `<p class="small muted" style="padding:6px 10px">${T("ri_list_note")}</p>`;
}

// ---------- Herramientas ----------
// TAN-016: en Herramientas los subtítulos se ven enteros (pueden ocupar dos líneas)
function tools(sn) { return `<div class="toolsv">${toolsBody(sn)}</div>`; }
function toolsBody(sn) {
  const n = riskOf(sn).length, row = (act, ico, cls, t, m, x = "") => `<button class="row" data-a="${act}" ${x ? `data-x='${x}'` : ""}><span class="ico ${cls}">${ico}</span><span class="t"><div class="n">${t}</div>${m ? `<div class="m">${m}</div>` : ""}</span><span class="chev">›</span></button>`;
  let h = !sn.act?.done ? `<p class="small muted" style="padding:4px 10px">${sn.act?.loading ? T("act_loading") : ""}</p>` : "";
  h += `<button class="row${n ? " warnrow" : ""}" data-a="go" data-x='{"v":"risk"}'><span class="ico w">${ic("warn")}</span><span class="t"><div class="n">${T("tl_risk", n)}</div><div class="m">${T("tl_risk_sub")}</div></span><span class="chev">›</span></button>`;
  // TAN-007: actividad que quizá no es tuya («Mis apps» se lee al entrar en Herramientas)
  if (sn.act?.done && !st.myApps[sn.pubkey]) setTimeout(() => loadMyApps(sn), 0);
  const ns = susNotices(sn), na = ns.filter(x => x.kind === "app").length, ask = sn.act?.done && st.myApps[sn.pubkey]?.state === "done" && !st.myApps[sn.pubkey].apps && canSign(acc()) && appsOf([...sn.act.events.values()].filter(e => e.pubkey === sn.pubkey)).length > 0;
  const sub = ns.length ? [na ? TP("sus_sub_apps", na) : "", ns.length - na ? TP("sus_sub_changes", ns.length - na) : ""].filter(Boolean).join(" · ") : ask ? T("myapps_ask") : T("sus_sub_none");
  h += `<button class="row${ns.length || ask ? " warnrow" : ""}" data-a="go" data-x='{"v":"sus"}'><span class="ico w">${ic("question")}</span><span class="t"><div class="n">${T("tl_sus", ns.length)}</div><div class="m">${esc(sub)}</div></span><span class="chev">›</span></button>`;
  h += `<div class="sec">${T("tl_copy")}</div>` + row("exportall", ic("download"), "", T("tl_export"), T("tl_export_sub")) + (canSign(acc()) ? row("importdlg", ic("upload"), "", T("tl_import"), T("tl_import_sub")) : "");
  h += `<div class="sec">${T("tl_clean")}</div>` + (canSign(acc()) ? row("agedlg", ic("hourglass"), "g", T("tl_age"), T("tl_age_sub")) + row("resendask", ic("erase"), "g", T("tl_resend"), T("tl_resend_sub")) : "")
    + row("go", ic("trash"), "g", T("trash"), TP("trash_count", trashCache.length), '{"v":"trash"}');
  if (!canSign(acc())) h += `<p class="small muted" style="padding:8px 10px">${T("act_readonly")}</p>`;
  return h;
}
function trashView() {
  let h = `<p class="small muted">${T("trash_note")} ${T("web_storage_note")}</p>`;
  if (!trashCache.length) return h + `<p class="muted">${T("trash_empty")}</p>`;
  const ok = t => canSign(st.accounts.find(a => a.pubkey === t.pubkey)) && t.events.every(e => !(e.kind === APP_DATA || LIST_KINDS[e.kind]) || encoding(e.content) !== "plain");
  h += `<div class="group" style="padding:4px 12px">${trashCache.map((t, i) => { const o = st.accounts.find(a => a.pubkey === t.pubkey); return `${i ? '<hr class="divider">' : ""}<div class="row"><span class="t"><div class="n mono">${esc(t.d)}</div><div class="m">${esc((o ? nameOf(o) : shortNpub(t.pubkey)) + " · " + ago(Math.floor(t.at / 1000)))}</div></span><button class="btn t" data-a="restoreask" data-x="${esc(t.id)}" ${ok(t) ? "" : "disabled"}>${T("restore")}</button><button class="icon-btn" data-a="rmtrash" data-x="${esc(t.id)}" aria-label="${T("remove")}">${ic("x")}</button></div>`; }).join("")}</div>`;
  return h + `<button class="btn" data-a="cleartrash">${T("trash_clear")}</button>`;
}
// ---------- ¿Clave filtrada? (TAN-007) ----------
// Servicio de BigBrotr (NIP-90): petición 5300 firmada por la cuenta con la p del servicio; respuesta 6300
// cifrada con NIP-44 para la cuenta. Nunca se pide la nsec. Solo se guarda la fecha y el resultado de la última vez.
const LEAK = {
  // npub1jry923t9zkmqf0m2h99tlg3ak3xumg2h990ql3kujs5eher48v9qhv3ht5 (window.__TANSU_LEAK_SERVICE: solo para las pruebas)
  SERVICE: window.__TANSU_LEAK_SERVICE || "90c8552ad1616c24f6aba95abf447b5626e6945728b83fc6dc53932be3ea758a",
  RELAYS: ["wss://relay.damus.io", "wss://nos.lol", "wss://relay.primal.net", "wss://relay.mostr.pub"],
  TIMEOUT: 60,
};
function leakParse(plain) {
  try {
    const o = JSON.parse(plain), s = String(o.status || "").toLowerCase();
    if (s !== "leaked" && s !== "safe") return null;
    const c = Array.isArray(o.categories) ? o.categories : String(o.categories || "").split("|");
    return { status: s, categories: [...new Set(c.map(x => String(x).trim()).filter(Boolean))], events: (Array.isArray(o.events) ? o.events : []).filter(e => e && e.id && Number.isInteger(e.kind)) };
  } catch { return null; }
}
function leakCat(c) {
  const s = c.toLowerCase();
  const k = s.includes("profile") ? "profile" : s.includes("bot") ? "bot" : s.includes("dm") || s.includes("message") ? "dm" : s.includes("note") || s.includes("content") || s.includes("post") ? "note" : s.includes("tag") ? "tag" : null;
  return k ? T("leak_c_" + k) : c;
}
async function leakCheck() {
  const a = acc(), s = signerOf(a), pk = a.pubkey, t0 = Date.now();
  const L = st.leak = { pk, phase: "sign", t0 }; render();
  let req;
  try { req = await s.sign({ kind: 5300, created_at: Math.floor(t0 / 1000), tags: [["p", LEAK.SERVICE], ["relays", ...LEAK.RELAYS]], content: "check" }); }
  catch (e) { if (st.leak === L) { st.leak = { pk, phase: "intro" }; render(); toast(errText(e)); } return; }
  if (st.leak !== L) return;
  L.phase = "wait"; L.t0 = Date.now(); render();
  const timer = setInterval(() => { if (st.leak !== L || L.phase !== "wait") return clearInterval(timer); const el = $("#leak-s"); if (el) el.textContent = T("leak_wait_s", Math.min(LEAK.TIMEOUT, Math.round((Date.now() - L.t0) / 1000)), LEAK.TIMEOUT); }, 1000);
  try {
    if (await N.publish(LEAK.RELAYS, req) === 0) throw new TErr("offline");
    while (st.leak === L && Date.now() - L.t0 < LEAK.TIMEOUT * 1000) {
      const left = LEAK.TIMEOUT * 1000 - (Date.now() - L.t0);
      const got = (await N.query(LEAK.RELAYS, [{ kinds: [6300], authors: [LEAK.SERVICE], "#p": [pk], since: req.created_at - 5 }], Math.min(6000, Math.max(1000, left))))
        .filter(e => N.verify(e)).sort((x, y) => (y.tags.some(t => t[0] === "e" && t[1] === req.id) - x.tags.some(t => t[0] === "e" && t[1] === req.id)) || y.created_at - x.created_at);
      if (got.length) {
        const r = leakParse(await s.dec44(LEAK.SERVICE, got[0].content));
        if (st.leak !== L) return;
        if (!r) { L.phase = "timeout"; break; }
        Object.assign(L, { phase: r.status, res: r, at: Date.now() });
        LS.set(P + "leak." + pk, { at: L.at, status: r.status });
        break;
      }
      if (Date.now() - L.t0 < LEAK.TIMEOUT * 1000 - 3000) await new Promise(ok => setTimeout(ok, 3000)); else break;
    }
    if (st.leak === L && L.phase === "wait") L.phase = "timeout";
  } catch (e) { if (st.leak === L) { L.phase = "timeout"; L.err = errText(e); } }
  clearInterval(timer);
  if (st.leak === L) render();
}
function todo(cls) {
  return `<div class="group"><b>${T("todo_title")}</b><p class="small">${T("todo_key")}</p><ol class="small todo">${["todo_new", "todo_warn", "todo_move", "todo_stop"].map(k => `<li>${T(k)}</li>`).join("")}</ol>${cls || ""}</div>`;
}
function leakView(sn) {
  const a = acc(); if (!canSign(a)) return `<p class="muted">${T("act_readonly")}</p>`;
  const L = st.leak?.pk === a.pubkey ? st.leak : { phase: "intro" }, last = LS.get(P + "leak." + a.pubkey, null);
  const name = `<b>${esc(nameOf(a))}</b>`;
  if (L.phase === "intro") return `<div class="group"><b>${T("leak_before")}</b><p class="small">${T("leak_intro", name)}</p>
      <ul class="small leakl"><li>${T("leak_n_public", name)}</li><li>${T("leak_n_known")}</li><li>${T("leak_n_third")}</li><li>${T("leak_n_nsec")}</li><li>${T("leak_n_relays")}</li></ul></div>
      ${last ? `<p class="small muted">${T("leak_last", fmtDate(last.at), T(last.status === "leaked" ? "leak_last_leaked" : "leak_last_safe"))}</p>` : ""}
      <div class="acts"><button class="btn" data-a="back">${T("cancel")}</button><button class="btn p" data-a="leakgo">${T("leak_go")}</button></div>`;
  if (L.phase === "sign") return `<div class="center"><div class="spin" style="margin:30px auto 12px"></div><p class="muted">${T("leak_signing")}</p></div>`;
  if (L.phase === "wait") return `<div class="center"><div class="spin" style="margin:30px auto 12px"></div><p>${T("leak_wait")}</p><p id="leak-s" class="small muted">${T("leak_wait_s", Math.round((Date.now() - L.t0) / 1000), LEAK.TIMEOUT)}</p><p class="small muted">${T("leak_wait_note")}</p></div>`;
  if (L.phase === "timeout") return `<div class="group warnbox"><b>${T("leak_noresp")}</b><p class="small">${T("leak_noresp_body", LEAK.TIMEOUT)}</p>${L.err ? `<p class="small muted">${esc(L.err)}</p>` : ""}</div>
      <div class="acts"><button class="btn" data-a="back">${T("close")}</button><button class="btn p" data-a="leakgo">${T("retry")}</button></div>`;
  const when = `<p class="small muted">${T("leak_when", fmtDate(L.at))}</p>`;
  if (L.phase === "safe") return `<div class="center"><div class="big ok">✓</div><h3>${T("leak_safe")}</h3><p class="small">${T("leak_safe_body", name)}</p><p class="small muted">${T("leak_safe_note")}</p>${when}</div>`;
  const r = L.res, evs = r.events;
  return `<div class="center"><div class="big bad">${ic("warn")}</div><h3>${T("leak_leaked")}</h3></div>
    <div class="group"><p class="small">${T("leak_found")}</p><ul class="small">${(r.categories.length ? r.categories : ["?"]).map(c => `<li><b>${esc(leakCat(c))}</b></li>`).join("")}</ul>
    ${evs.length ? `<button class="row" data-a="leakevs"><span class="t"><div class="n">${TP("leak_see", evs.length)}</div></span><span class="chev">›</span></button>` : ""}</div>
    ${todo()}${when}`;
}
function fmtDate(ms) { return new Date(ms).toLocaleString(lang, { dateStyle: "short", timeStyle: "short" }); }

// ---------- Actividad que quizá no es tuya (TAN-007) ----------
// Pistas, no pruebas. «Mis apps» va cifrada para la propia cuenta en NIP-78 (d = tansu/my-apps), igual que en Android.
// Lo marcado «Es mío» y lo visto la última vez (para enseñar qué cambió) se guarda solo en este navegador.
const SUS = { RECENT: 7 * 86400, D: "tansu/my-apps", FIELDS: ["name", "display_name", "picture", "banner", "about", "nip05", "lud16", "website"] };
const clientOf = e => { const t = e.tags.find(x => x[0] === "client" && x[1]); const v = t && String(t[1]).trim().slice(0, 60); return v || null; };
function appsOf(events) {
  const m = new Map();
  for (const e of events) { const c = clientOf(e); if (!c) continue; const o = m.get(c) || { name: c, n: 0, first: e.created_at, last: e.created_at }; o.n++; o.first = Math.min(o.first, e.created_at); o.last = Math.max(o.last, e.created_at); m.set(c, o); }
  return [...m.values()].sort((a, b) => b.n - a.n || a.name.localeCompare(b.name));
}
function baseOf(e) {
  if (e.kind === 0) { let o = {}; try { o = JSON.parse(e.content) || {}; } catch {} return { id: e.id, fields: Object.fromEntries(SUS.FIELDS.filter(k => typeof o[k] === "string").map(k => [k, o[k]])) }; }
  if (e.kind === 3) return { id: e.id, n: new Set(e.tags.filter(t => t[0] === "p" && t[1]).map(t => t[1])).size };
  if (e.kind === 10002) { const r = [...new Set(e.tags.filter(t => t[0] === "r" && t[1]).map(t => t[1].replace(/\/+$/, "")))]; return { id: e.id, n: r.length, items: r }; }
  return { id: e.id };
}
const susState = pk => LS.get(P + "sus." + pk, { ok: {}, base: {} });
const susSave = (pk, s) => LS.set(P + "sus." + pk, s);
function susNotices(sn) {
  if (!sn.act?.done) return [];
  const pk = sn.pubkey, mine = [...sn.act.events.values()].filter(e => e.pubkey === pk), s = susState(pk), since = Math.floor(Date.now() / 1000) - SUS.RECENT, out = [];
  const my = st.myApps[pk];
  if (my?.apps) {
    const low = new Set([...my.apps].map(x => x.toLowerCase())), by = new Map();
    for (const e of mine) { const c = clientOf(e); if (c && !low.has(c.toLowerCase())) by.set(c, [...(by.get(c) || []), e]); }
    for (const [app, l] of by) { const key = "app:" + app.toLowerCase(); if (!s.ok[key]) out.push({ key, kind: "app", app, events: l.sort((a, b) => b.created_at - a.created_at) }); }
  }
  for (const [kind, k] of [[0, "profile"], [3, "follows"], [10002, "relays"]]) {
    const e = mine.filter(x => x.kind === kind).sort((a, b) => b.created_at - a.created_at)[0];
    if (!e || e.created_at < since || s.ok["k:" + kind] === e.id) continue;
    const b = s.base[kind] && s.base[kind].id !== e.id ? s.base[kind] : null, c = baseOf(e);
    out.push(kind === 0 ? { key: "k:0", kind: k, events: [e], fields: b ? SUS.FIELDS.filter(f => (b.fields || {})[f] !== c.fields[f]) : [] } : { key: "k:" + kind, kind: k, events: [e], before: b?.n, after: c.n });
  }
  for (const [kind, k] of [[5, "deletions"], [9734, "zaps"]]) {
    const okAt = Number(s.ok["k:" + kind] || 0), l = mine.filter(x => x.kind === kind && x.created_at >= since && x.created_at > okAt).sort((a, b) => b.created_at - a.created_at);
    if (l.length) out.push({ key: "k:" + kind, kind: k, events: l, sats: kind === 9734 ? l.reduce((t, e) => t + Math.floor(Number(e.tags.find(x => x[0] === "amount")?.[1] || 0) / 1000), 0) : 0 });
  }
  return out.sort((a, b) => b.events[0].created_at - a.events[0].created_at);
}
function susDismiss(pk, n) {
  const s = susState(pk), e = n.events[0];
  if (n.kind === "app") s.ok[n.key] = "1";
  else if (n.kind === "deletions" || n.kind === "zaps") s.ok[n.key] = String(Math.max(...n.events.map(x => x.created_at)));
  else { s.ok[n.key] = e.id; s.base[e.kind] = baseOf(e); }
  susSave(pk, s);
}
/** «Mis apps» de la cuenta: se lee (y descifra) de su copia NIP-78 una vez por sesión. null = aún no elegidas. */
async function loadMyApps(sn) {
  const pk = sn.pubkey, a = st.accounts.find(x => x.pubkey === pk);
  if (st.myApps[pk]?.state) return;
  const e = sn.entries.find(x => x.d === SUS.D);
  if (!e) { st.myApps[pk] = { state: "done", apps: null }; return; }
  if (!canSign(a)) { st.myApps[pk] = { state: "done", apps: null, locked: true }; return; }
  st.myApps[pk] = { state: "loading" };
  try { const o = await openEntry(a, e); const v = JSON.parse(o.text); st.myApps[pk] = { state: "done", apps: new Set(Array.isArray(v.apps) ? v.apps.map(String) : []) }; }
  catch { st.myApps[pk] = { state: "done", apps: null, failed: true }; }
  render();
}
async function saveMyApps(apps) {
  const a = acc(), sn = snap(), at = Math.floor(Date.now() / 1000), list = [...new Set([...apps].map(x => x.trim()).filter(Boolean))].sort();
  await writeEntry(a, sn.relays, SUS.D, JSON.stringify({ v: 1, apps: list }), null, sn.entries.find(x => x.d === SUS.D), at);
  st.myApps[a.pubkey] = { state: "done", apps: new Set(list) };
  delete st.opened[okey(a.pubkey, SUS.D)];
}
const SUS_ICON = { app: ic("question"), profile: ic("user"), follows: ic("list"), relays: ic("relay"), deletions: ic("erase"), zaps: ic("zap") };
function susTitle(n) {
  if (n.kind === "app") return T("sus_app", n.app);
  if (n.kind === "profile") return T("sus_profile");
  if (n.kind === "follows") return n.before != null && n.before !== n.after ? T("sus_follows_d", (n.after > n.before ? "+" : "−") + Math.abs(n.after - n.before)) : T("sus_follows");
  if (n.kind === "relays") return T("sus_relays");
  if (n.kind === "deletions") return TP("sus_deletions", n.events.length);
  return TP("sus_zaps", n.events.length);
}
function susMeta(n) {
  const when = ago(n.events[0].created_at);
  if (n.kind === "app") return `${TP("sus_events", n.events.length)} · ${when}`;
  if (n.kind === "profile") return when + (n.fields.length ? " · " + n.fields.map(f => T("pf_" + f)).join(", ") : "");
  if (n.kind === "follows" || n.kind === "relays") return when + (n.before != null && n.before !== n.after ? ` · ${n.before} → ${n.after}` : ` · ${n.after}`);
  if (n.kind === "zaps") return `${T("sus_recent")} · ${n.sats.toLocaleString(lang)} sats`;
  return `${T("sus_recent")} · ${when}`;
}
function susView(sn) {
  const pk = sn.pubkey, my = st.myApps[pk];
  if (!sn.act?.done || !my || my.state === "loading") { if (sn.act?.done && !my) loadMyApps(sn); return `<div class="center"><div class="spin" style="margin:30px auto 12px"></div><p class="muted">${T("act_loading")}</p></div>`; }
  const apps = appsOf([...sn.act.events.values()].filter(e => e.pubkey === pk));
  let h = `<p class="small muted">${T("sus_intro")}</p>`;
  if (!my.apps && apps.length) h += canSign(acc()) ? `<button class="row warnrow" data-a="myappsopen"><span class="ico w">${ic("question")}</span><span class="t"><div class="n">${T("myapps_ask")}</div><div class="m">${TP("myapps_ask_sub", apps.length)}</div></span><span class="chev">›</span></button>`
    : `<p class="small muted">${T(my.locked ? "myapps_readonly" : "myapps_none")}</p>`;
  const ns = susNotices(sn);
  if (!ns.length) h += `<p class="muted" style="padding:8px 10px">${T("sus_none")}</p>`;
  h += ns.map(n => `<div class="group sus"><button class="row" data-a="susopen" data-x="${esc(n.key)}"><span class="ico w">${SUS_ICON[n.kind]}</span><span class="t"><div class="n">${esc(susTitle(n))}</div><div class="m">${esc(susMeta(n))}</div></span><span class="chev">›</span></button>
    <div class="acts"><button class="btn t" data-a="susmine" data-x="${esc(n.key)}">${T("sus_mine")}</button><button class="btn t danger" data-a="go" data-x='${J({ v: "notmine", key: n.key })}'>${T("sus_notmine")}</button></div></div>`).join("");
  if (my.apps && canSign(acc())) h += `<button class="btn t" data-a="myappsopen">${T("myapps_edit")}</button>`;
  return h;
}
function myAppsView(sn) {
  const pk = sn.pubkey, apps = appsOf([...sn.act?.events.values() || []].filter(e => e.pubkey === pk)), my = st.myApps[pk];
  st.myPick ||= new Set(my?.apps || []);
  return `<p class="small">${T("myapps_intro")}</p><div class="group" style="padding:4px 8px">${apps.map((a, i) => `${i ? '<hr class="divider">' : ""}<label class="row click"><input type="checkbox" data-a="myapptog" data-x="${esc(a.name)}" ${st.myPick.has(a.name) ? "checked" : ""}><span class="t"><div class="n">${esc(a.name)}</div><div class="m">${TP("sus_events", a.n)} · ${ago(a.last)}</div></span></label>`).join("") || `<p class="muted">${T("myapps_empty")}</p>`}</div>
    <p class="small muted">${T("myapps_note")}</p><button class="btn p block" data-a="myappsave">${T("myapps_save")}</button>`;
}
function notMineView(sn, r) {
  const n = susNotices(sn).find(x => x.key === r.key);
  return `<div class="center"><div class="big bad">${ic("warn")}</div><h3>${T("notmine_title")}</h3>${n?.app ? `<p class="small">${T("notmine_app", `<b>${esc(nameOf(acc()))}</b>`, `<b>${esc(n.app)}</b>`)}</p>` : ""}</div>
    <div class="group"><b>${T("todo_title")}</b><ol class="small todo"><li>${T("notmine_check")}</li><li>${T("notmine_revoke")}</li><li>${T("notmine_else")}</li></ol></div>
    <div class="acts"><button class="btn" data-a="back">${T("close")}</button>${canSign(acc()) ? `<button class="btn p" data-a="go" data-x='{"v":"leak"}'>${T("notmine_go")}</button>` : ""}</div>`;
}
/** Todo lo firmado de la cuenta, una línea por evento, tal cual (también lo que solo está en caché). */
function allSigned(sn) {
  const m = new Map(); for (const e of [...sn.entries.flatMap(x => x.events), ...sn.lists, ...(sn.act ? sn.act.events.values() : [])]) m.set(e.id, e);
  return [...m.values()].sort((a, b) => a.created_at - b.created_at);
}
function download(name, text, type) {
  const url = URL.createObjectURL(new Blob([text], { type })), l = document.createElement("a");
  l.href = url; l.download = name; document.body.appendChild(l); l.click(); l.remove(); setTimeout(() => URL.revokeObjectURL(url), 5000);
}
const jsonl = evs => evs.map(e => JSON.stringify({ id: e.id, pubkey: e.pubkey, created_at: e.created_at, kind: e.kind, tags: e.tags, content: e.content, sig: e.sig })).join("\n") + "\n";
const stamp = () => new Date().toISOString().slice(0, 10);
/** Lee un archivo .jsonl (o un .json con una lista) y se queda con los eventos firmados por esta cuenta que verifican. */
function parseImport(text, pk) {
  let raw = [];
  const t = text.trim();
  if (t.startsWith("[")) { try { raw = JSON.parse(t); } catch { raw = []; } }
  else raw = t.split("\n").map(l => { try { return JSON.parse(l); } catch { return null; } });
  const out = new Map(); let bad = 0, other = 0;
  for (const e of raw) {
    if (!e || typeof e !== "object" || typeof e.id !== "string") { bad++; continue; }
    if (!N.verify(e)) { bad++; continue; }
    if (e.pubkey !== pk && !(e.kind === 1059 && e.tags.some(x => x[0] === "p" && x[1] === pk))) { other++; continue; }
    out.set(e.id, e);
  }
  return { events: [...out.values()], bad, other };
}

// ---------- Operaciones en grupo ----------
const hasAtRelay = (r, ev) => { const sn = snap(); if (!sn?.reached.has(r)) return null; return copiesOf({ ...sn, relays: [r] }, ev)[0].state !== "missing"; };
const missingAtRelay = (r, ev) => { const sn = snap(); if (!sn?.reached.has(r)) return true; return needsSync(copiesOf({ ...sn, relays: [r] }, ev)[0]); };
/** Datos que, borrados de [relays], no quedarían en ningún otro relay que respondió. */
function orphansOf(relays, picks) {
  const sn = snap(); if (!sn) return [];
  return picks.filter(([, ev]) => !copiesOf(sn, ev).some(c => !relays.includes(c.relay) && c.state !== "missing" && c.state !== "unknown"));
}
const labelOfKey = (k, ev) => k.startsWith("v:") ? evTitle(ev[0]).slice(0, 60) : k.startsWith("e:") ? k.slice(2) : listTitle(ev[0]);
function groupBar(sn) {
  const n = st.sel.size, a = acc(), others = st.accounts.some(x => x.pubkey !== a.pubkey && canSign(x));
  const hasEntries = [...st.sel].some(k => k.startsWith("e:"));
  const b = (act, icon, label, on, cls = "") => `<button data-a="${act}" class="${cls}" ${on ? "" : "disabled"}><span class="i">${icon}</span>${label}</button>`;
  if (cur().v === "act" || [...st.sel].some(k => k.startsWith("v:")))
    return `<div class="gbar">${b("gcopy", "⇪", T("g_copy"), n && canSign(a))}${b("gdel", "⇣", T("g_delete"), n && canSign(a), "d")}${b("gexport", ic("download"), T("export"), n)}${b("gmore", "⋯", T("g_more"), true)}</div>`;
  return `<div class="gbar">${b("gcopy", "⇪", T("g_copy"), n)}${b("gdel", "⇣", T("g_delete"), n && canSign(a), "d")}${b("gacc", ic("user"), T("g_account"), hasEntries && others)}${b("gmore", "⋯", T("g_more"), true)}</div>`;
}
const grpRelays = () => [...new Set([...snap().relays, ...appRelays(), ...st.grp.extra])];
const grpKeys = () => st.grp?.keys || [...(st.sel || [])];
function grpOpen(kind, preset, keys) {
  st.grp = { kind, extra: [], chosen: new Set(), keys };
  const picks = grpKeys().map(k => { try { return [k, eventsOf(k)]; } catch { return null; } }).filter(Boolean);
  if (preset) st.grp.chosen = new Set(preset);
  else if (kind === "copy") {
    const ok = picks.filter(([, ev]) => !noResend(ev));
    grpRelays().forEach(r => { if (snap().reached.has(r) && ok.some(([, ev]) => missingAtRelay(r, ev)) && (ratingOf(signalsOf(r))?.stars ?? 3) >= 3) st.grp.chosen.add(r); });
  }
  grpRender();
}
function grpRender() {
  const g = st.grp, del = g.kind === "delete", sn = snap();
  const picks = grpKeys().map(k => { try { return [k, eventsOf(k)]; } catch { return null; } }).filter(Boolean);
  const ok = picks.filter(([, ev]) => !noResend(ev)), plain = picks.length - ok.length;
  const relays = grpRelays();
  const count = r => del ? picks.filter(([, ev]) => hasAtRelay(r, ev) !== false).length : ok.filter(([, ev]) => missingAtRelay(r, ev)).length;
  const counts = Object.fromEntries(relays.map(r => [r, count(r)]));
  const tgt = relays.filter(r => g.chosen.has(r) && counts[r] > 0), work = tgt.reduce((x, r) => x + counts[r], 0);
  const bytes = picks.reduce((x, [, ev]) => x + ev.reduce((y, e) => y + e.content.length, 0), 0);
  const rows = relays.map(r => {
    const n = counts[r], known = sn.reached.has(r), on = g.chosen.has(r) && n > 0;
    const sub = !known && sn.relays.includes(r) ? T("g_unknown") : del ? (n ? T("g_has", n, picks.length) : T("g_has_none")) : (n ? T("g_missing", n, picks.length) : T("g_all_there"));
    return `<button class="grow${on ? " on" : ""}" ${n ? `data-a="grel" data-x="${esc(r)}"` : "disabled"}>${cbx(on ? "on" : "")}<span class="t"><div class="n mono">${esc(host(r))}</div><div class="m">${esc(sub)}</div></span>${starsHtml(ratingOf(signalsOf(r))?.stars)}</button>`;
  }).join("");
  const warn = [];
  if (!del && plain) warn.push(TP("g_w_plain", plain));
  if (!del) tgt.forEach(r => { const s = ratingOf(signalsOf(r))?.stars; if (s != null && s <= 2) warn.push(T("g_w_low", host(r), s)); });
  if (del) { const o = orphansOf(tgt, picks).length; if (o) warn.push(TP("g_w_orphan", o)); }
  const nRel = TP("g_relays", tgt.length);
  sheet(`<div class="pk"><div class="pk-body" style="padding-top:14px"><h3 style="margin:0">${T(del ? "g_delete" : "g_copy")}</h3><div class="small muted">${TP("sel_count", picks.length)} · ${size(bytes)}</div>
    <div class="grows">${rows}</div>${del ? "" : `<button class="btn t small" data-a="grpother">${T("g_other")}</button>`}
    ${warn.map(w => `<div class="gwarn${del ? " d" : ""}">${ic("warn")} ${esc(w)}</div>`).join("")}</div>
    <div class="pk-bar"><div class="small muted">${tgt.length ? T(del ? "g_del_sum" : "g_copy_sum", work, nRel) : T("g_pick_relays")}</div>
    <button class="btn block ${del ? "dfill" : "p"}" data-a="grpgo" ${tgt.length && work ? "" : "disabled"}>${T(del ? "g_del_go" : "g_copy_go", nRel)}</button></div></div>`);
  $(".sheet").classList.add("tall");
}
function groupResult(del, out) {
  const lines = out.map(o => {
    const bad = o.failed > 0 || o.ignored > 0;
    const parts = [T(del ? "g_r_deleted" : "g_r_copied", host(o.relay), o.done)];
    if (o.failed) parts.push(T("g_r_failed", o.failed) + (o.reason ? ` («${o.reason.slice(0, 80)}»)` : ""));
    if (o.ignored) parts.push(T("g_r_ignored", o.ignored));
    return `<div class="${bad ? "warn" : ""}">${bad ? ic("warn") : "✓"} ${esc(parts.join(" · "))}</div>`;
  }).join("");
  const sk = out[0]?.skipped ? `<p class="small muted">${TP("g_r_skipped", out[0].skipped)}</p>` : "";
  setTimeout(() => dialog(`<h3>${T("g_result")}</h3><div class="gres">${lines}</div>${sk}<div class="acts"><button class="btn p" data-a="gdone">${T("g_done")}</button></div>`), 0);
}
function relaysGroup(sn, events, key) {
  const c = copiesOf(sn, events), miss = c.filter(needsSync).length;
  const lab = x => x.state === "current" ? `<span class="badge ok-b">✓ ${T("relay_current")}</span>`
    : x.state === "older" ? `<span class="badge lock">${T("relay_older", ago(x.at))}</span>`
    : x.state === "partial" ? `<span class="badge lock">${T("relay_partial")}</span>`
    : x.state === "missing" ? `<span class="badge plain">${ic("x", "sm")} ${T("relay_missing")}</span>`
    : `<span class="badge">${T(wsBlocked(x.relay) ? "ri_ws_short" : "relay_unknown")}</span>`;
  const signer = canSign(acc());
  const acts = x => x.state === "unknown" ? "" : (x.state === "older" && signer ? `<button class="btn t small" data-a="cmpopen" data-x='${J({ key, relay: x.relay })}'>${T("cmp_action")}</button>` : "") + (needsSync(x) ? `<button class="btn t small" data-a="relaycopy" data-x='${J({ key, relay: x.relay })}'>${T("relay_copy_here")}</button>` : "")
    + (signer && ["current", "older", "partial"].includes(x.state) ? `<button class="btn t small danger" data-a="relaydelask" data-x='${J({ key, relay: x.relay })}'>${T("delete")}</button>` : "");
  const warn = x => warnings(x.relay, events).map(w => `<div class="warn small">${ic("warn")} ${esc(w)}</div>`).join("");
  return `<div class="group"><b>${T("relays_where")}</b>${c.map(x => `<div class="tagrow"><button class="v mono rlink" data-a="relayinfo" data-x="${esc(x.relay)}" data-k="${esc(key)}">${esc(host(x.relay))}</button>${lab(x)}${acts(x)}</div>${warn(x)}`).join("")}
    <div class="stack">${miss ? `<button class="btn block" data-a="sync" data-x="${esc(key)}">${T("relays_sync", miss)}</button>` : ""}<button class="btn block" data-a="relayother" data-x="${esc(key)}">${T("relay_copy_other")}</button></div>
    <p class="small muted">${T("relays_sync_note")} ${T("relays_where_note")}</p></div>`;
}
async function refresh() {
  const a = acc(); if (!a) return;
  st.loading = true; st.failed = false; render();
  try {
    const old = st.snaps[a.pubkey], sn = await load(a.pubkey);
    if (old?.act) { sn.act = old.act; mergeAddr(sn); }
    st.snaps[a.pubkey] = sn; Stats.record(sn);
  } catch { if (!st.snaps[a.pubkey]) st.failed = true; }
  st.loading = false; render();
  const sn0 = snap();
  if (sn0) { askMonitors([...new Set([...sn0.relays, ...appRelays()])]); if (!(a.pubkey in st.follows)) loadFollows(a.pubkey, sn0.relays); }
  // Fichas NIP-11 que aún no tenemos (se guardan mientras la página está abierta)
  const miss = (snap()?.relays || []).filter(r => !(r in st.info));
  if (miss.length) await Promise.all(miss.map(async r => { st.info[r] = await N.relayInfo(r); }));
  if (miss.length) render();
}
async function infoOf(r) { askMonitors([r]); if (!(r in st.info)) { st.info[r] = await N.relayInfo(r); } return st.info[r]; }

// ---------- Fiabilidad de los relays ----------
// Historial local (solo en este navegador): si respondió, qué datos tenía cada relay y cuáles perdió sin que los borraras.
const Stats = {
  d: null,
  get() { return this.d ||= Object.assign({ seen: {}, had: {}, lost: {} }, LS.get(P + "relaystats") || {}); },
  save() { const d = this.get(), cut = now() - 90 * 86400; for (const r in d.lost) for (const a in d.lost[r]) if (d.lost[r][a] < cut) delete d.lost[r][a]; LS.set(P + "relaystats", d); },
  record(sn) {
    const d = this.get(), every = new Set(Object.values(sn.index).flatMap(m => Object.keys(m))), mine = d.had[sn.pubkey] ||= {};
    for (const r of sn.relays) {
      d.seen[r] = ((d.seen[r] || "") + (sn.reached.has(r) ? "1" : "0")).slice(-30);
      if (!sn.reached.has(r) || sn.truncated.has(r)) continue;
      const has = new Set(Object.keys(sn.index[r] || {}));
      for (const a of mine[r] || []) if (!has.has(a) && every.has(a)) { const l = d.lost[r] ||= {}; if (!(a in l)) l[a] = now(); }
      mine[r] = [...has];
    }
    this.save();
  },
  forget(pk, addrs, relay) { const m = this.get().had[pk]; if (!m) return; for (const r in m) if (!relay || r === relay) m[r] = m[r].filter(a => !addrs.includes(a)); this.save(); },
  history(r) { const s = this.get().seen[r]; return s ? [s.split("").filter(x => x === "1").length, s.length] : null; },
  retention(pk, r) {
    const l = Object.keys(this.get().lost[r] || {}).filter(a => a.split(":")[1] === pk), h = this.get().had[pk]?.[r] || [];
    const kept = new Set([...h, ...l]).size;
    return kept ? [l.length, kept] : null;
  },
};
const MONITOR_RELAYS = ["wss://relay.nostr.watch", "wss://history.nostr.watch", "wss://monitorlizard.nostr1.com", "wss://relaypag.es"];
/** Monitores NIP-66 (eventos 30166) de los últimos 7 días; «en línea» = aviso de las últimas 3 h. */
async function askMonitors(relays) {
  const t = Date.now(), todo = relays.filter(r => (st.monAsked[r] || 0) < t - 30 * 60000);
  if (!todo.length) return;
  todo.forEach(r => st.monAsked[r] = t);
  try {
    const evs = (await N.query(MONITOR_RELAYS, [{ kinds: [30166], "#d": todo.flatMap(r => [r, r + "/"]), since: now() - 7 * 86400, limit: 2000 }], 7000)).filter(N.verify);
    const by = {};
    for (const e of evs) { const r = normRelay(tag(e, "d") || ""); if (!r) continue; const m = by[r] ||= {}; if (!m[e.pubkey] || m[e.pubkey].created_at < e.created_at) m[e.pubkey] = e; }
    for (const [r, m] of Object.entries(by)) {
      const l = Object.values(m), rtt = l.map(e => +(e.tags.find(x => x[0] === "rtt-open") || [])[1]).filter(Number.isFinite).sort((a, b) => a - b);
      st.mon[r] = { online: l.filter(e => e.created_at > now() - 3 * 3600).length, total: l.length, last: Math.max(...l.map(e => e.created_at)), ms: rtt.length ? rtt[Math.floor(rtt.length / 2)] : null };
    }
    render(); refreshSheet();
  } catch {}
}
/** Relay → cuántas cuentas de las que sigues lo tienen en su lista NIP-65. */
async function loadFollows(pk, relays) {
  st.follows[pk] = null;
  try {
    const c = (await N.query([...new Set([...relays, ...INDEXERS])], [{ kinds: [3], authors: [pk], limit: 1 }], 6000)).filter(e => e.pubkey === pk).sort((a, b) => b.created_at - a.created_at)[0];
    const fol = [...new Set((c?.tags || []).filter(t => t[0] === "p" && /^[0-9a-f]{64}$/i.test(t[1] || "")).map(t => t[1].toLowerCase()))].slice(0, 1000);
    const out = {};
    if (fol.length) {
      const lists = [];
      for (let i = 0; i < fol.length; i += 250) lists.push(...await N.query([...INDEXERS, ...relays.slice(0, 3)], [{ kinds: [RELAY_LIST], authors: fol.slice(i, i + 250) }], 8000));
      const latest = {}; for (const e of lists) if (!latest[e.pubkey] || latest[e.pubkey].created_at < e.created_at) latest[e.pubkey] = e;
      for (const e of Object.values(latest)) for (const r of new Set(e.tags.filter(t => t[0] === "r" && t[1]).map(t => normRelay(t[1])).filter(Boolean))) out[r] = (out[r] || 0) + 1;
    }
    st.follows[pk] = out;
  } catch { st.follows[pk] = {}; }
  render(); refreshSheet();
}
function signalsOf(r) {
  const sn = snap(), m = st.mon[r], h = Stats.history(r), k = acc() ? Stats.retention(acc().pubkey, r) : null, f = st.follows[acc()?.pubkey];
  return { monOnline: m?.online, monTotal: m?.total, monLast: m?.last, histOk: h?.[0], histTotal: h?.[1], lost: k?.[0], kept: k?.[1],
    follows: f ? (f[r] || 0) : null, counting: f === null, ms: sn?.latency?.[r] ?? m?.ms ?? null };
}
const W = { avail: 40, keep: 30, follows: 20, speed: 10 };
/** Igual que RelayRating en Android: 4 señales con peso fijo; si falta alguna, su peso se reparte; con pérdidas, como mucho 3★. */
function ratingOf(s) {
  const mon = s.monTotal ? s.monOnline / s.monTotal : null, hist = (s.histTotal || 0) >= 3 ? s.histOk / s.histTotal : null;
  const v = {
    avail: mon == null ? hist : hist == null ? mon : 0.4 * mon + 0.6 * hist,
    keep: s.lost == null || !s.kept ? null : Math.max(0, 1 - s.lost / s.kept * 2),
    follows: s.follows == null ? null : Math.min(1, Math.log10(1 + s.follows) / Math.log10(51)),
    speed: s.ms == null ? null : Math.max(0, Math.min(1, (1500 - s.ms) / 1200)),
  };
  const ks = Object.keys(W).filter(k => v[k] != null);
  if (ks.length < 2) return null;
  const score = ks.reduce((a, k) => a + v[k] * W[k], 0) / ks.reduce((a, k) => a + W[k], 0);
  const raw = Math.min(5, Math.max(1, Math.round(score * 5))), capped = (s.lost || 0) > 0 && raw > 3;
  return { score, stars: capped ? 3 : raw, capped, partial: ks.length < 4, ...v };
}
const STAR = on => `<svg viewBox="0 0 24 24"><path class="${on ? "on-s" : "off-s"}" d="M12 2.6l2.9 6 6.6.8-4.9 4.6 1.3 6.5L12 17.3l-5.9 3.2 1.3-6.5L2.5 9.4l6.6-.8z"/></svg>`;
const starsHtml = (n, big) => n == null ? `<span class="small muted">${T("rel_nodata")}</span>`
  : `<span class="stars${big ? " big" : ""}" role="img" aria-label="${T("rel_stars", n)}">${[1, 2, 3, 4, 5].map(i => STAR(i <= n)).join("")}</span>`;
function summaryLine(s) {
  const p = [], mon = s.monTotal ? s.monOnline / s.monTotal : null;
  if (mon != null) p.push(mon < .5 ? `<span style="color:var(--danger)">${T("rel_down")}</span>` : `<span style="color:#2E8A5A">${T("rel_online")}</span>`);
  if (s.follows != null) p.push(T("rel_follows_short", s.follows));
  if ((s.histTotal || 0) >= 3) p.push(T("rel_answered", Math.round(s.histOk * 100 / s.histTotal) + "%"));
  if (s.lost > 0) p.push(`<span style="color:var(--lock)">${T("rel_lost_short", s.lost)}</span>`);
  return p.length ? `<div class="small" style="margin-top:4px">${p.join(" · ")}</div>` : "";
}
function reliability(r) {
  const s = signalsOf(r), g = ratingOf(s), pc = x => Math.round(x * 100) + "%";
  const sig = (ic, title, body, v) => `<div class="sig"><span class="ic">${ic}</span><span class="tx"><b>${title}</b><span>${esc(body)}</span>${v == null ? "" : `<span class="bar"><i style="width:${pc(v)}"></i></span>`}</span></div>`;
  const mon = s.monTotal ? T("rel_avail_mon", s.monOnline, s.monTotal, ago(s.monLast)) : T("rel_avail_nomon");
  const hist = (s.histTotal || 0) >= 3 ? T("rel_avail_hist", s.histOk, s.histTotal) : T("rel_avail_nohist");
  const word = g ? T("rel_w" + g.stars) : T("rel_unrated");
  let h = `<div class="sec">${T("rel_title")}</div><div class="score">${starsHtml(g?.stars, true)}<span><b>${word}</b>${g ? `<span class="small muted">${T(g.partial ? "rel_partial" : "rel_full")}</span>` : ""}</span></div>`
    + sig(ic("signal"), T("rel_avail"), `${mon} · ${hist}`, g?.avail)
    + sig(ic("database"), T("rel_keep"), !s.kept ? T("rel_keep_none") : s.lost > 0 ? T("rel_keep_lost", s.lost, s.kept) : T("rel_keep_ok", s.kept), g?.keep)
    + sig(ic("users"), T("rel_follows"), s.counting ? T("rel_follows_wait") : T("rel_follows_v", s.follows || 0), g?.follows)
    + sig(ic("zap"), T("rel_speed"), s.ms != null ? T("rel_speed_v", s.ms) : T("rel_speed_none"), g?.speed);
  if (g) h += `<details class="how"><summary>${T("rel_how")}</summary><table>${[["rel_avail", "avail"], ["rel_keep", "keep"], ["rel_follows", "follows"], ["rel_speed", "speed"]].map(([l, k]) =>
    `<tr><td>${T(l)} (${W[k]}%)</td><td>${g[k] == null ? T("rel_no_signal") : pc(g[k])}</td></tr>`).join("")}<tr><td><b>${T("rel_total")}</b></td><td><b>${pc(g.score)} → ${g.stars} ★${g.capped ? " " + T("rel_cap") : ""}</b></td></tr></table></details>`;
  return h;
}
/** Vuelve a pintar la ficha abierta (si la hay) cuando llegan monitores o seguidos. */
function refreshSheet() { const el = $("#ri"); if (el && el.dataset.r) el.innerHTML = relaySheet(el.dataset.r, el.dataset.k || undefined); }
async function loadProfiles() {
  const miss = st.accounts.map(a => a.pubkey).filter(pk => !st.profiles[pk]);
  if (!miss.length) return;
  try {
    const evs = await N.query([...INDEXERS, ...appRelays()], [{ kinds: [0], authors: miss }], 5000);
    for (const pk of miss) {
      const e = evs.filter(x => x.pubkey === pk).sort((a, b) => b.created_at - a.created_at)[0];
      let o = {}; try { o = JSON.parse(e?.content || "{}"); } catch {}
      st.profiles[pk] = { name: (o.display_name || o.name || "").trim() || null, picture: /^https:\/\//.test(o.picture || "") ? o.picture : null };
    }
    LS.set(P + "profiles", st.profiles); render();
  } catch {}
}

// ---------- Escribir (siempre cifrado) ----------
async function publishSigned(s, relays, t) {
  const ev = await s.sign(t);
  if (await N.publish(relays, ev) === 0) throw new TErr("offline");
  return ev;
}
async function decode(s, pk, content) {
  const enc = encoding(content);
  if (enc === "nip44") return await s.dec44(pk, content);
  if (enc === "nip04") return await s.dec04(pk, content);
  return content;
}
// ---------- Copias de Kiroku protegidas con contraseña (TAN-001) ----------
// Formato de Kiroku v3 (terminal/core/cipher.py): la parte lleva "sealed": "BITACORA-CIFRADO 1\n<base64>",
// nonce (12) + AES-256-GCM(clave maestra, gzip(JSON de archivos)). La clave maestra va en la parte
// «Claves del cifrado» (kiroku/.bitacora), cifrada con PBKDF2-SHA256(contraseña). Todo solo en memoria.
const KR = { MAGIC: "BITACORA-CIFRADO 1", KEYS_D: "kiroku/.bitacora", FILE: ".bitacora/cifrado.json", keys: {} };
const krSealed = t => { try { const s = JSON.parse(t)?.sealed; return typeof s === "string" && s.startsWith(KR.MAGIC) ? s : null; } catch { return null; } };
const b64d = s => Uint8Array.from(atob(s), c => c.charCodeAt(0));
async function krUnlock(cfgText, secret) {
  let cfg; try { cfg = JSON.parse(cfgText); } catch { throw new TErr("nokeys"); }
  const it = cfg.iterations || 200000;
  for (const [f, s] of [["password", secret], ["recovery", secret.toUpperCase().replace(/[^A-Z0-9]/g, "")]]) {
    const w = cfg[f]; if (!w?.salt || !w?.key || !s) continue;
    try {
      const base = await crypto.subtle.importKey("raw", new TextEncoder().encode(s), "PBKDF2", false, ["deriveKey"]);
      const kek = await crypto.subtle.deriveKey({ name: "PBKDF2", hash: "SHA-256", salt: b64d(w.salt), iterations: it }, base, { name: "AES-GCM", length: 256 }, false, ["decrypt"]);
      const data = b64d(w.key), raw = await crypto.subtle.decrypt({ name: "AES-GCM", iv: data.slice(0, 12) }, kek, data.slice(12));
      return await crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["decrypt"]);   // no extraíble
    } catch {}
  }
  throw new TErr("wrongpass");
}
async function krOpen(text, key) {
  const { sealed, ...rest } = JSON.parse(text), data = b64d(sealed.slice(KR.MAGIC.length).replace(/\s/g, ""));
  const z = await crypto.subtle.decrypt({ name: "AES-GCM", iv: data.slice(0, 12) }, key, data.slice(12));
  const files = JSON.parse(await new Response(new Blob([z]).stream().pipeThrough(new DecompressionStream("gzip"))).text());
  return JSON.stringify({ ...rest, files });
}
async function openEntry(a, e, nocache) {
  const k = okey(a.pubkey, e.d);
  if (st.opened[k] && !nocache) return st.opened[k];
  const s = e.enc === "plain" || e.enc === "empty" ? null : signerOf(a);
  const first = s ? await decode(s, a.pubkey, e.main.content) : e.main.content;
  let o;
  if (!e.parts.length) o = { text: first, manifest: null };
  else {
    let m; try { m = JSON.parse(first); } catch { throw new TErr("unreadable"); }
    const n = Number.isInteger(m.parts) ? m.parts : e.parts.length;
    if (e.parts.length < n) throw new TErr("unreadable");
    let z = ""; for (const p of e.parts.slice(0, n)) z += await decode(signerOf(a), a.pubkey, p.content);
    try { o = { text: await gunB64(z), manifest: m }; } catch { throw new TErr("unreadable"); }
  }
  if (!nocache) st.opened[k] = o;
  return o;
}

// ---------- Comparar versiones entre relays (TAN-005) ----------
/** La versión que tiene [r] de un dato (entrada con sus partes, o lista), sin descifrar. */
async function versionAt(r, pk, events) {
  const main = events[events.length - 1], d = tag(main, "d");
  const f = main.kind === APP_DATA && d ? { kinds: [APP_DATA], authors: [pk], "#d": [d, ...Array.from({ length: 300 }, (_, i) => `${d}/${i}`)] }
    : { kinds: [main.kind], authors: [pk], ...(d ? { "#d": [d] } : {}), limit: 5 };
  const got = (await N.query([r], [f], 8000)).filter(e => e.pubkey === pk && N.verify(e));
  if (main.kind === APP_DATA) return got;
  const last = got.sort((a, b) => b.created_at - a.created_at)[0]; return last ? [last] : [];
}
/** Un dato como texto para comparar: entradas descifradas (y abiertas si son de Kiroku y hay clave); listas, público + privado. */
async function comparable(a, events) {
  const main = events[events.length - 1];
  if (main.kind === APP_DATA) {
    const e = group(events).find(x => x.d === tag(main, "d")) || group(events)[0]; if (!e) throw new TErr("unreadable");
    const t = (await openEntry(a, e, true)).text, k = KR.keys[a.pubkey];
    if (k && krSealed(t)) { try { return await krOpen(t, k); } catch {} }
    return t;
  }
  let priv = [];
  if (main.content.trim()) { try { priv = JSON.parse(await decode(signerOf(a), a.pubkey, main.content)); } catch { priv = []; } }
  return JSON.stringify({ public: main.tags.filter(t => t[0] !== "d"), private: priv });
}
const Diff = {
  fields(x, y) {
    let a, b; try { a = JSON.parse(x); b = JSON.parse(y); } catch { return null; }
    if (typeof a !== "object" || typeof b !== "object" || !a || !b) return null;
    const flat = (v, p, o) => { if (v && typeof v === "object") { const ks = Array.isArray(v) ? v.map((_, i) => i) : Object.keys(v); if (!ks.length) o[p || "·"] = Array.isArray(v) ? "[]" : "{}"; ks.forEach(k => flat(v[k], Array.isArray(v) ? `${p}[${k}]` : p ? `${p}.${k}` : k, o)); } else o[p || "·"] = typeof v === "string" ? v : JSON.stringify(v); return o; };
    const fa = flat(a, "", {}), fb = flat(b, "", {}), out = [];
    for (const k in fa) if (!(k in fb)) out.push({ path: k, kind: "removed", before: fa[k] }); else if (fa[k] !== fb[k]) out.push({ path: k, kind: "changed", before: fa[k], after: fb[k] });
    for (const k in fb) if (!(k in fa)) out.push({ path: k, kind: "added", after: fb[k] });
    return out;
  },
  /** Por líneas (LCS), con 2 de contexto; "…" = líneas iguales omitidas. Igual que Diff.lines en Android. */
  lines(x, y, ctx = 2, max = 4000) {
    const a = x.split("\n"), b = y.split("\n");
    let pre = 0; while (pre < a.length && pre < b.length && a[pre] === b[pre]) pre++;
    let suf = 0; while (suf < a.length - pre && suf < b.length - pre && a[a.length - 1 - suf] === b[b.length - 1 - suf]) suf++;
    const ma = a.slice(pre, a.length - suf), mb = b.slice(pre, b.length - suf), mid = [];
    if (ma.length * mb.length <= max * max) {
      const n = ma.length, m = mb.length, dp = Array.from({ length: n + 1 }, () => new Int32Array(m + 1));
      for (let i = n - 1; i >= 0; i--) for (let j = m - 1; j >= 0; j--) dp[i][j] = ma[i] === mb[j] ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
      let i = 0, j = 0;
      while (i < n && j < m) { if (ma[i] === mb[j]) { mid.push([" ", ma[i]]); i++; j++; } else if (dp[i + 1][j] >= dp[i][j + 1]) mid.push(["-", ma[i++]]); else mid.push(["+", mb[j++]]); }
      while (i < n) mid.push(["-", ma[i++]]); while (j < m) mid.push(["+", mb[j++]]);
    } else { ma.forEach(l => mid.push(["-", l])); mb.forEach(l => mid.push(["+", l])); }
    const all = [...a.slice(0, pre).map(l => [" ", l]), ...mid, ...a.slice(a.length - suf).map(l => [" ", l])];
    const keep = new Array(all.length).fill(false);
    all.forEach(([op], k) => { if (op !== " ") for (let q = Math.max(0, k - ctx); q <= Math.min(all.length - 1, k + ctx); q++) keep[q] = true; });
    const out = []; let skip = 0;
    all.forEach((l, k) => { if (keep[k]) { if (skip) { out.push(["…", skip]); skip = 0; } out.push(l); } else skip++; });
    if (skip && out.length) out.push(["…", skip]);
    return out;
  },
};
function compareSheet() {
  const c = st.cmp;
  if (!c.older) return sheet(`<h3>${T("cmp_action")}</h3><p class="muted">${T("cmp_loading")}</p>`);
  const fields = Diff.fields(c.older, c.current), lines = Diff.lines(pretty(c.older), pretty(c.current));
  const n = fields ? fields.length : lines.filter(l => l[0] === "-" || l[0] === "+").length;
  let h = `<h3>${T("cmp_action")}</h3><p class="small muted">${T("cmp_older", host(c.relay), fullDate(c.at))}</p>
    <div class="seg">${["visual", "code"].map(m => `<button class="${c.view === m ? "on" : ""}" data-a="cmpview" data-x="${m}">${T(m === "visual" ? "view_visual" : "view_code")}</button>`).join("")}</div>
    <p><b>${n ? TP("cmp_count", n) : T("cmp_none")}</b></p>`;
  if (c.view === "visual") h += !fields ? `<p class="small muted">${T("cmp_not_json")}</p>` : fields.map(f => `<div class="dfield"><div class="dh"><span class="mono">${esc(f.path)}</span><span class="dk ${f.kind}">${T("cmp_" + f.kind)}</span></div>${f.before != null ? `<div class="mono dminus">− ${esc(String(f.before).slice(0, 300))}</div>` : ""}${f.after != null ? `<div class="mono dplus">+ ${esc(String(f.after).slice(0, 300))}</div>` : ""}</div>`).join("");
  else h += `<p class="small muted">${T("cmp_legend")}</p><pre class="content mono diff">${lines.slice(0, 1500).map(([op, t]) => op === "…" ? `<span class="muted">⋯ ${TP("cmp_same_lines", t)}</span>` : `<span class="${op === "-" ? "dminus" : op === "+" ? "dplus" : ""}">${esc(op + " " + t)}</span>`).join("\n")}</pre>`;
  h += `<div class="stack"><button class="btn block p" data-a="cmpover">${T("cmp_overwrite")}</button></div>`;
  sheet(h);
}
/**
 * Plan de escritura (TAN-012), lo mismo que Vault.plan en Android: en orden de publicación (las partes primero y el
 * índice al final) y las etiquetas d que se borran después, solo si el índice se publicó.
 * setId (formato nuevo): partes en d/<setId>/N e índice con ["set", setId]; se borran todas las partes anteriores.
 * Formato antiguo: d/N como siempre; se borran solo las que sobran. Sin manifest: un evento, se borran las partes.
 */
async function writePlan(d, text, manifest, old, setId, tms) {
  const oldParts = [...(old?.parts || []), ...(old?.leftovers || [])].map(e => tag(e, "d")).filter(Boolean);
  if (!manifest) return { writes: [[d, text, []]], del: oldParts };
  const z = await gzB64(text), ps = chunks(z), m = JSON.stringify({ ...manifest, parts: ps.length, len: z.length, t: tms });
  if (setId) {
    const writes = [...ps.map((p, i) => [`${d}/${setId}/${i}`, p, []]), [d, m, [["set", setId]]]], keep = new Set(writes.map(w => w[0]));
    return { writes, del: oldParts.filter(x => !keep.has(x)) };
  }
  const n = old && !old.set ? old.parts.length : 0, del = [];
  for (let i = ps.length; i < n; i++) del.push(`${d}/${i}`);
  return { writes: [...ps.map((p, i) => [`${d}/${i}`, p, []]), [d, m, []]], del };
}
/** Fecha de lo que se escribe: ahora, y siempre después de lo que había (si no, los relés se quedarían con lo viejo). */
const writeAt = (at, old) => Math.max(at, old ? Math.max(...[...old.events, ...(old.leftovers || [])].map(e => e.created_at)) + 1 : 0);
/**
 * Guarda text en la entrada d de la cuenta a (cifrado con NIP-44 para ella). manifest: copia por partes, en el formato
 * de old (o el nuevo con newFormat). Si se corta después de publicar algo: TErr("partial").
 */
async function writeEntry(a, relays, d, text, manifest, old, at, newFormat = !!old?.set) {
  const s = signerOf(a), me = a.pubkey, when = writeAt(at, old);
  const { writes, del } = await writePlan(d, text, manifest, old, manifest && newFormat ? newSetId(old?.set) : null, at * 1000);
  let i = 0, done = 0;
  try {
    for (const [dd, plain, extra] of writes) {
      st.busy = T("busy_step", ++i, writes.length); render();
      if (new TextEncoder().encode(plain).length > 65000) throw new TErr("big");
      const enc = await s.enc44(me, plain);
      if (encoding(enc) !== "nip44") throw new TErr("notenc");
      await publishSigned(s, relays, { kind: APP_DATA, created_at: when, tags: [["d", dd], ...extra], content: enc }); done++;
    }
  } catch (e) { throw done ? new TErr("partial") : e; }
  if (del.length) try { await publishSigned(s, relays, { kind: DELETION, created_at: when, tags: [...del.map(x => ["a", `${APP_DATA}:${me}:${x}`]), ["k", String(APP_DATA)]], content: "" }); } catch {}
}
/** Lo que tiene la cuenta pk en la entrada d (con sus partes y restos), leído de relays: para la papelera antes de copiar encima. */
async function entryAt(relays, pk, d) {
  const q = ds => N.query(relays, [{ kinds: [APP_DATA], authors: [pk], "#d": ds }], 8000).then(l => l.filter(e => e.pubkey === pk && N.verify(e)));
  const got = await q([d, ...Array.from({ length: 300 }, (_, i) => `${d}/${i}`)]);
  const idx = got.filter(e => tag(e, "d") === d).sort((x, y) => y.created_at - x.created_at)[0], set = SET_ID.test(tag(idx || { tags: [] }, "set") || "") ? tag(idx, "set") : null;
  if (set) got.push(...await q(Array.from({ length: 300 }, (_, i) => `${d}/${set}/${i}`)));
  return group(got).find(x => x.d === d) || null;
}

/** Eventos de una entrada ("e:<d>") o lista ("l:<dirección>") de la cuenta activa. */
function eventsOf(key) {
  const sn = snap(); if (!sn) throw new TErr("offline");
  const ev = key.startsWith("v:") ? [actEv(key.slice(2))].filter(Boolean) : key.startsWith("e:") ? sn.entries.find(x => x.d === key.slice(2))?.events : [sn.lists.find(x => address(x) === key.slice(2))].filter(Boolean);
  if (!ev?.length) throw new TErr("unreadable");
  return ev;
}

// TAN-017 (CSP sin código en línea): una foto que no carga se quita (antes con un «onerror» en el HTML)
document.addEventListener("error", e => { if (e.target?.tagName === "IMG" && e.target.hasAttribute("data-rm")) e.target.remove(); }, true);

// ---------- Papelera (IndexedDB; solo en este navegador) ----------
const DB = {
  db: null,
  open() {
    return this.db ||= new Promise((ok, ko) => {
      // v2: «events» = copia de la actividad firmada de cada cuenta (tal cual; lo privado sigue cifrado), para «solo en caché»
      // v3 (TAN-014): «kv» = personas, «Te siguen» y versiones de la lista, que antes iban en localStorage (lo comparte con Usus)
      const r = indexedDB.open(P + "db", 3);
      r.onupgradeneeded = () => { const d = r.result; for (const [n, k] of [["trash", "id"], ["events", "id"], ["kv", "k"]]) if (!d.objectStoreNames.contains(n)) d.createObjectStore(n, { keyPath: k }); };
      r.onsuccess = () => ok(r.result); r.onerror = () => ko(r.error);
    });
  },
  async tx(mode, f, store = "trash") { const db = await this.open(); return new Promise((ok, ko) => { const t = db.transaction(store, mode), s = t.objectStore(store), r = f(s); t.oncomplete = () => ok(r?.result); t.onerror = () => ko(t.error); }); },
  evAll(pk) { return this.tx("readonly", s => s.getAll(), "events").then(l => (l || []).filter(x => x.pk === pk).map(x => x.ev)); },
  evPut(pk, evs) { return this.tx("readwrite", s => { let r; for (const ev of evs) r = s.put({ id: ev.id, pk, ev }); return r; }, "events"); },
  evDel(ids) { return this.tx("readwrite", s => { let r; for (const id of ids) r = s.delete(id); return r; }, "events"); },
  all() { return this.tx("readonly", s => s.getAll()).then(l => (l || []).sort((a, b) => b.at - a.at)); },
  put(item) { return this.tx("readwrite", s => s.put(item)); },
  del(id) { return this.tx("readwrite", s => s.delete(id)); },
  clear() { return this.tx("readwrite", s => s.clear()); },
  kvGet(k) { return this.tx("readonly", s => s.get(k), "kv").then(x => x?.v); },
  kvSet(k, v) { return this.tx("readwrite", s => s.put({ k, v }), "kv"); },
  kvDel(k) { return this.tx("readwrite", s => s.delete(k), "kv"); },
  evDelPk(pk) { return this.evAll(pk).then(l => this.evDel(l.map(e => e.id))); },
};
/** Lo de localStorage que pasa a IndexedDB (TAN-014): se mueve una vez y se borra de localStorage. */
async function kvLoad(k, d) {
  try {
    const old = LS.get(P + k, undefined);
    if (old !== undefined) { await DB.kvSet(k, old); LS.del(P + k); return old; }
    const v = await DB.kvGet(k); return v === undefined ? d : v;
  } catch { return LS.get(P + k, d); }
}
const kvSave = (k, v) => DB.kvSet(k, v).catch(() => {});
let trashCache = [];
const loadTrash = async () => { try { trashCache = await DB.all(); } catch { trashCache = []; } };
async function toTrash(pubkey, label, events, id) {
  // id fijo por operación: al repetirla tras volver de Amber no se duplica
  await DB.put({ id, pubkey, d: label, at: Date.now(), events }); await loadTrash();
}

// ---------- Operaciones (se pueden retomar al volver de Amber) ----------
const OPS = {
  async savemyapps({ apps }) { await saveMyApps(apps); toast(T("myapps_saved")); },
  async open({ d }) {
    const a = acc(), e = snap()?.entries.find(x => x.d === d); if (!e) throw new TErr("unreadable");
    await openEntry(a, e);
  },
  async openList({ addr }) {
    const a = acc(), e = snap()?.lists.find(x => address(x) === addr); if (!e) throw new TErr("unreadable");
    const items = parsePrivate(await decode(signerOf(a), a.pubkey, e.content));
    if (!items) throw new TErr("unreadable");
    st.listPriv[addr] = items;
  },
  async save({ d, text, manifest, at, tid }) {
    const a = acc(), sn = snap(), e = sn?.entries.find(x => x.d === d); if (!e) throw new TErr("unreadable");
    await toTrash(a.pubkey, d, e.events, tid);
    await writeEntry(a, sn.relays, d, text, manifest, e, at);
    st.opened[okey(a.pubkey, d)] = { text, manifest };
    toast(T("saved")); st.route.pop(); st.edit = null; refresh();
  },
  async saveList({ addr, pub, priv, at, tid }) {
    const a = acc(), sn = snap(), e = sn?.lists.find(x => address(x) === addr); if (!e) throw new TErr("unreadable");
    if (!onlyRemovesPublic(e, pub)) throw new TErr("public");
    await toTrash(a.pubkey, tag(e, "title") || tag(e, "d") || "kind " + e.kind, [e], tid);
    const s = signerOf(a);
    let content = "";
    if (priv.length) {
      const plain = JSON.stringify(priv);
      if (new TextEncoder().encode(plain).length > 65000) throw new TErr("big");
      content = await s.enc44(a.pubkey, plain);
      if (encoding(content) !== "nip44") throw new TErr("notenc");
    }
    const saved = await publishSigned(s, sn.relays, { kind: e.kind, created_at: Math.max(at, e.created_at + 1), tags: [...metaTags(e), ...pub], content });
    sn.lists = sn.lists.map(x => address(x) === addr ? saved : x);
    st.listPriv[addr] = priv; st.draft = null;
    toast(T("saved"));
  },
  async copy({ d, target, at }) {
    const a = acc(), e = snap()?.entries.find(x => x.d === d); if (!e) throw new TErr("unreadable");
    const t = st.accounts.find(x => x.pubkey === target); if (!canSign(t)) throw new TErr("read");
    const o = await openEntry(a, e);
    const relays = await relaysFor(target);
    // TAN-012: lo que ya hubiera en esa cuenta va antes a su papelera (y su fecha cuenta para escribir después)
    const old = await entryAt(relays, target, d).catch(() => null) || st.snaps[target]?.entries.find(x => x.d === d);
    if (old) await toTrash(target, d, [...old.events, ...old.leftovers], "c" + target.slice(0, 8) + d);
    await writeEntry(t, relays, d, o.text, o.manifest, old, at, !!e.set);
    delete st.snaps[target];
    toast(T("copied_to_account"));
  },
  /** Borra los restos de una entrada (partes que no son de su copia). */
  async delLeftovers({ d, at }) {
    const a = acc(), sn = snap(), e = sn?.entries.find(x => x.d === d); if (!e?.leftovers.length) return;
    const when = Math.max(at, ...e.leftovers.map(x => x.created_at + 1));
    await publishSigned(signerOf(a), sn.relays, { kind: DELETION, created_at: when, tags: [...e.leftovers.map(x => ["a", `${APP_DATA}:${a.pubkey}:${tag(x, "d")}`]), ["k", String(APP_DATA)]], content: "" });
    toast(TP("lo_done", e.leftovers.length)); await refresh();
  },
  async del({ d, at, tid }) {
    const a = acc(), sn = snap(), e = sn?.entries.find(x => x.d === d); if (!e) throw new TErr("unreadable");
    await toTrash(a.pubkey, d, e.events, tid);
    const tags = delTags([...e.events, ...e.leftovers]);
    await publishSigned(signerOf(a), sn.relays, { kind: DELETION, created_at: at, tags, content: "" });
    sn.entries = sn.entries.filter(x => x.d !== d); delete st.opened[okey(a.pubkey, d)];
    toast(T("deleted")); st.route.pop();
  },
  async krOpen({ d, pw }) {
    const a = acc(), sn = snap(), e = sn.entries.find(x => x.d === d), o = await openEntry(a, e);
    let key = KR.keys[a.pubkey];
    if (!key) {
      if (!pw) throw new TErr("wrongpass");
      const k = sn.entries.find(x => x.d === KR.KEYS_D); if (!k) throw new TErr("nokeys");
      let cfg; try { cfg = JSON.parse((await openEntry(a, k)).text).files?.[KR.FILE]; } catch {}
      if (!cfg) throw new TErr("nokeys");
      key = await krUnlock(cfg, pw);
    }
    let text; try { text = await krOpen(o.text, key); } catch { throw new TErr("wrongpass"); }
    KR.keys[a.pubkey] = key; st.unsealed[okey(a.pubkey, d)] = text;
  },
  async groupCopy({ relays, keys }) {
    const picks = keys.map(k => { try { return [k, eventsOf(k)]; } catch { return null; } }).filter(Boolean);
    const ok = picks.filter(([, ev]) => !noResend(ev));
    const jobs = relays.map(r => [r, ok.filter(([, ev]) => missingAtRelay(r, ev))]);
    const total = Math.max(1, jobs.reduce((a, [, l]) => a + l.length, 0)); let step = 0;
    const out = [];
    for (const [r, todo] of jobs) {
      let done = 0;
      for (const [, ev] of todo) {
        st.busy = T("busy_step", ++step, total); renderBusy();
        let good = true; for (const e of ev) if (await N.publish([r], e) === 0) { good = false; break; }
        if (good) { done++; markAt(r, ev, true); }
      }
      out.push({ relay: r, done, failed: todo.length - done, reason: done < todo.length ? N.rejections[r] : null, skipped: picks.length - ok.length });
    }
    await refresh();
    groupResult(false, out);
  },
  async groupDelete({ relays, keys, at, tid }) {
    const a = acc(), picks = keys.map(k => { try { return [k, eventsOf(k)]; } catch { return null; } }).filter(Boolean);
    for (const [k, ev] of orphansOf(relays, picks)) await toTrash(a.pubkey, labelOfKey(k, ev), ev, tid + k);
    const jobs = relays.map(r => [r, picks.filter(([, ev]) => hasAtRelay(r, ev) !== false)]);
    const total = Math.max(1, jobs.reduce((x, [, l]) => x + Math.ceil(l.length / 50), 0)); let step = 0;
    const sent = [];
    for (const [r, todo] of jobs) {
      let done = 0;
      for (let i = 0; i < todo.length; i += 50) {
        const chunk = todo.slice(i, i + 50), events = chunk.flatMap(([, ev]) => ev);
        st.busy = T("busy_step", ++step, total); renderBusy();
        const tags = delTags(events);
        try { const dv = await publishSigned(signerOf(a), [r], { kind: DELETION, created_at: at, tags, content: "" }); done += chunk.length; markAt(r, events, false); if (snap().relays.some(x => !relays.includes(x))) partialDel.add(dv.id); } catch {}
      }
      Stats.forget(a.pubkey, todo.flatMap(([, ev]) => ev.map(address)), r);
      sent.push([r, todo, done]);
    }
    forgetIfGone(picks.flatMap(([, ev]) => ev));
    await refresh();
    const after = snap();
    groupResult(true, sent.map(([r, todo, done]) => {
      const still = after?.reached.has(r) ? todo.filter(([, ev]) => hasAtRelay(r, ev) === true).length : 0;
      return { relay: r, done: done - Math.min(still, done), failed: todo.length - done, reason: done < todo.length ? N.rejections[r] : null, ignored: still };
    }));
  },
  async groupAccount({ keys, target, at }) {
    const a = acc(), t = st.accounts.find(x => x.pubkey === target); if (!canSign(t)) throw new TErr("read");
    const ds = keys.filter(k => k.startsWith("e:")).map(k => k.slice(2)), relays = await relaysFor(target); let n = 0, i = 0;
    for (const d of ds) {
      st.busy = T("busy_step", ++i, ds.length); renderBusy();
      const e = snap()?.entries.find(x => x.d === d); if (!e) continue;
      try {
        const o = await openEntry(a, e);
        const old = await entryAt(relays, target, d).catch(() => null) || st.snaps[target]?.entries.find(x => x.d === d);
        if (old) await toTrash(target, d, [...old.events, ...old.leftovers], "c" + target.slice(0, 8) + d);
        await writeEntry(t, relays, d, o.text, o.manifest, old, at, !!e.set); n++;
      } catch {}
    }
    delete st.snaps[target];
    if (ds.length && !n) throw new TErr("offline");
    toast(TP("g_acc_done", n)); st.sel = null;
  },
  async copyItems({ relay, keys }) {
    const todo = keys.map(k => { try { return eventsOf(k); } catch { return null; } }).filter(Boolean); let n = 0;
    for (const ev of todo) { if (noResend(ev)) continue; let ok = true; for (const e of ev) if (await N.publish([relay], e) === 0) { ok = false; break; } if (ok) { n++; markAt(relay, ev, true); } }
    if (todo.length && !n) throw new TErr("offline");
    toast(TP("ri_synced_here", n)); await refresh();
  },
  async copyRelay({ key, relay }) {
    const events = eventsOf(key);
    if (noResend(events)) throw new TErr("notenc");
    for (const e of events) if (await N.publish([relay], e) === 0) throw new TErr("offline");
    markAt(relay, events, true);
    toast(T("relay_copied_to", relay.replace(/^wss:\/\//, "")) + (snap().relays.includes(relay) ? "" : " " + T("relay_copied_hint")), 5000);
    refresh();
  },
  async delRelay({ key, relay, at, tid }) {
    const a = acc(), events = eventsOf(key);
    const label = key.startsWith("v:") ? labelOfKey(key, events) : key.startsWith("e:") ? key.slice(2) : (tag(events[0], "title") || tag(events[0], "d") || "kind " + events[0].kind);
    await toTrash(a.pubkey, label, events, tid);
    const dv = await publishSigned(signerOf(a), [relay], { kind: DELETION, created_at: at, tags: delTags(events), content: "" });
    if (snap().relays.some(r => r !== relay)) partialDel.add(dv.id);
    markAt(relay, events, false); forgetIfGone(events);
    Stats.forget(a.pubkey, events.map(address), relay);
    toast(T("relay_deleted", relay.replace(/^wss:\/\//, "")));
    refresh();
  },
  async sync({ key }) {
    const sn = snap(); if (!sn) throw new TErr("offline");
    const events = eventsOf(key);
    const targets = copiesOf(sn, events).filter(needsSync).map(c => c.relay);
    let okRelays = new Set(targets);
    for (const e of events) {
      if (noResend([e])) throw new TErr("notenc");
      const accepted = new Set();
      for (const r of targets) if (await N.publish([r], e) > 0) accepted.add(r);
      okRelays = new Set([...okRelays].filter(r => accepted.has(r)));
    }
    if (!okRelays.size) throw new TErr("offline");
    okRelays.forEach(r => markAt(r, events, true));
    toast(T("relays_synced", okRelays.size));
    refresh();
  },
  async restore({ id, at }) {
    const item = trashCache.find(x => x.id === id); if (!item) return;
    const a = st.accounts.find(x => x.pubkey === item.pubkey); if (!canSign(a)) throw new TErr("read");
    const s = signerOf(a), relays = await relaysFor(a.pubkey);
    let i = 0;
    if (item.events.every(e => !(e.kind === APP_DATA || LIST_KINDS[e.kind]))) {
      let n = 0; for (const e of item.events) { st.busy = T("busy_step", ++i, item.events.length); renderBusy(); if (await N.publish(relays, e) > 0) n++; }
      if (!n) throw new TErr("offline");
      try { await DB.evPut(a.pubkey, item.events); } catch {}
      await DB.del(id); await loadTrash(); if (st.snaps[a.pubkey]?.act) st.snaps[a.pubkey].act.done = false;
      toast(n < item.events.length ? T("restored_some", n, item.events.length) : T("restored"));
      if (a.pubkey === acc()?.pubkey) { await refresh(); loadActivity(a.pubkey, true); }
      return;
    }
    // TAN-012: siempre después de lo que hay ahora en esas direcciones (si no, los relés se quedarían con lo de ahora)
    const addrs = new Set(item.events.map(address)), curAt = Math.max(0, ...[...(st.snaps[a.pubkey]?.entries || []).flatMap(x => [...x.events, ...x.leftovers]), ...(st.snaps[a.pubkey]?.lists || [])].filter(e => addrs.has(address(e))).map(e => e.created_at + 1));
    for (const e of item.events) {
      st.busy = T("busy_step", ++i, item.events.length); render();
      if (encoding(e.content) === "plain") throw new TErr("notenc");
      await publishSigned(s, relays, { kind: e.kind, created_at: Math.max(at, curAt), tags: e.tags, content: e.content });
    }
    await DB.del(id); await loadTrash(); delete st.snaps[a.pubkey];
    toast(T("restored"));
    if (a.pubkey === acc()?.pubkey) refresh();
  },
};
Object.assign(OPS, {
  /** Restaurar tu lista de seguidos: si el archivo es tu lista más reciente se reenvía tal cual; si no, se firma una nueva
   *  (toda la versión, o solo añadir las que faltan). La lista actual va antes a la papelera. */
  async followRestore({ ev, mode, at, tid }) {
    const a = acc(), sn = snap(), cur0 = myFollows();
    let saved;
    if (mode !== "add" && (!cur0 || ev.id === cur0.id || ev.created_at > cur0.created_at)) {
      if (await N.publish(sn.relays, ev) === 0) throw new TErr("offline"); saved = ev;
    } else {
      const s = signerOf(a);
      const tags = mode === "add" ? [...(cur0?.tags || []), ...ev.tags.filter(t => t[0] === "p" && fvDiff(ev, cur0).missing.includes(String(t[1]).trim().toLowerCase()))] : ev.tags;
      if (cur0) await toTrash(a.pubkey, T("fv_trash_title"), [cur0], tid);
      saved = await publishSigned(s, sn.relays, { kind: 3, created_at: Math.max(at, (cur0?.created_at || 0) + 1), tags, content: mode === "add" ? (cur0?.content || "") : ev.content });
    }
    const act = sn.act;
    if (act) {
      if (cur0 && cur0.id !== saved.id) act.events.delete(cur0.id);
      act.events.set(saved.id, saved);
      act.folders.account = [saved, ...(act.folders.account || []).filter(e => e.kind !== 3)].sort((x, y) => y.created_at - x.created_at);
      for (const u of sn.relays) markAt(u, [saved], true);
    }
    toast(T(mode === "add" ? "fv_done_add" : "fv_done"));
  },
  /** «Es spam»: silencia esas cuentas en la lista de silenciados (10000, parte privada, conservando lo que tenga); denunciar (NIP-56) solo si se pide. */
  async spam({ pks, ids, mute, report, at, tid }) {
    const a = acc(), sn = snap(), s = signerOf(a);
    if (mute) {
      const old = sn.lists.find(e => e.kind === 10000);
      let priv = [];
      if (old?.content) { priv = parsePrivate(await decode(s, a.pubkey, old.content)); if (!priv) throw new TErr("unreadable"); }
      const have = new Set([...(old?.tags || []), ...priv].filter(t => t[0] === "p").map(t => t[1]));
      const add = pks.filter(x => !have.has(x)).map(x => ["p", x]);
      if (add.length) {
        if (old) await toTrash(a.pubkey, listTitle(old), [old], tid);
        const next = [...priv, ...add], plain = JSON.stringify(next);
        if (new TextEncoder().encode(plain).length > 65000) throw new TErr("big");
        const content = await s.enc44(a.pubkey, plain);
        if (encoding(content) !== "nip44") throw new TErr("notenc");
        const saved = await publishSigned(s, sn.relays, { kind: 10000, created_at: Math.max(at, (old?.created_at || 0) + 1), tags: old ? old.tags : [], content });
        sn.lists = old ? sn.lists.map(x => x === old ? saved : x) : [...sn.lists, saved];
        st.listPriv[address(saved)] = next;
      }
    }
    if (report) for (const x of pks) await publishSigned(s, sn.relays, { kind: 1984, created_at: at, tags: [["p", x, "spam"], ...ids.filter(i => i.pk === x).map(i => ["e", i.id, "spam"])], content: "" });
    toast(T(report ? (mute ? "spam_done_both" : "spam_done_report") : "spam_done_mute", pks.length));
  },
  /** Volver a subir desde un archivo: cada evento tal cual (ya firmado) a los relays elegidos. */
  async importEvents({ relays }) {
    const evs = st.imp?.events || []; let i = 0; const per = Object.fromEntries(relays.map(r => [r, 0]));
    for (const e of evs) { st.busy = T("busy_step", ++i, evs.length); renderBusy(); for (const r of relays) if (await N.publish([r], e) > 0) per[r]++; }
    st.imp = null;
    await refresh(); loadActivity(acc().pubkey, true);
    setTimeout(() => dialog(`<h3>${T("imp_result")}</h3><div class="gres">${relays.map(r => `<div class="${per[r] < evs.length ? "warn" : ""}">${per[r] < evs.length ? ic("warn") : "✓"} ${esc(T("imp_r", host(r), per[r], evs.length))}</div>`).join("")}</div><div class="acts"><button class="btn p" data-a="close">${T("g_done")}</button></div>`), 0);
  },
  /** Reenviar mis borrados: cada petición de borrado (kind 5), tal cual, a los relays de la cuenta que no la tienen. */
  async resend() {
    const sn = snap(), skip = partialDel.get(), dels = (sn.act?.folders.deletions || []).filter(e => !skip.has(e.id)), out = [];
    const relays = sn.relays.filter(r => sn.reached.has(r)); let step = 0;
    const total = Math.max(1, relays.reduce((x, r) => x + dels.filter(e => !holdersOf(sn, e).includes(r)).length, 0));
    for (const r of relays) {
      const todo = dels.filter(e => !holdersOf(sn, e).includes(r)); let done = 0;
      for (const e of todo) { st.busy = T("busy_step", ++step, total); renderBusy(); if (await N.publish([r], e) > 0) { done++; markAt(r, [e], true); } }
      out.push({ relay: r, done, failed: todo.length - done, reason: done < todo.length ? N.rejections[r] : null });
    }
    groupResult(false, out);
  },
});
function importSheet() {
  const m = st.imp, sn = snap(), relays = [...new Set([...sn.relays, ...appRelays()])], byK = {};
  for (const e of m.events) byK[folderOf(e)] = (byK[folderOf(e)] || 0) + 1;
  sheet(`<div class="pk"><div class="pk-body" style="padding-top:14px"><h3 style="margin:0">${T("tl_import")}</h3>
    <p class="small">${TP("imp_found", m.events.length)}${m.other ? " · " + TP("imp_other", m.other) : ""}${m.bad ? " · " + TP("imp_bad", m.bad) : ""}</p>
    <div class="chips">${Object.entries(byK).map(([k, n]) => `<span class="badge">${esc(T("act_f_" + k))} · ${n}</span>`).join("")}</div>
    <div class="sec">${T("imp_where")}</div><div class="grows">${relays.map(r => `<button class="grow${m.chosen.has(r) ? " on" : ""}" data-a="imprel" data-x="${esc(r)}">${cbx(m.chosen.has(r) ? "on" : "")}<span class="t"><div class="n mono">${esc(host(r))}</div></span>${starsHtml(ratingOf(signalsOf(r))?.stars)}</button>`).join("")}</div>
    <p class="small muted">${T("imp_note")}</p></div>
    <div class="pk-bar"><button class="btn block p" data-a="impgo" ${m.chosen.size ? "" : "disabled"}>${T("imp_go", m.events.length, TP("g_relays", m.chosen.size))}</button></div></div>`);
  $(".sheet").classList.add("tall");
}
/** Peticiones de borrado que se mandaron a propósito solo a algunos relays («Borrar de aquí»): «Reenviar mis borrados» no las extiende. */
const partialDel = { get: () => new Set(LS.get(P + "partialdel", [])), add(id) { const s = this.get(); s.add(id); LS.set(P + "partialdel", [...s].slice(-2000)); } };
/** Lo borrado con Tansu que ya no queda en ningún relay sale de la actividad y de la copia local (la papelera lo guarda). */
function forgetIfGone(events) {
  const sn = snap(), act = sn?.act; if (!act) return;
  const gone = events.filter(e => act.events.has(e.id) && !isRepl(e.kind) && !holdersOf(sn, e).length);
  if (!gone.length) return;
  for (const e of gone) { act.events.delete(e.id); act.cacheOnly.delete(e.id); const f = act.folders[folderOf(e)]; if (f) act.folders[folderOf(e)] = f.filter(x => x.id !== e.id); }
  DB.evDel(gone.map(e => e.id)).catch(() => {});
  sn._risk = null;
}
async function run(name, args = {}) {
  st.busy = T("busy_signer"); render();
  try {
    await OPS[name]({ at: now(), tid: Math.random().toString(36).slice(2), ...args });
    return true;
  } catch (e) {
    toast(errText(e), 4500);
    return false;
  } finally {
    st.busy = null; render();
  }
}

// ---------- Cuentas ----------
function addAccount(a) {
  const old = st.accounts.find(x => x.pubkey === a.pubkey);
  st.accounts = [...st.accounts.filter(x => x.pubkey !== a.pubkey), { ...a, label: a.label ?? old?.label }];
  st.active = a.pubkey; saveAccounts(); st.route = [{ v: "home" }]; st.sheet = null;
  closeLayer(); loadProfiles(); refresh();
}
function setActive(pk) {
  st.sel = null; if (pk === st.active) return; st.active = pk; saveAccounts(); st.route = [{ v: "home" }]; st.q = ""; render(); if (!st.snaps[pk]) refresh(); else refresh(); }
function removeAccount(pk) {
  // TAN-014: se borra lo suyo de este navegador (perfil, «Te siguen», versiones de su lista, avisos, estadísticas y su
  // actividad guardada); la papelera se queda, como dice el texto
  delete st.profiles[pk]; LS.set(P + "profiles", st.profiles);
  ["leak." + pk, "sus." + pk, "fol:" + pk, "fver:" + pk].forEach(k => LS.del(P + k));
  DB.kvDel("fol:" + pk).catch(() => {}); DB.kvDel("fver:" + pk).catch(() => {}); DB.evDelPk(pk).catch(() => {});
  delete fol[pk]; delete fverCache[pk]; folRead.delete(pk);
  const rs = Stats.get(); delete rs.had[pk]; for (const r in rs.lost) for (const a in rs.lost[r]) if (a.includes(":" + pk + ":")) delete rs.lost[r][a]; Stats.save();
  N.forget(pk); st.accounts = st.accounts.filter(a => a.pubkey !== pk);
  delete st.snaps[pk]; Object.keys(st.opened).forEach(k => k.startsWith(pk + "|") && delete st.opened[k]);
  if (st.active === pk) st.active = st.accounts[0]?.pubkey || null;
  saveAccounts(); st.route = st.accounts.length ? st.route : [{ v: "home" }]; render(); if (st.active) refresh();
}
/** Amber en la web: Tansu crea un enlace nostrconnect:// que abre Amber; Amber responde por relays (NIP-46). */
let ncAbort = null;
async function loginAmber() {
  dialog(`<h3>${T("login_amber")}</h3><div class="busy"><div class="spin"></div><div>${T("nc_waiting")}</div></div>
    <div class="acts"><button class="btn" data-a="nccancel">${T("cancel")}</button><a id="nc-open" class="btn p" href="#">${T("nc_open")}</a></div>`);
  const ctl = ncAbort = new AbortController();
  try {
    const r = await N.nostrConnect(u => { const l = $("#nc-open"); if (l) l.href = u; try { location.href = u; } catch {} }, onAuth, ctl.signal);
    if (ctl.signal.aborted) return;
    addAccount({ pubkey: r.pubkey, method: "amber", bp: r.bp, sk: r.sk });
  } catch {
    if (!ctl.signal.aborted) { closeLayer(); toast(T("bunker_failed"), 4500); }
  }
}
async function loginNip07() {
  if (!window.nostr) return toast(T("nip07_missing"), 4500);
  try { const pk = await N.nip07Pubkey(); if (!/^[0-9a-f]{64}$/.test(pk)) throw 0; addAccount({ pubkey: pk, method: "nip07" }); }
  catch { toast(T("err_signer")); }
}
async function loginBunker() {
  const input = $("#bunker-in")?.value.trim(); if (!input) return;
  const err = $("#bunker-err"), btn = $("#bunker-go");
  btn.disabled = true; err.textContent = T("bunker_connecting");
  try {
    const r = await Promise.race([N.bunkerConnect(input, onAuth), new Promise((_, ko) => setTimeout(() => ko(new Error("timeout")), 120000))]);
    addAccount({ pubkey: r.pubkey, method: "bunker", bp: r.bp, sk: r.sk });
  } catch (e) {
    err.textContent = e?.message === "bunker" ? T("bunker_bad_uri") : T("bunker_failed"); btn.disabled = false;
  }
}
function loginNpub() {
  const pk = N.toHex($("#npub-in")?.value);
  if (!pk) { $("#npub-err").textContent = T("npub_invalid"); return; }
  addAccount({ pubkey: pk, method: "read" });
}

// ---------- Tema ----------
function applyTheme() {
  const s = st.settings, dark = s.theme === "dark" || (s.theme === "system" && matchMedia("(prefers-color-scheme: dark)").matches);
  const r = document.documentElement, c = ACCENTS[s.accent] || ACCENTS.indigo;
  r.dataset.theme = dark ? "dark" : "light";
  r.style.setProperty("--accent", dark ? c[2] : c[0]);
  r.style.setProperty("--accent-soft", dark ? c[3] : c[1]);
  r.style.setProperty("--on-accent", dark ? "#0E0F14" : "#fff");
  document.querySelector('meta[name=theme-color]').content = dark ? "#121318" : "#F7F7F4";
  r.lang = lang;
}
const saveSettings = () => { LS.set(P + "settings", st.settings); applyTheme(); render(); };


// ---------- Vista «Visual» del JSON (mismas reglas que JsonView.kt en Android) ----------
// Genérica: fichas clave → valor, árboles de carpetas, tablas, etiquetas, fechas legibles y sí/no. Solo para leer.
const JV = {
  isObj: v => v && typeof v === "object" && !Array.isArray(v),
  isPrim: v => v === null || typeof v !== "object",
  human: k => { const s = String(k).replace(/_/g, " ").replace(/([a-z])([A-Z])/g, "$1 $2").toLowerCase(); return s.charAt(0).toUpperCase() + s.slice(1); },
  DATE_KEY: /(^|_)(t|ts|at|date|time|created|updated|exported|last|since|until)($|_|[A-Z])|At$|Date$|Time$|^last|^created|^updated/i,
  date(v, key) {
    if (typeof v === "string" && /^\d{4}-\d{2}-\d{2}([T ]\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:?\d{2})?)?$/.test(v)) { const d = new Date(v.length === 10 ? v + "T00:00:00Z" : v); return isNaN(d) ? null : d; }
    if (typeof v === "number" && JV.DATE_KEY.test(String(key || ""))) {
      if (v >= 1e12 && v < 1e13) return new Date(v);
      if (v >= 1e9 && v < 1e10) return new Date(v * 1000);
    }
    return null;
  },
  title: o => o.name ?? o.title ?? o.label ?? o.d ?? null,
  kids: o => ["children", "items", "folders", "entries", "files"].find(k => Array.isArray(o[k])),
  isTree: a => a.length > 0 && a.every(o => JV.isObj(o) && JV.title(o) != null) && a.some(o => JV.kids(o)),
  isChips: a => a.length <= 40 && a.every(v => typeof v === "string" && v.length <= 40),
  isTable: a => a.length > 0 && a.every(o => JV.isObj(o) && Object.values(o).every(v => JV.isPrim(v) || (Array.isArray(v) && v.every(JV.isPrim)))),
  isFlat: v => JV.isPrim(v) || (Array.isArray(v) && v.length <= 12 && JV.isChips(v)),
};
let jvId = 0;
function jvPrim(v, key, cell) {
  if (v === null || v === undefined) return `<span class="muted">—</span>`;
  if (typeof v === "boolean") return cell ? `<b class="${v ? "ok" : "danger"}">${v ? "✓" : "✗"}</b>` : `<span class="jchip ${v ? "yes" : "no"}">${v ? "✓ " + T("value_yes") : "✗ " + T("value_no")}</span>`;
  const d = JV.date(v, key);
  if (d) return cell ? esc(new Intl.DateTimeFormat(lang, { dateStyle: "medium" }).format(d))
    : `<span>${esc(new Intl.DateTimeFormat(lang, { dateStyle: "medium", timeStyle: typeof v === "string" && v.length === 10 ? undefined : "short" }).format(d))}<small class="mono muted" style="display:block;font-size:11px">${esc(v)}</small></span>`;
  if (typeof v === "number") return `<span class="mono">${esc(v.toLocaleString(lang))}</span>`;
  if (v === "") return `<span class="muted">${T("value_empty_text")}</span>`;
  if (/^https?:\/\/\S+$/.test(v)) return `<a href="${esc(v)}" target="_blank" rel="noopener noreferrer">${esc(v)}</a>`;
  if (/^wss?:\/\/\S+$/.test(v)) return `<span class="mono">${esc(v)}</span>`;
  return esc(v);
}
const jvChips = a => a.length ? a.map(v => `<span class="jchip">${esc(v)}</span>`).join("") : `<span class="muted small">${T("value_empty_list")}</span>`;
function jvSection(title, v, open) {
  const cnt = Array.isArray(v) ? v.length : JV.isObj(v) ? TP("fields", Object.keys(v).length) : "";
  return `<details class="jsec" ${open ? "open" : ""}><summary><span class="jchev">›</span>${esc(title)}<span class="jcnt">${esc(cnt)}</span></summary><div class="jbody">${jvNode(v)}</div></details>`;
}
function jvTree(a) {
  return `<ul class="jtree">${a.map(o => {
    const ck = JV.kids(o), kids = ck ? o[ck] : null, t = JV.title(o);
    const meta = Object.entries(o).filter(([k, v]) => k !== ck && JV.isPrim(v) && v !== null && v !== t).map(([k, v]) => JV.human(k) + ": " + v).join(" · ");
    const head = `<div class="jnode"><span class="jic ${kids ? "f" : ""}">${kids ? ic("folder") : ic("file")}</span><span class="t"><div class="n">${esc(t ?? "")}</div>${meta ? `<div class="m">${esc(meta)}</div>` : ""}</span>${kids ? `<span class="jcnt">${kids.length}</span>` : ""}</div>`;
    if (!kids) return `<li>${head}</li>`;
    const inner = !kids.length ? `<div class="muted small" style="padding-left:36px">${T("value_empty_list")}</div>`
      : kids.every(k => JV.isObj(k) && JV.title(k) != null) ? jvTree(kids) : `<div style="padding-left:36px">${jvNode(kids)}</div>`;
    return `<li>${head}${inner}</li>`;
  }).join("")}</ul>`;
}
function jvTable(a) {
  const cols = []; for (const o of a) for (const k of Object.keys(o)) if (!cols.includes(k)) cols.push(k);
  const id = "jt" + (++jvId), LIM = 15;
  const cell = (o, k) => { const v = o[k]; if (v === undefined) return ""; return Array.isArray(v) ? esc(v.join(", ")) : jvPrim(v, k, true); };
  return `<div class="jtw"><table class="jtab"><thead><tr>${cols.map(k => `<th title="${esc(k)}">${esc(JV.human(k))}</th>`).join("")}</tr></thead><tbody>${a.map((o, i) => `<tr ${i >= LIM ? `class="${id}" hidden` : ""}>${cols.map(k => `<td>${cell(o, k)}</td>`).join("")}</tr>`).join("")}</tbody></table>${a.length > LIM ? `<button class="jmore" data-a="jvrows" data-x="${id}">${T("view_rows", a.length)}</button>` : ""}</div>`;
}
function jvNode(v) {
  if (JV.isPrim(v)) return jvPrim(v);
  if (Array.isArray(v)) {
    if (!v.length) return `<span class="muted small">${T("value_empty_list")}</span>`;
    if (JV.isChips(v)) return jvChips(v);
    if (v.every(JV.isPrim)) return `<ol class="jol">${v.map(x => `<li>${jvPrim(x)}</li>`).join("")}</ol>`;
    if (JV.isTree(v)) return jvTree(v);
    if (JV.isTable(v)) return jvTable(v);
    return v.map((x, i) => jvSection((JV.isObj(x) && JV.title(x)) || `#${i + 1}`, x, false)).join("");
  }
  const ent = Object.entries(v);
  if (!ent.length) return `<span class="muted small">${T("value_empty_text")}</span>`;
  const flat = ent.filter(([, x]) => JV.isFlat(x)), nested = ent.filter(([, x]) => !JV.isFlat(x));
  let h = flat.length ? `<dl class="jkv">${flat.map(([k, x]) => `<div><dt title="${esc(k)}">${esc(JV.human(k))}</dt><dd>${Array.isArray(x) ? jvChips(x) : jvPrim(x, k)}</dd></div>`).join("")}</dl>` : "";
  for (const [k, x] of nested) h += jvSection(JV.human(k), x, nested.length <= 3);
  return h;
}

// ---------- Vistas ----------
const LOGO = `<img class="logo" src="icon.svg" alt="">`;
const cur = () => st.route[st.route.length - 1];
function go(r) { st.route.push(r); const n = st.route.length; hist(() => history.pushState({ n }, "")); render(); scrollTo(0, 0); }
function back() { if (st.route.length > 1) history.back(); }
addEventListener("popstate", () => {
  if (layerBack) { layerBack = false; const q = layerQ; layerQ = []; q.forEach(f => f()); return; }
  // TAN-013: «atrás» con un diálogo abierto solo lo cierra
  if ($("#layer").innerHTML) { st.pk = null; st.grp = null; st.imp = null; pendingOk = null; clearLayer(); return; }
  if (st.route.length > 1) {
    // TAN-013: con cambios sin guardar, se pregunta antes de salir
    if (dirty()) { history.pushState({ n: st.route.length }, ""); askDiscard(() => hist(() => history.back())); return; }
    st.route.pop(); st.draft = null; st.edit = null; render();
  }
});

let renderedKey = "";
function render() {
  // TAN-013: mientras escribes en «Editar», lo que llega de fondo no vuelve a dibujar la pantalla (se hace al salir del texto)
  const key = st.route.length + ":" + (cur()?.v || "") + ":" + st.active;
  if (document.activeElement?.id === "edit-ta" && key === renderedKey) { st.rpend = true; return; }
  st.rpend = false; renderedKey = key;
  applyTheme();
  const app = $("#app");
  if (!st.accounts.length) { app.innerHTML = welcome(); renderBusy(); return; }
  const r = cur(), sn = snap();
  // TAN-016: en escritorio (ventana ancha), dos columnas: a la izquierda la pantalla de la que vienes (la lista) y a la
  // derecha la que has abierto (la ficha). Se dibuja cada una como si fuera la actual.
  const split = splitOn();
  const pane = rr => { let h = topBar(rr);
    if (rr.v === "settings") h += settings(rr.sec);
    else if (!sn && st.failed) h += `<div class="center"><p class="muted">${T("load_failed")}</p><button class="btn" data-a="refresh">${T("retry")}</button></div>`;
    else if (!sn) h += `<div class="center"><div class="spin" style="margin:30px auto 12px"></div><p class="muted">${T("loading")}</p></div>`;
    else if (rr.v === "trash") h += trashView();
    else h += ({ home, folder, lists, item, edit, list, relays: relaysTab, risk, search: searchView, activity, act: actFolder, ev: evItem, people: peopleView, person: personView, pact: pactView, fversions: fversionsView, fversion: fversionView, zapsin: zapsInView, tools, leak: leakView, sus: susView, myapps: myAppsView, notmine: notMineView }[rr.v] || home)(sn, rr);
    return h; };
  let h;
  if (split) {
    const all = st.route; let left;
    try { st.route = all.slice(0, -1); left = pane(cur()); } finally { st.route = all; }
    h = `<div class="split"><section class="pane plist" aria-label="${esc(title(all[all.length - 2]) || T("tab_" + (all[0].v === "home" ? "data" : all[0].v)))}">${left}</section><section class="pane pdetail">${pane(r)}</section></div>`;
  } else h = pane(r);
  document.body.classList.toggle("wide", split);
  // La actividad se lee al entrar en Actividad, Relés o Herramientas (o en lo que cuelga de ellas)
  if (sn && !sn.act && ["activity", "relays", "tools"].includes(st.route[0].v)) setTimeout(() => loadActivity(sn.pubkey), 0);
  // Lo descifrado para buscar se olvida al salir de la búsqueda (TAN-004)
  if (r.v !== "search" && st.sa) { st.sa.cancel = true; st.sa = null; st.scache = {}; }
  if (sn && selOn() && SEL_VIEWS.includes(r.v)) h += groupBar(sn);
  else if (sn) h += navBar(sn);
  const focus = document.activeElement?.id, pos = document.activeElement?.selectionStart;
  app.innerHTML = h;
  // TAN-016: en dos columnas, la fila abierta a la derecha queda marcada a la izquierda
  if (split) { const want = JSON.stringify(r); app.querySelectorAll(".plist [data-a=go]").forEach(b => { try { if (JSON.stringify(JSON.parse(b.dataset.x)) === want) { b.classList.add("cur"); b.setAttribute("aria-current", "true"); } } catch {} }); }
  if (focus) { const el = document.getElementById(focus); if (el) { el.focus(); try { el.setSelectionRange(pos, pos); } catch {} } }
  renderBusy();
}
const SPLIT_MIN = 1000;
const splitOn = () => innerWidth >= SPLIT_MIN && st.route.length >= 2 && !selOn() && !!snap();
addEventListener("resize", () => { const w = innerWidth >= SPLIT_MIN; if (w !== splitW) { splitW = w; render(); } });
let splitW = innerWidth >= SPLIT_MIN;
function renderBusy() {
  let b = document.getElementById("busy");
  if (!st.busy) { b?.remove(); return; }
  if (!b) { b = document.createElement("div"); b.id = "busy"; b.className = "shade mid"; document.body.appendChild(b); }
  b.innerHTML = `<div class="dialog"><div class="busy"><div class="spin"></div><div>${esc(st.busy)}</div></div></div>`;
}
const SEL_VIEWS = ["home", "folder", "lists", "risk", "act"];
// Abajo, siempre: Datos · Actividad · Relés · Herramientas (punto si hay algo en riesgo)
const TABS = [["home", ic("folder"), "tab_data"], ["activity", ic("pulse"), "tab_activity"], ["relays", ic("relay"), "tab_relays"], ["tools", ic("wrench"), "tab_tools"]];
function navBar(sn) {
  // TAN-016: en Ajustes no se marca ninguna pestaña
  const at = st.route.some(x => x.v === "settings") ? "" : st.route[0].v, dot = riskOf(sn).length > 0 || susNotices(sn).length > 0;
  return `<nav class="bnav">${TABS.map(([v, i, l]) => `<button class="${at === v ? "on" : ""}" data-a="tab" data-x="${v}"><i>${i}${v === "tools" && dot ? '<b class="dot" aria-label="⚠"></b>' : ""}</i>${T(l)}</button>`).join("")}</nav>`;
}
function folderKeys(r) {
  const sn = snap(); if (!sn) return null;
  if (r.v === "risk") return riskOf(sn).map(x => x.key);
  if (r.v === "act") return actList(sn, r).map(e => "v:" + e.id);
  return r.v === "folder" ? sn.entries.filter(e => e.app === r.app).map(e => "e:" + e.d) : r.v === "lists" ? sn.lists.map(e => "l:" + address(e)) : null;
}
function topBar(r) {
  if (selOn() && SEL_VIEWS.includes(r.v)) {
    const keys = folderKeys(r), all = keys?.length && keys.every(k => st.sel.has(k));
    return `<div class="top selbar">${r.v !== "home" ? `<button class="icon-btn" data-a="back" aria-label="${T("back")}">${ic("back")}</button>` : ""}<button class="icon-btn" data-a="selexit" aria-label="${T("sel_exit")}">${ic("x")}</button><h1>${TP("sel_count", st.sel.size)}</h1>${keys?.length ? `<button class="btn t" data-a="togkeys" data-x='${J(keys)}'>${T(all ? "sel_none" : "sel_all")}</button>` : ""}</div>`;
  }
  const a = acc(), root = st.route.length === 1;
  // Arriba, siempre: la cuenta (tocar para cambiar), buscar en todo y ⋮ (ajustes). Dentro: volver y el título.
  if (root) {
    const extra = r.v === "relays" ? `<button class="icon-btn" data-a="addrelaydlg" aria-label="${T("ri_add_relay")}">${ic("plus")}</button>` : r.v === "tools" ? "" : `<button class="icon-btn" data-a="go" data-x='{"v":"search"}' aria-label="${T("sa_title")}">${ic("search")}</button>`;
    const selb = SEL_VIEWS.includes(r.v) && snap() && r.v === "home" ? `<button class="icon-btn" data-a="selstart" aria-label="${T("sel_start")}" title="${T("sel_start")}">${ic("checks")}</button>` : "";
    return `<div class="top"><button class="chip acc" data-a="accounts">${avatar(a)}<span>${esc(nameOf(a))}</span>${ic("chevdown", "sm")}</button><span class="sp"></span>${selb}${extra}<button class="icon-btn" data-a="moremenu" aria-label="${T("settings")}">${ic("more")}</button></div>`;
  }
  const findb = r.v === "act" || r.v === "people" ? `<button class="icon-btn" data-a="actsearch" aria-label="${T("act_q")}">${ic("search")}</button>` : "";
  const selb = SEL_VIEWS.includes(r.v) && snap() ? `<button class="icon-btn" data-a="selstart" aria-label="${T("sel_start")}" title="${T("sel_start")}">${ic("checks")}</button>` : "";
  const menub = r.v === "people" ? `<button class="icon-btn" data-a="pmenu" aria-label="${T("pp_menu_more")}">${ic("more")}</button>` : "";
  return `<div class="top"><button class="icon-btn" data-a="back" aria-label="${T("back")}">${ic("back")}</button><h1>${esc(title(r))}</h1>${findb}${selb}${menub}</div>`;
}
function title(r) {
  const sn = snap();
  if (r.v === "folder") return appName(r.app);
  if (r.v === "lists") return T("folder_lists");
  if (r.v === "item") return sn?.entries.find(e => e.d === r.d)?.name || r.d;
  if (r.v === "edit") return T("edit");
  if (r.v === "relays") return T("tab_relays");
  if (r.v === "activity") return T("tab_activity");
  if (r.v === "tools") return T("tab_tools");
  if (r.v === "act") return T("act_f_" + r.k);
  if (r.v === "fversions") return T("fv_title");
  if (r.v === "zapsin") return T("zi_title");
  if (r.v === "fversion") return r.id === "file" ? T("fv_file") : T("fv_title");
  if (r.v === "people") { const n = peopleOf(r.k).length; return T(r.k === "follows" ? "pp_follows" : "pp_followers") + " · " + (r.k === "followers" ? "≈ " : "") + n.toLocaleString(lang); }
  if (r.v === "person") return personName(r.pk);
  if (r.v === "pact") return T("pp_with_you");
  if (r.v === "ev") { const e = actEv(r.id); return e ? T("act_f_" + folderOf(e)) : ""; }
  if (r.v === "trash") return T("trash");
  if (r.v === "leak") return T("leak_title");
  if (r.v === "sus") return T("sus_title");
  if (r.v === "myapps") return T("myapps_title");
  if (r.v === "notmine") return T("sus_notmine");
  if (r.v === "risk") return T("risk_title");
  if (r.v === "search") return T("sa_title");
  if (r.v === "list") { const e = sn?.lists.find(x => address(x) === r.addr); return e ? listTitle(e) : ""; }
  if (r.v === "settings") return r.sec ? T(SET_NAME[r.sec] || "settings") : T("settings");
  return "Tansu";
}
const J = o => esc(JSON.stringify(o));
function encBadge(enc) {
  if (enc === "nip44") return `<span class="badge lock">NIP-44</span>`;
  if (enc === "nip04") return `<span class="badge lock">NIP-04</span>`;
  if (enc === "plain") return `<span class="badge plain">${T("badge_plain")}</span>`;
  return `<span class="badge">${T("badge_empty")}</span>`;
}
// Selección de varios datos: claves "e:<d>" y "l:<dirección>" (como eventsOf). st.sel = Set o null.
const selOn = () => !!st.sel;
const cbx = (cls) => `<span class="cb ${cls}" aria-hidden="true">${cls === "on" ? "✓" : cls === "mid" ? "–" : ""}</span>`;
const folderRow = (name, meta, r, icon = ic("folder"), keys = []) => {
  const on = st.sel ? keys.filter(k => st.sel.has(k)).length : 0, cls = on === 0 ? "" : on === keys.length ? "on" : "mid";
  if (selOn()) return `<div class="row${on ? " sel" : ""}"><button class="rowmain" data-a="togkeys" data-x='${J(keys)}' ${keys.length ? "" : "disabled"}>${cbx(cls)}<span class="ico f">${icon}</span><span class="t"><div class="n">${esc(name)}</div><div class="m">${esc(meta)}${on ? ` · <b class="acc-t">${T("pk_chosen", on)}</b>` : ""}</div></span></button><button class="chev" data-a="go" data-x='${J(r)}' aria-label="${esc(name)}">›</button></div>`;
  return `<button class="row" data-a="go" data-x='${J(r)}' data-keys='${J(keys)}'><span class="ico f">${icon}</span><span class="t"><div class="n">${esc(name)}</div><div class="m">${esc(meta)}</div></span><span class="chev">›</span></button>`;
};
const selAttrs = (k, go) => selOn() ? `data-a="togkeys" data-x='${J([k])}' class="row${st.sel.has(k) ? " sel" : ""}"` : `data-a="go" data-x='${J(go)}' data-keys='${J([k])}' class="row"`;
const entryRow = (e, full) =>
  `<button ${selAttrs("e:" + e.d, { v: "item", d: e.d })}>${selOn() ? cbx(st.sel.has("e:" + e.d) ? "on" : "") : ""}<span class="ico">${e.enc === "nip44" || e.enc === "nip04" ? ic("lock") : ic("file")}</span><span class="t"><div class="n">${esc(full ? e.d : e.name)}</div><div class="m">${esc(ago(e.updated) + " · " + size(e.bytes) + (e.parts.length ? " · " + TP("parts", e.parts.length) : ""))}</div></span>${snap() ? relaysBadge(snap(), e.events) : ""}${encBadge(e.enc)}</button>`;
const listRow = e =>
  `<button ${selAttrs("l:" + address(e), { v: "list", addr: address(e) })}>${selOn() ? cbx(st.sel.has("l:" + address(e)) ? "on" : "") : ""}<span class="ico">${ic("list")}</span><span class="t"><div class="n">${esc(listTitle(e))}</div><div class="m">${esc(`kind ${e.kind} · ${TP("public_items", publicItems(e).length)} · ${ago(e.created_at)}`)}</div></span>${e.content ? encBadge(encoding(e.content)) : ""}</button>`;

function home(sn) {
  let h = st.loading ? `<div class="small muted" style="padding:4px 10px">${T("loading")}</div>` : "";
  const groups = {};
  for (const e of sn.entries) (groups[e.app] ||= []).push(e);
  h += `<div class="sec">${T("drawer_apps")}</div>`;
  if (!sn.entries.length) h += `<p class="muted" style="padding:0 10px">${T("apps_empty")}</p>`;
  for (const [app, l] of Object.entries(groups)) h += folderRow(appName(app), TP("items", l.length) + " · " + ago(Math.max(...l.map(x => x.updated))), { v: "folder", app }, ic("folder"), l.map(x => "e:" + x.d));
  h += `<div class="sec">${T("drawer_lists")}</div>` + folderRow(T("folder_lists"), TP("items", sn.lists.length), { v: "lists" }, ic("list"), sn.lists.map(x => "l:" + address(x)));
  if (selOn()) h += `<p class="small muted" style="padding:8px 10px">${T("sel_hint_home")}</p>`;
  h += `<p class="small muted" style="padding:14px 10px">${T("privacy_short")} · <button class="btn t small" data-a="refresh">${ic("refresh")} ${T("refresh_now")}</button></p>`;
  return h;
}
const folder = (sn, r) => { const l = sn.entries.filter(e => e.app === r.app); return l.length ? l.map(e => entryRow(e)).join("") : `<p class="muted">${T("folder_empty")}</p>`; };
const lists = sn => `<p class="small muted" style="padding:0 10px">${T("lists_note")}</p>` + (sn.lists.length ? sn.lists.map(listRow).join("") : `<p class="muted">${T("lists_empty")}</p>`);
const PREVIEW = 20000;
function item(sn, r) {
  const a = acc(), e = sn.entries.find(x => x.d === r.d);
  if (!e) return `<p class="muted">${T("item_gone")}</p>`;
  const o = st.opened[okey(a.pubkey, e.d)];
  const plain = (e.enc === "plain" || e.enc === "empty") && !e.parts.length ? e.main.content : null;
  const sealed = !!(o && krSealed(o.text)), unsealed = st.unsealed[okey(a.pubkey, e.d)];
  const text = sealed ? unsealed ?? null : o?.text ?? plain;
  if (sealed && unsealed == null && KR.keys[a.pubkey] && !st.krTry?.[e.d]) { (st.krTry ||= {})[e.d] = 1; setTimeout(() => run("krOpen", { d: e.d }), 0); }
  // La misma ficha para todo (TAN-006): Contenido · Relés
  const tabs = FTABS(r, [["content", T("f_content")], ["relays", relTabLabel(sn, e.events)]]);
  if (r.tab === "relays") return tabs + relaysGroup(sn, e.events, "e:" + e.d);
  let h = tabs + `<div class="badges">${encBadge(e.enc)}${sealed ? `<span class="badge lock">${ic("lock")} ${T("kr_protected")}</span>` : ""}<span class="badge">${esc(appName(e.app))}</span>${e.parts.length ? `<span class="badge">${TP("parts", e.parts.length)}</span>` : ""}<span class="badge">${size(e.bytes)}</span></div>`;
  h += `<div class="group"><dl class="info"><dt>d</dt><dd class="mono">${esc(e.d)}</dd><dt>kind</dt><dd>30078 · NIP-78</dd><dt>${T("info_updated")}</dt><dd>${fullDate(e.updated)}</dd>`;
  if (o?.manifest) for (const k of ["app", "profile", "v"]) if (o.manifest[k] != null && typeof o.manifest[k] !== "object") h += `<dt>${k}</dt><dd>${esc(o.manifest[k])}</dd>`;
  h += `</dl></div>`;
  // TAN-012: partes que no son de esta copia (de una anterior o cortada a medias): se pueden borrar
  if (e.leftovers.length) h += `<div class="group leftovers"><b>${T("lo_title")}</b><div class="small muted">${TP("lo_body", e.leftovers.length)}</div>${canSign(a) ? `<div class="acts"><button class="btn t d" data-a="lodel" data-x="${esc(e.d)}">${T("lo_delete")}</button></div>` : ""}</div>`;
  if (e.enc === "plain") h += `<p class="small danger">${T("plain_warning")}</p>`;
  let json; try { json = text != null ? JSON.parse(text) : undefined; } catch { json = undefined; }
  const visual = json !== undefined && LS.get(P + "view", "visual") === "visual";
  const seg = json === undefined ? "" : `<div class="seg mini">${["visual", "code"].map(m => `<button class="${(m === "visual") === visual ? "on" : ""}" data-a="view" data-x="${m}">${T(m === "visual" ? "view_visual" : "view_code")}</button>`).join("")}</div>`;
  h += `<div class="group np"><div class="hd">${T("content")}<span class="sp"></span>${seg || (text != null ? `<span class="small muted">${size(new TextEncoder().encode(text).length)}</span>` : "")}</div>`;
  if (visual) h += `<div class="jv">${jvNode(json)}</div>`;
  else if (text != null) {
    const p = pretty(text), cut = !r.all && p.length > PREVIEW;
    h += `<pre class="content mono">${esc(cut ? p.slice(0, PREVIEW) + "\n…" : p)}</pre>`;
    if (cut) h += `<div style="padding:0 8px 8px"><button class="btn t" data-a="showall">${T("show_all")}</button></div>`;
  } else if (sealed) h += `<div style="padding:12px"><p class="small muted">${T("kr_protected_body")}</p>
      <label class="small" for="kr-pw">${T("kr_password")}</label><input id="kr-pw" class="in" type="password" autocomplete="off">
      <div class="acts"><button class="btn p" data-a="kropen" data-x="${esc(e.d)}">${T("kr_open")}</button></div><p class="small muted">${T("kr_memory")}</p></div>`;
  else if (!canSign(a)) h += `<p class="muted center">${T("readonly_cannot_decrypt")}</p>`;
  else h += `<div class="center"><p class="small muted">${T("encrypted_for_you")}</p><button class="btn p" data-a="open" data-x="${esc(e.d)}">${T("decrypt")}</button></div>`;
  h += `</div><div class="acts">`;
  if (o && e.enc === "nip44" && canSign(a) && !sealed) h += `<button class="btn" data-a="go" data-x='${J({ v: "edit", d: e.d })}'>${T("edit")}</button>`;
  if (unsealed != null) h += `<button class="btn" data-a="krlock">${T("kr_lock")}</button>`;
  if (text != null || sealed) h += `<button class="btn" data-a="export" data-x="${esc(e.d)}">${T("export")}</button>`;
  if (o && st.accounts.some(x => x.pubkey !== a.pubkey && canSign(x))) h += `<button class="btn" data-a="copypick" data-x="${esc(e.d)}">${T("copy_to")}</button>`;
  if (canSign(a)) h += `<button class="btn d" data-a="delask" data-x="${esc(e.d)}">${T("delete")}</button>`;
  h += `</div>`;
  if (unsealed != null) h += `<p class="small muted">${T("kr_readonly")}</p>`;
  if (e.enc !== "nip44" && e.enc !== "empty") h += `<p class="small muted">${T("edit_only_nip44")}</p>`;
  return h;
}
function edit(sn, r) {
  const a = acc(), e = sn.entries.find(x => x.d === r.d), o = e && st.opened[okey(a.pubkey, e.d)];
  if (!o) return `<p class="muted">${T("item_gone")}</p>`;
  if (st.edit == null || st.edit.d !== e.d) { const t = pretty(o.text); st.edit = { d: e.d, text: t, orig: t, err: "" }; }
  return `<p class="small muted mono">${esc(e.d)}</p><textarea id="edit-ta" class="in" data-in="edit" spellcheck="false">${esc(st.edit.text)}</textarea>
    ${st.edit.err ? `<div class="err">${esc(st.edit.err)}</div>` : ""}
    <div class="acts" style="justify-content:flex-end"><button class="btn" data-a="back">${T("cancel")}</button><button class="btn p" data-a="saveask" data-x="${esc(e.d)}">${T("save")}</button></div>`;
}
const tagRow = (t, actions = "") =>
  `<div class="tagrow"><span class="tag">${esc(t[0])}</span><div class="v"><div class="mono">${esc(t[1])}</div>${t.length > 2 ? `<div class="small muted">${esc(t.slice(2).join(" · "))}</div>` : ""}</div>${actions}</div>`;
function list(sn, r) {
  const a = acc(), e = sn.lists.find(x => address(x) === r.addr);
  if (!e) return `<p class="muted">${T("item_gone")}</p>`;
  const priv = st.listPriv[r.addr], pub = publicItems(e);
  const tabs = st.draft?.addr === r.addr ? "" : FTABS(r, [["content", T("f_content")], ["relays", relTabLabel(sn, [e])]]);
  if (r.tab === "relays" && tabs) return tabs + relaysGroup(sn, [e], "l:" + r.addr);
  let h = tabs + `<div class="group"><dl class="info"><dt>kind</dt><dd>${e.kind}</dd>${tag(e, "d") ? `<dt>d</dt><dd class="mono">${esc(tag(e, "d"))}</dd>` : ""}<dt>${T("info_updated")}</dt><dd>${fullDate(e.created_at)}</dd></dl></div>`;
  const d = st.draft?.addr === r.addr ? st.draft : null;
  if (!d) {
    h += `<div class="group"><b>${T("list_public", pub.length)}</b>${pub.length ? pub.map(t => tagRow(t)).join("") : `<div class="small muted">${T("none")}</div>`}</div>`;
    if (e.content) {
      h += `<div class="group"><b>${ic("lock")} ${T("list_private")}</b> ${priv ? `<span class="badge">${priv.length}</span>` : ""}`;
      if (priv) h += priv.length ? priv.map(t => tagRow(t)).join("") : `<div class="small muted">${T("none")}</div>`;
      else if (!canSign(a)) h += `<div class="small muted">${T("readonly_cannot_decrypt")}</div>`;
      else h += `<div style="margin-top:8px"><button class="btn p" data-a="openlist" data-x="${esc(r.addr)}">${T("decrypt")}</button></div>`;
      h += `</div>`;
    }
    if (canSign(a)) h += `<div class="acts"><button class="btn" data-a="listedit" data-x="${esc(r.addr)}">${T("edit")}</button></div>`;
    h += `<p class="small muted">${T("lists_edit_note")}</p>`;
    return h;
  }
  h += `<p class="small muted">${T("lists_edit_rules")}</p>`;
  for (const isPriv of [false, true]) {
    const rows = d.items.map((it, i) => [it, i]).filter(([it]) => it.priv === isPriv);
    h += `<div class="group"><div style="display:flex;align-items:center"><b style="flex:1">${isPriv ? ic("lock") + " " + T("list_private") : T("list_public", rows.length)}</b>${isPriv ? `<button class="btn t" data-a="itemdlg" data-x="-1">+ ${T("add")}</button>` : ""}</div>`;
    h += rows.length ? rows.map(([it, i]) => tagRow(it.tag,
      (isPriv ? `<button class="btn t" data-a="itemdlg" data-x="${i}">${T("edit")}</button>` : `<button class="btn t" data-a="mkpriv" data-x="${i}">${T("make_private")}</button>`)
      + `<button class="icon-btn" data-a="rmitem" data-x="${i}" aria-label="${T("remove")}">${ic("x")}</button>`)).join("") : `<div class="small muted">${T("none")}</div>`;
    h += `</div>`;
  }
  h += `<div class="acts" style="justify-content:flex-end"><button class="btn" data-a="listcancel">${T("cancel")}</button><button class="btn p" data-a="listsaveask">${T("save")}</button></div>`;
  return h;
}

// ---------- Ajustes ----------
// Ajustes (TAN-008): un índice por bloques, en el mismo orden que Usus, Wavestr y Mimamori; cada bloque abre su pantalla.
const SET_BLOCKS = [[null, ["accounts", "view"]], ["set_general", ["language", "theme"]], ["set_nostr", ["signer", "relays"]], [null, ["updates"]], [null, ["privacy"]], ["settings_about", ["version", "code", "support"]]];
const SET_NAME = { accounts: "accounts", view: "set_view", language: "settings_language", theme: "settings_theme", signer: "set_signer", relays: "tab_relays", updates: "set_updates", privacy: "set_privacy", version: "set_version", code: "set_code", support: "set_support" };
const SET_ICON = { accounts: ic("users"), view: ic("palette"), language: ic("globe"), theme: ic("contrast"), signer: ic("key"), relays: ic("relay"), updates: ic("refresh"), privacy: ic("shield"), version: ic("info"), code: ic("code"), support: ic("zap") };
function settings(sec) {
  if (!sec) {
    const a = acc(), sn = snap();
    const sum = {
      accounts: TP("accounts_count", st.accounts.length),
      view: `${T("accent_" + st.settings.accent)} · ${T(LS.get(P + "view", "visual") === "code" ? "view_code" : "view_visual")}`,
      language: { ca: "Català", es: "Español", en: "English" }[LS.get(P + "lang", null)] || T("lang_system"),
      theme: T("theme_" + (st.settings.theme === "system" ? "system" : st.settings.theme)),
      signer: a ? methodLabel(a.method) : "", relays: TP("g_relays", sn ? sn.relays.length : appRelays().length),
      updates: T("upd_sum_web"), privacy: T("priv_sum"), version: T("version", VERSION), code: T("code_sum"), support: T("support_sum"),
    };
    // El bloque propio de Tansu, arriba y plegable: sale plegado y se recuerda si se dejó abierto (en este navegador)
    const open = LS.get(P + "settop", false);
    return SET_BLOCKS.map(([label, b], bi) => bi === 0 && !open ? `<div class="group settop" style="padding:4px 8px"><button class="row settoggle" data-a="settop"><span class="t"><div class="n">▸ ${T("set_tansu")} <span class="muted small">· ${b.map(x => T(SET_NAME[x])).join(" · ")}</span></div></span></button></div>`
      : `${label ? `<div class="sec">${T(label)}</div>` : ""}<div class="group${bi === 0 ? " settop" : ""}" style="padding:4px 8px">${bi === 0 ? `<button class="row settoggle" data-a="settop"><span class="t"><div class="n">▾ ${T("set_tansu")}</div></span></button><hr class="divider">` : ""}${b.map((x, i) => `${i ? '<hr class="divider">' : ""}<button class="row" data-a="sec" data-x="${x}"><span class="ico">${SET_ICON[x]}</span><span class="t"><div class="n">${T(SET_NAME[x])}</div><div class="m">${esc(sum[x])}</div></span><span class="chev">›</span></button>`).join("")}</div>`).join("");
  }
  if (sec === "accounts") return `<div class="group" style="padding:4px 8px">${st.accounts.map((a, i) => `${i ? '<hr class="divider">' : ""}<div class="row click" data-a="setactive" data-x="${a.pubkey}">${avatar(a, "l")}<span class="t"><div class="n">${esc(nameOf(a))}${a.pubkey === acc()?.pubkey ? " ✓" : ""}</div><div class="m">${shortNpub(a.pubkey)} · ${methodLabel(a.method)}</div><div><button class="btn t" data-a="renameask" data-x="${a.pubkey}">${T("rename")}</button><button class="btn t danger" data-a="removeask" data-x="${a.pubkey}">${T("remove")}</button></div></span></div>`).join("")}</div>
    <div class="sec">${T("account_add")}</div>${loginButtons()}<p class="small muted">${T("accounts_note")} ${T("web_storage_note")}</p>`;
  if (sec === "theme") return `<div class="group"><div class="seg">${["light", "dark", "system"].map(m => `<button class="${st.settings.theme === m ? "on" : ""}" data-a="theme" data-x="${m}">${T("theme_" + m)}</button>`).join("")}</div></div>`;
  if (sec === "view") {
    const s = st.settings, v = LS.get(P + "view", "visual");
    return `<div class="group"><b>${T("settings_accent")}</b><div class="small muted">${T("accent_" + s.accent)}</div><div class="swatches">${Object.keys(ACCENTS).map(k => `<button class="sw ${s.accent === k ? "on" : ""}" style="background:${ACCENTS[k][0]}" data-a="accent" data-x="${k}" aria-label="${T("accent_" + k)}"></button>`).join("")}</div></div>
      <div class="group"><b>${T("set_view_content")}</b><div class="seg">${["visual", "code"].map(m => `<button class="${v === m ? "on" : ""}" data-a="setview" data-x="${m}">${T("view_" + m)}</button>`).join("")}</div><p class="small muted">${T("set_view_note")}</p></div>
      <div class="group" style="padding:4px 8px"><label class="row click"><input type="checkbox" data-a="setphotos" ${photosOn() ? "checked" : ""}><span class="t"><div class="n">${T("set_photos")}</div><div class="m">${T("set_photos_sub")}</div></span></label></div>`;
  }
  if (sec === "language") {
    const cl = LS.get(P + "lang", null);
    return `<div class="group">${[[null, T("lang_system")], ["es", "Español"], ["ca", "Català"], ["en", "English"]].map(([t, l]) => `<button class="radio ${cl === t ? "on" : ""}" data-a="lang" data-x="${t || ""}"><i></i>${l}</button>`).join("")}<p class="small muted">${T("lang_note")}</p></div>`;
  }
  if (sec === "signer") {
    const a = acc(); if (!a) return "";
    return `<div class="group"><div class="row">${avatar(a, "l")}<span class="t"><div class="n">${esc(nameOf(a))}</div><div class="m">${shortNpub(a.pubkey)} · ${methodLabel(a.method)}</div></span></div><p class="small">${T(canSign(a) ? "signer_note" : "signer_readonly")}</p></div><p class="small muted">${T("signer_more")}</p>`;
  }
  if (sec === "updates") return `<div class="group"><b>${T("version", VERSION)}</b><p class="small">${T("upd_web_note")}</p></div>
      <div class="sec">${T("about_updates")} · ${T("android_app")}</div>
      <div class="group" style="padding:4px 8px">
        <a class="row" href="https://zapstore.dev/apps/io.github.oluengo.tansu" target="_blank" rel="noopener"><span class="ico">${ic("zap")}</span><span class="t"><div class="n">Zapstore</div><div class="m">${T("about_zapstore_sub")}</div></span>↗</a>
        <a class="row" href="https://github.com/ImranR98/Obtainium" target="_blank" rel="noopener" data-copylink="${REPO}"><span class="ico">${ic("refresh")}</span><span class="t"><div class="n">Obtainium</div><div class="m">${T("about_obtainium_sub")}</div></span>↗</a>
        <a class="row" href="${REPO}/releases" target="_blank" rel="noopener"><span class="ico">${ic("download")}</span><span class="t"><div class="n">${T("about_releases")}</div><div class="m">${T("about_releases_sub")}</div></span>↗</a>
      </div>${st.install ? `<div class="group"><button class="btn p block" data-a="install">${T("install_app")}</button><p class="small muted">${T("install_note")}</p></div>` : ""}`;
  if (sec === "privacy") return `<div class="group"><b>${T("priv_title")}</b><ul class="small leakl"><li>${T("priv_relays")}</li><li>${T("priv_leak")}</li><li>${T("priv_images")}</li>${photosOn() ? `<li>${T("priv_photos")}</li>` : ""}<li>${T("priv_nip05")}</li></ul></div><p class="small muted">${T("priv_never")} ${T("web_storage_note")}</p>`;
  if (sec === "relays") {
    const mine = appRelays(), sn = snap();
    return `${sn ? `<div class="stack"><button class="btn block" data-a="go" data-x='{"v":"relays"}'>${T("ri_see_all")}</button></div>` : ""}<div class="group"><b>${T("relays_app")}</b><p class="small muted">${T("relays_app_sub")}</p>${mine.map(u => `<div class="tagrow"><div class="v mono">${esc(u)}</div>${mine.length > 1 ? `<button class="icon-btn" data-a="rmrelay" data-x="${esc(u)}" aria-label="${esc(T("relay_remove", u))}">${ic("x")}</button>` : ""}</div>`).join("")}
      <div style="display:flex;gap:8px;margin-top:8px"><input id="relay-in" class="in mono" placeholder="wss://relay.example.com" autocapitalize="off"><button class="btn" data-a="addrelay">${T("add")}</button></div><div id="relay-err" class="err"></div>
      ${st.settings.relays ? `<button class="btn t" data-a="resetrelays">${T("relays_restore")}</button>` : ""}</div>
      ${sn ? `<div class="group"><b>${T("relays_account")}</b><p class="small muted">${T("relays_account_sub")}</p>${sn.relays.map(u => `<div class="mono small">${esc(u)}</div>`).join("")}</div>` : ""}`;
  }
  if (sec === "trash") {
    let h = `<p class="small muted">${T("trash_note")} ${T("web_storage_note")}</p>`;
    if (!trashCache.length) return h + `<p class="muted">${T("trash_empty")}</p>`;
    h += `<div class="group" style="padding:4px 12px">${trashCache.map((t, i) => { const o = st.accounts.find(a => a.pubkey === t.pubkey); return `${i ? '<hr class="divider">' : ""}<div class="row"><span class="t"><div class="n mono">${esc(t.d)}</div><div class="m">${esc((o ? nameOf(o) : shortNpub(t.pubkey)) + " · " + ago(Math.floor(t.at / 1000)))}</div></span><button class="btn t" data-a="restoreask" data-x="${esc(t.id)}" ${canSign(o) && t.events.every(e => encoding(e.content) !== "plain") ? "" : "disabled"}>${T("restore")}</button><button class="icon-btn" data-a="rmtrash" data-x="${esc(t.id)}" aria-label="${T("remove")}">${ic("x")}</button></div>`; }).join("")}</div>`;
    return h + `<button class="btn" data-a="cleartrash">${T("trash_clear")}</button>`;
  }
  if (sec === "version") return `<div class="center">${LOGO.replace('class="logo"', 'class="logo" style="width:72px;height:72px;border-radius:18px"')}<h2 style="margin:10px 0 2px">Tansu</h2><div class="muted">${T("version", VERSION)}</div><p class="small muted">${T("about_ai")}</p></div>
      <div class="group" style="padding:4px 8px">
        <a class="row" href="${REPO}/blob/main/CHANGELOG.md" target="_blank" rel="noopener"><span class="ico">✦</span><span class="t"><div class="n">${T("about_changes")}</div><div class="m">${T("about_changes_sub")}</div></span>↗</a>
        <a class="row" href="${REPO}/releases" target="_blank" rel="noopener"><span class="ico">${ic("download")}</span><span class="t"><div class="n">${T("about_releases")}</div><div class="m">${T("about_releases_sub")}</div></span>↗</a>
      </div>`;
  if (sec === "code") return `<div class="group" style="padding:4px 8px">
        <a class="row" href="${REPO}" target="_blank" rel="noopener"><span class="ico">&lt;/&gt;</span><span class="t"><div class="n">${T("about_source")}</div><div class="m">github.com/oluengo/tansu</div></span>↗</a>
        <a class="row" href="${REPO}/issues/new?labels=bug" target="_blank" rel="noopener"><span class="ico">${ic("bug")}</span><span class="t"><div class="n">${T("about_bug")}</div><div class="m">${T("about_bug_sub")}</div></span>↗</a>
        <a class="row" href="${REPO}/issues/new?labels=enhancement" target="_blank" rel="noopener"><span class="ico">${ic("idea")}</span><span class="t"><div class="n">${T("about_idea")}</div><div class="m">${T("about_idea_sub")}</div></span>↗</a>
      </div>
      <div class="group"><b>${T("about_license_title")}</b><p class="small">${T("about_license_body")}</p><p class="small">${T("about_warranty")}</p>${lang !== "en" ? `<p class="small muted">${T("about_legal_english")}</p>` : ""}</div>
      <div class="sec">${T("credits_title")}</div>
      <div class="group" style="padding:4px 8px"><a class="row" href="${NOSTRICH}" target="_blank" rel="noopener">${LOGO.replace('class="logo"', 'class="logo" style="width:36px;height:36px"')}<span class="t"><div class="n">${T("credits_nostrich")}</div><div class="m">${T("credits_nostrich_sub")}</div></span>↗</a></div>`;
  // Las mismas direcciones que Usus (src/js/18-ajustes.js) y Wavestr (About.kt): copiar y enviar zap
  if (sec === "support") return `<div class="group"><p class="small">${T("support_body")}</p>
        <button class="row" data-a="copytext" data-x="${BTC}"><span class="ico" style="background:#F7931A;color:#fff">₿</span><span class="t"><div class="n">Bitcoin</div><div class="m mono">${BTC.slice(0, 12)}…${BTC.slice(-6)}</div></span></button>
        <button class="row" data-a="copytext" data-x="${LN}"><span class="ico">${ic("zap")}</span><span class="t"><div class="n">Lightning · zap</div><div class="m mono">${LN}</div></span></button>
        <a class="btn block" href="lightning:${LN}">${ic("zap")} ${T("support_zap")}</a></div>`;
  return "";
}
function loginButtons() {
  return `<div class="btns" style="display:flex;flex-direction:column;gap:8px">
    ${isAndroid ? `<button class="btn p block" data-a="loginamber">${T("login_amber")}</button>` : ""}
    <button class="btn ${isAndroid ? "" : "p"} block" data-a="loginnip07">${T("login_nip07")}</button>
    <button class="btn block" data-a="bunkerdlg">${T("login_bunker")}</button>
    <button class="btn block" data-a="npubdlg">${T("login_npub")}</button>
    ${isAndroid ? `<p class="small muted">${T("amber_web_note")}</p>` : ""}</div>`;
}
function welcome() {
  return `<div class="welcome"><img class="logo" src="icon.svg" alt=""><h1 style="margin:6px 0 0">${BETA ? "Tansu Beta" : "Tansu"}</h1>
    <p class="muted" style="max-width:420px">${T("welcome_body")}</p><p class="small muted" style="max-width:420px">${T("privacy_note")}</p>
    ${loginButtons().replace('class="btns"', 'class="btns"')}
    ${st.install ? `<button class="btn t" data-a="install">${T("install_app")}</button>` : ""}</div>`;
}

// ---------- Capas (hojas y diálogos) ----------
// TAN-013: hojas y diálogos con role="dialog" y aria-modal, el foco dentro mientras están abiertos y de vuelta donde
// estaba al cerrar; «atrás» (del móvil o del navegador) cierra el diálogo sin cambiar de pantalla.
let layerBack = false, layerQ = [], layerFocus = null;
/** Lo que toca el historial espera si hay un «atrás» del diálogo en camino (history.back() no es inmediato). */
const hist = f => layerBack ? layerQ.push(f) : f();
function openLayer(shade, box, h) {
  const L = $("#layer"), was = !!L.innerHTML, ae = document.activeElement;
  if (!was) layerFocus = ae && ae !== document.body ? { id: ae.id, a: ae.dataset?.a, x: ae.dataset?.x } : null;
  L.innerHTML = `<div class="shade${shade}" data-a="shade"><div class="${box}" role="dialog" aria-modal="true" tabindex="-1">${h}</div></div>`;
  const b = L.querySelector("[role=dialog]"), t = b.querySelector("h3");
  if (t) { t.id ||= "dlg-title"; b.setAttribute("aria-labelledby", t.id); }
  if (!was) hist(() => history.pushState({ n: st.route.length, layer: 1 }, ""));
  if (!b.contains(document.activeElement)) (b.querySelector("input:not([type=hidden]),textarea,select") || b).focus({ preventScroll: true });
}
function sheet(h) { openLayer("", "sheet", h); }
function dialog(h) { openLayer(" mid", "dialog", h); }
function clearLayer() {
  $("#layer").innerHTML = "";
  const f = layerFocus; layerFocus = null; if (!f) return;
  const el = (f.id && document.getElementById(f.id)) || (f.a && [...document.querySelectorAll(`#app [data-a="${CSS.escape(f.a)}"]`)].find(x => (x.dataset.x ?? "") === (f.x ?? "")));
  el?.focus({ preventScroll: true });
}
function closeLayer() {
  if (!$("#layer").innerHTML) return;
  clearLayer();
  if (history.state?.layer) { layerBack = true; history.back(); }
}
/** Cambios sin guardar: el texto de «Editar» o la lista que estás cambiando. */
function dirty() { return !!((cur()?.v === "edit" && st.edit && st.edit.text !== st.edit.orig) || (st.draft && JSON.stringify(st.draft.items) !== st.draft.orig)); }
function askDiscard(then) {
  confirmDlg(T("unsaved_title"), T("unsaved_body"), T("unsaved_discard"), () => { if (st.edit) st.edit.orig = st.edit.text; if (st.draft) st.draft.orig = JSON.stringify(st.draft.items); then(); }, true);
}
function confirmDlg(titleT, body, okLabel, onOk, danger) {
  dialog(`<h3>${esc(titleT)}</h3><p>${esc(body)}</p><div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn ${danger ? "d" : "p"}" data-a="ok">${esc(okLabel)}</button></div>`);
  pendingOk = onOk;
}
let pendingOk = null;
function itemDialog(idx) {
  const d = st.draft, e = snap().lists.find(x => address(x) === d.addr), init = idx >= 0 ? d.items[idx].tag : null;
  const sug = SUGGESTED(e.kind), name = init?.[0] || sug[0];
  dialog(`<h3>${T(init ? "item_edit" : "item_add")}</h3>
    <div class="chips">${[...new Set([...sug, name])].map(t => `<button class="${t === name ? "on" : ""}" data-a="pickTag" data-x="${esc(t)}">${esc(t)}</button>`).join("")}</div>
    <label class="field"><span>${T("item_tag")}</span><input id="it-tag" class="in mono" value="${esc(name)}" autocapitalize="off"></label>
    <label class="field"><span>${T("item_value")}</span><input id="it-val" class="in mono" value="${esc(init?.[1] || "")}" autocapitalize="off"></label>
    <label class="field"><span>${T("item_extra")}</span><input id="it-extra" class="in" value="${esc(init ? init.slice(2).join(" · ") : "")}"></label>
    <div id="it-err" class="err"></div>
    <div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn p" data-a="itemsave" data-x="${idx}">${T("save")}</button></div>`);
}

// ---------- Acciones ----------
const ACT = {
  back, refresh, close: closeLayer,
  shade(el, ev) { if (ev.target === el) closeLayer(); },
  ok() { const f = pendingOk; pendingOk = null; closeLayer(); f?.(); },
  go(el) { go(JSON.parse(el.dataset.x)); },
  // ⋮: la cuenta (cambiar, ¿clave filtrada?, quitar) y Ajustes (TAN-007, como en la demo)
  moremenu() {
    const a = acc();
    sheet(`<div class="row">${avatar(a, "l")}<span class="t"><div class="n">${esc(nameOf(a))}</div><div class="m">${shortNpub(a.pubkey)} · ${methodLabel(a.method)}</div></span></div>
      <button class="row" data-a="accounts"><span class="ico">${ic("users")}</span><span class="t"><div class="n">${T("acc_switch")}</div></span></button>
      <button class="row" data-a="peoplego"><span class="ico">${ic("user")}</span><span class="t"><div class="n">${T("pp_menu")}</div></span><span class="chev">›</span></button>
      ${canSign(a) ? `<button class="row" data-a="leakopen"><span class="ico">${ic("key")}</span><span class="t"><div class="n">${T("leak_menu")}</div></span></button>` : ""}
      <button class="row" data-a="removeask" data-x="${a.pubkey}"><span class="ico">${ic("x")}</span><span class="t"><div class="n danger">${T("acc_remove")}</div></span></button>
      <hr class="divider"><button class="row" data-a="settingsgo"><span class="ico">${ic("gear")}</span><span class="t"><div class="n">${T("settings")}</div></span><span class="chev">›</span></button>`);
  },
  settingsgo() { closeLayer(); go({ v: "settings" }); },
  peoplego() { closeLayer(); st.sel = null; st.route = [{ v: "activity" }]; hist(() => history.replaceState({ n: 1 }, "")); go({ v: "people", k: "follows" }); },
  folreload() { loadFollowers(acc().pubkey, true); render(); },
  zinreload() { loadZapsIn(acc().pubkey, true); render(); },
  pmenu() { peopleMenu(); },
  /** .csv con todo el perfil de cada persona (lo que se ve con el filtro puesto). */
  pexport() {
    closeLayer();
    const r = cur(), l = peopleList({ ...r, q: "" }), rel = p => p.mutual ? "mutual" : r.k === "follows" ? "you_follow" : "follows_you";
    const head = "name,display_name,npub,pubkey_hex,nip05,nip05_ok,about,picture,banner,website,lud16,relation,profile_date";
    const row = p => { const x = people[p.pk] || {}; return [x.uname || "", x.dname || "", npub(p.pk), p.pk, (x.nip05 || "").replace(/^_@/, ""), x.nip05 ? (personNip05(p.pk) ? "yes" : "no") : "", (x.about || "").replace(/\r?\n/g, " "), x.picture || "", x.banner || "", x.website || "", x.lud16 || "", rel(p), x.pdate ? new Date(x.pdate * 1000).toISOString().slice(0, 10) : ""].map(v => csvCell(String(v))).join(","); };
    download(`tansu-${r.k}-${stamp()}.csv`, head + "\n" + l.map(row).join("\n") + "\n", "text/csv");
    toast(TP("pp_exported", l.length));
  },
  /** Copia de tu lista de seguidos: el evento firmado tal cual (.json). */
  fsave() {
    closeLayer(); const e = myFollows(); if (!e) return toast(T("fv_none_current"));
    download(`tansu-follows-${stamp()}.json`, JSON.stringify({ id: e.id, pubkey: e.pubkey, created_at: e.created_at, kind: e.kind, tags: e.tags, content: e.content, sig: e.sig }, null, 1) + "\n", "application/json");
    toast(T("fv_saved_json"));
  },
  frestore() {
    dialog(`<h3>${T("fv_restore_file")}</h3><p class="small">${T("fv_restore_intro")}</p><input id="fv-f" type="file" accept=".json,.jsonl,application/json"><div id="fv-err" class="err"></div><div class="acts"><button class="btn" data-a="close">${T("cancel")}</button></div>`);
    $("#fv-f").onchange = async ev => {
      const f = ev.target.files[0]; if (!f) return;
      const e = parseFollowFile(await f.text(), acc().pubkey);
      if (!e) { $("#fv-err").textContent = T("fv_bad_file"); return; }
      closeLayer(); st.fvFile = e; go({ v: "fversion", id: "file" });
    };
  },
  fversions() { closeLayer(); go({ v: "fversions" }); },
  /** Guarda la lista actual en este dispositivo (solo a mano; hasta 20 por cuenta). */
  fdevice() {
    closeLayer(); const e = myFollows(), pk = acc().pubkey; if (!e) return toast(T("fv_none_current"));
    const l = devVersions(pk).filter(x => x.id !== e.id); l.unshift(e);
    setDevVersions(pk, l.sort((a, b) => b.created_at - a.created_at).slice(0, FV_MAX)); toast(T("fv_saved_device")); render();
  },
  fvforget(el) { const pk = acc().pubkey; setDevVersions(pk, devVersions(pk).filter(x => x.id !== el.dataset.x)); toast(T("fv_forgot")); back(); },
  fvall() { cur().all = true; render(); },
  fvrestore(el) {
    const r = cur(), mode = el.dataset.x, cur0 = myFollows(), v = r.id === "file" ? st.fvFile : followVersions().find(x => x.ev.id === r.id)?.ev; if (!v) return;
    const d = fvDiff(v, cur0), same = !cur0 || v.id === cur0.id || v.created_at > cur0.created_at;
    const body = mode === "add" ? TP("fv_confirm_add", d.missing.length) : same && r.id === "file" ? T("fv_confirm_resend") : T("fv_confirm_all", d.missing.length, d.extra.length);
    dialog(`<h3>${esc(mode === "add" ? T("fv_add_title") : T("fv_restore_this"))}</h3><p class="small">${esc(body)}</p><p class="small muted">${esc(T(same && r.id === "file" && mode !== "add" ? "fv_resend_note" : "fv_sign_note"))}</p>
      <div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn ${mode === "add" ? "p" : "d"}" data-a="ok">${esc(T(mode === "add" ? "fv_add_go" : "fv_restore_go"))}</button></div>`);
    pendingOk = () => run("followRestore", { ev: v, mode });
  },
  leakopen() { closeLayer(); if (st.leak?.pk !== acc()?.pubkey || !["wait", "sign"].includes(st.leak.phase)) st.leak = { pk: acc().pubkey, phase: "intro" }; go({ v: "leak" }); },
  leakgo() { leakCheck(); },
  leakevs() {
    const evs = st.leak?.res?.events || [];
    sheet(`<h3>${TP("leak_see", evs.length)}</h3>${evs.map((e, i) => `<button class="row" data-a="leakev" data-x="${i}"><span class="t"><div class="n">kind ${e.kind} · ${esc(fmtDate(e.created_at * 1000))}</div><div class="m">${esc(String(e.content || "").slice(0, 120))}</div></span><span class="chev">›</span></button>`).join("")}`);
  },
  leakev(el) { const e = st.leak?.res?.events?.[+el.dataset.x]; if (e) sheet(`<h3>kind ${e.kind}</h3><pre class="code">${esc(JSON.stringify(e, null, 2))}</pre>`); },
  susopen(el) {
    const n = susNotices(snap()).find(x => x.key === el.dataset.x); if (!n) return;
    if (n.events.length === 1) return go({ v: "ev", id: n.events[0].id });
    sheet(`<h3>${esc(susTitle(n))}</h3>${n.events.slice(0, 100).map(e => `<button class="row" data-a="susev" data-x="${e.id}"><span class="t"><div class="n">${esc(evTitle(e))}</div><div class="m">${esc(ago(e.created_at))}</div></span><span class="chev">›</span></button>`).join("")}`);
  },
  susev(el) { closeLayer(); go({ v: "ev", id: el.dataset.x }); },
  async susmine(el) {
    const sn = snap(), n = susNotices(sn).find(x => x.key === el.dataset.x); if (!n) return;
    if (n.kind === "app" && canSign(acc()) && st.myApps[sn.pubkey]?.apps) {
      await run("savemyapps", { apps: [...st.myApps[sn.pubkey].apps, n.app] });
    } else susDismiss(sn.pubkey, n);
    render();
  },
  myappsopen() { st.myPick = null; go({ v: "myapps" }); },
  myapptog(el) { const x = el.dataset.x; st.myPick ||= new Set(); st.myPick.has(x) ? st.myPick.delete(x) : st.myPick.add(x); },
  async myappsave() { await run("savemyapps", { apps: [...(st.myPick || [])] }); if (st.myApps[snap()?.pubkey]?.apps) { st.myPick = null; back(); } },
  sec(el) { if (el.dataset.x === "relays") return ACT.tab({ dataset: { x: "relays" } }); go({ v: "settings", sec: el.dataset.x }); },
  settop() { LS.set(P + "settop", !LS.get(P + "settop", false)); render(); },
  setview(el) { LS.set(P + "view", el.dataset.x); render(); },
  clearq() { st.q = ""; render(); },
  view(el) { LS.set(P + "view", el.dataset.x); render(); },
  jvrows(el) { document.querySelectorAll("." + el.dataset.x).forEach(r => r.hidden = false); el.remove(); },
  showall() { cur().all = true; render(); },
  accounts() {
    sheet(`<h3>${T("accounts")}</h3>${st.accounts.map(a => `<button class="row" data-a="pickacc" data-x="${a.pubkey}">${avatar(a, "l")}<span class="t"><div class="n">${esc(nameOf(a))}</div><div class="m">${shortNpub(a.pubkey)} · ${methodLabel(a.method)}</div></span>${a.pubkey === acc()?.pubkey ? "✓" : ""}</button>`).join("")}
      <div class="sec">${T("account_add")}</div>${loginButtons()}`);
  },
  pickacc(el) { closeLayer(); setActive(el.dataset.x); },
  setactive(el, ev) { if (ev.target.closest("button")) return; setActive(el.dataset.x); },
  loginamber() { closeLayer(); loginAmber(); },
  nccancel() { ncAbort?.abort(); closeLayer(); },
  loginnip07() { closeLayer(); loginNip07(); },
  bunkerdlg() {
    dialog(`<h3>${T("login_bunker")}</h3><p class="small">${T("bunker_explain")}</p><input id="bunker-in" class="in mono" placeholder="bunker://…" autocapitalize="off"><div id="bunker-err" class="err"></div>
      <div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button id="bunker-go" class="btn p" data-a="bunkergo">${T("bunker_connect")}</button></div>`);
    $("#bunker-in").focus();
  },
  bunkergo: loginBunker,
  npubdlg() {
    dialog(`<h3>${T("login_npub")}</h3><p class="small">${T("npub_explain")}</p><input id="npub-in" class="in mono" placeholder="npub1…" autocapitalize="off"><div id="npub-err" class="err"></div>
      <div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn p" data-a="npubgo">${T("add")}</button></div>`);
    $("#npub-in").focus();
  },
  npubgo: loginNpub,
  open(el) { run("open", { d: el.dataset.x }); },
  sync(el) { run("sync", { key: el.dataset.x }); },
  relaycopy(el) { run("copyRelay", JSON.parse(el.dataset.x)); },
  relayinfo(el) { openRelay(el.dataset.x, el.dataset.k); },
  async cmpopen(el) {
    const { key, relay } = JSON.parse(el.dataset.x), a = acc(), events = eventsOf(key);
    st.cmp = { key, relay, view: LS.get(P + "view", "visual") === "code" ? "code" : "visual" }; compareSheet();
    try {
      const old = await versionAt(relay, a.pubkey, events); if (!old.length) throw new TErr("offline");
      const [older, current] = [await comparable(a, old), await comparable(a, events)];
      if (!st.cmp || st.cmp.relay !== relay) return;
      Object.assign(st.cmp, { older, current, at: old[old.length - 1].created_at }); compareSheet();
    } catch (e) { st.cmp = null; closeLayer(); toast(errText(e)); }
  },
  cmpview(el) { st.cmp.view = el.dataset.x; compareSheet(); },
  cmpover() { const c = st.cmp; st.cmp = null; closeLayer(); run("copyRelay", { key: c.key, relay: c.relay }); },
  kropen(el) { const pw = $("#kr-pw")?.value || ""; if (!pw) return; run("krOpen", { d: el.dataset.x, pw }); },
  krlock() { const pk = acc().pubkey; delete KR.keys[pk]; Object.keys(st.unsealed).forEach(k => k.startsWith(pk + "|") && delete st.unsealed[k]); st.krTry = {}; render(); },
  sacontent(el) { cur().content = el.checked; render(); },
  sago() { const q = $("#sa-q").value; cur().q = q; searchAll(q, !!cur().content); },
  saopen(el) {
    const { pk, key } = JSON.parse(el.dataset.x), r = key.startsWith("v:") ? { v: "ev", id: key.slice(2) } : key.startsWith("e:") ? { v: "item", d: key.slice(2) } : { v: "list", addr: key.slice(2) };
    if (pk === st.active) return go(r);
    const keepSa = st.sa, keepCache = st.scache, s = cur();
    setActive(pk); st.sa = keepSa; st.scache = keepCache; st.route.push(s, r); render();
  },
  selstart() { st.sel = new Set(); render(); },
  selexit() { st.sel = null; render(); },
  togkeys(el) {
    const keys = JSON.parse(el.dataset.x); if (!keys.length) return;
    const all = keys.every(k => st.sel.has(k)); keys.forEach(k => all ? st.sel.delete(k) : st.sel.add(k)); render();
  },
  gcopy() { grpOpen("copy"); },
  gdel() { grpOpen("delete"); },
  gmore() {
    if (cur().v === "act") {
      const keys = folderKeys(cur()) || [];
      return sheet(`<h3>${T("g_more")}</h3><p class="small muted">${T("act_sel_note")}</p>
        <button class="row" data-a="gbefore"><span class="t"><div class="n">${T("act_sel_before")}</div></span></button>
        <button class="row" data-a="gfolder"><span class="t"><div class="n">${T("act_sel_folder", keys.length)}</div></span></button>
        <button class="row" data-a="gonly1"><span class="t"><div class="n">${T("act_sel_one")}</div></span></button>`);
    }
    sheet(`<h3>${T("g_more")}</h3><button class="row" data-a="gall"><span class="t"><div class="n">${T("g_select_everything")}</div></span></button>${canSign(acc()) ? `<button class="row" data-a="gdelall" ${st.sel.size ? "" : "disabled"}><span class="t"><div class="n danger">${T("g_delete_all")}</div></span></button>` : ""}`);
  },
  gall() { const sn = snap(); st.sel = new Set([...sn.entries.map(e => "e:" + e.d), ...sn.lists.map(e => "l:" + address(e))]); closeLayer(); render(); },
  gdelall() { grpOpen("delete", snap().relays); },
  grel(el) { const g = st.grp, r = el.dataset.x; g.chosen.has(r) ? g.chosen.delete(r) : g.chosen.add(r); grpRender(); },
  grpother() {
    dialog(`<h3>${T("ri_add_relay")}</h3><input id="addr-in" class="in mono" placeholder="wss://relay.example.com" autocapitalize="off"><div id="addr-err" class="err"></div>
      <div class="acts"><button class="btn" data-a="grpback">${T("cancel")}</button><button class="btn p" data-a="grpadd">${T("ri_add_relay")}</button></div>`);
    $("#addr-in").focus();
  },
  grpadd() { const r = normRelay($("#addr-in").value); if (!r) { $("#addr-err").textContent = T("relay_invalid"); return; } const g = st.grp; if (!g.extra.includes(r)) g.extra.push(r); g.chosen.add(r); askMonitors([r]); grpRender(); },
  grpback() { grpRender(); },
  grpgo() {
    const g = st.grp, relays = grpRelays().filter(r => g.chosen.has(r)), keys = grpKeys();
    if (g.kind === "copy") { st.grp = null; closeLayer(); run("groupCopy", { relays, keys }); return; }
    confirmDlg(TP("g_del_title", keys.length), T("g_del_body", relays.map(host).join(", ")), T("delete"), () => { st.grp = null; run("groupDelete", { relays, keys }); }, true);
  },
  gacc() {
    const a = acc(), n = [...st.sel].filter(k => k.startsWith("l:")).length;
    sheet(`<h3>${T("copy_to_title")}</h3>${n ? `<p class="small muted">${TP("g_acc_note", n)}</p>` : ""}${st.accounts.filter(x => x.pubkey !== a.pubkey && canSign(x)).map(t => `<button class="row" data-a="gaccgo" data-x="${t.pubkey}">${avatar(t, "l")}<span class="t"><div class="n">${esc(nameOf(t))}</div><div class="m">${methodLabel(t.method)}</div></span></button>`).join("")}`);
  },
  gaccgo(el) {
    const t = st.accounts.find(x => x.pubkey === el.dataset.x), n = [...st.sel].filter(k => k.startsWith("e:")).length;
    confirmDlg(T("copy_confirm_title", nameOf(t)), TP("g_acc_body", n), T("copy"), () => run("groupAccount", { keys: [...st.sel], target: t.pubkey }));
  },
  gdone() { st.sel = null; closeLayer(); render(); },
  // ---------- TAN-006 ----------
  tab(el) {
    const x = el.dataset.x, to = () => { st.sel = null; st.draft = null; st.edit = null; st.route = [{ v: x }]; hist(() => history.replaceState({ n: 1 }, "")); render(); scrollTo(0, 0); };
    dirty() ? askDiscard(to) : to(); // TAN-013
  },
  actreload() { delete zin[acc().pubkey]; loadActivity(acc().pubkey, true); },
  actf(el) { cur().f = el.dataset.x; render(); },
  actsearch() { const r = cur(); r.searching = !r.searching; if (!r.searching) r.q = ""; render(); $("#aq")?.focus(); },
  actmore() { cur().lim = (cur().lim || 200) + 200; render(); },
  ftab(el) { cur().tab = el.dataset.x; render(); },
  evcopy(el) { grpOpen("copy", null, ["v:" + el.dataset.x]); },
  evdel(el) { const e = actEv(el.dataset.x); grpOpen("delete", holdersOf(snap(), e), ["v:" + e.id]); },
  evexport(el) { const e = actEv(el.dataset.x); download(`nostr-${e.kind}-${e.id.slice(0, 12)}.json`, JSON.stringify(e, null, 2), "application/json"); toast(T("exported")); },
  gexport() { const evs = [...st.sel].flatMap(k => { try { return eventsOf(k); } catch { return []; } }); download(`tansu-${stamp()}-${evs.length}.jsonl`, jsonl(evs), "application/x-ndjson"); toast(TP("act_exported", evs.length)); },
  gbefore() {
    dialog(`<h3>${T("act_sel_before")}</h3><input id="bf-d" class="in" type="date" value="${new Date(Date.now() - 365 * 86400000).toISOString().slice(0, 10)}"><p class="small muted">${T("act_sel_note")}</p>
      <div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn p" data-a="gbeforego">${T("act_sel_choose")}</button></div>`);
  },
  gbeforego() { const d = Date.parse($("#bf-d").value) / 1000; if (!d) return; actList(snap(), cur()).filter(e => e.created_at < d).forEach(e => st.sel.add("v:" + e.id)); closeLayer(); render(); },
  gfolder() { (folderKeys(cur()) || []).forEach(k => st.sel.add(k)); closeLayer(); render(); },
  gonly1() { const sn = snap(); actList(sn, cur()).filter(e => holdersOf(sn, e).length === 1).forEach(e => st.sel.add("v:" + e.id)); closeLayer(); render(); },
  repf(el) { cur().rf = el.dataset.x; render(); },
  repsel(el) { const s = cur().rsel ||= new Set(), k = el.dataset.x; s.has(k) ? s.delete(k) : s.add(k); render(); },
  spamask() {
    const n = cur().rsel?.size || 0; if (!n) return;
    dialog(`<h3>${TP("spam_title", n)}</h3>
      <label class="chk"><input type="checkbox" id="sp-mute" checked> ${T("spam_mute")}</label>
      <label class="chk"><input type="checkbox" id="sp-report"> ${T("spam_report")}</label>
      <p class="small muted">${T("spam_report_note")}</p><p class="small muted">${T("spam_cant_delete")}</p><p class="small muted">${T("spam_not_kiroku")}</p>
      <div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn p" data-a="spamgo">${T("spam_done")}</button></div>`);
  },
  spamgo() {
    const r = cur(), mute = $("#sp-mute").checked, report = $("#sp-report").checked; if (!mute && !report) return;
    const pks = [...r.rsel], ids = (repliesOf(r.id) || []).filter(x => r.rsel.has(x.pubkey)).map(x => ({ pk: x.pubkey, id: x.id }));
    closeLayer(); run("spam", { pks, ids, mute, report }).then(ok => { if (ok) { r.rsel = new Set(); render(); } });
  },
  async exportall() {
    const sn = snap(), a = acc();
    if (!sn.act?.done) { await loadActivity(a.pubkey); }
    const evs = allSigned(snap()); download(`tansu-${shortNpub(a.pubkey).replace("…", "-")}-${stamp()}.jsonl`, jsonl(evs), "application/x-ndjson");
    toast(TP("act_exported", evs.length));
  },
  importdlg() {
    dialog(`<h3>${T("tl_import")}</h3><p class="small">${T("imp_intro")}</p><input id="imp-f" type="file" accept=".jsonl,.json,.txt,application/json"><div id="imp-err" class="err"></div>
      <div class="acts"><button class="btn" data-a="close">${T("cancel")}</button></div>`);
  },
  imprel(el) { const g = st.imp.chosen, r = el.dataset.x; g.has(r) ? g.delete(r) : g.add(r); importSheet(); },
  impgo() { const relays = [...st.imp.chosen]; closeLayer(); run("importEvents", { relays }); },
  agedlg() {
    const f = actOf()?.folders || {};
    dialog(`<h3>${T("tl_age")}</h3><p class="small muted">${T("tl_age_sub")}</p>
      <label class="field"><span>${T("age_type")}</span><select id="age-k" class="in">${Object.keys(AFOLDERS).map(k => `<option value="${k}">${T("act_f_" + k)} (${(f[k] || []).length})</option>`).join("")}</select></label>
      <label class="field"><span>${T("age_before")}</span><input id="age-d" class="in" type="date" value="${new Date(Date.now() - 365 * 86400000).toISOString().slice(0, 10)}"></label>
      <p class="small muted">${T("act_sel_note")}</p><div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn p" data-a="agego">${T("act_sel_choose")}</button></div>`);
  },
  agego() {
    const k = $("#age-k").value, d = Date.parse($("#age-d").value) / 1000; if (!d) return;
    closeLayer(); st.route.push({ v: "act", k }); const n = st.route.length; hist(() => history.pushState({ n }, ""));
    st.sel = new Set((actOf()?.folders[k] || []).filter(e => e.created_at < d).map(e => "v:" + e.id)); render();
  },
  resendask() {
    const sn = snap(), all = sn.act?.folders.deletions || [], skip = partialDel.get(), dels = all.filter(e => !skip.has(e.id)), relays = sn.relays.filter(r => sn.reached.has(r));
    const miss = relays.map(r => [r, dels.filter(e => !holdersOf(sn, e).includes(r)).length]);
    const n = miss.reduce((x, [, k]) => x + k, 0), part = all.length - dels.length;
    dialog(`<h3>${T("tl_resend")}</h3><p class="small">${TP("resend_body", dels.length)}</p>${part ? `<p class="small muted">${TP("resend_partial", part)}</p>` : ""}<div class="gres">${miss.map(([r, k]) => `<div>${k ? "⇪" : "✓"} ${esc(T("resend_relay", host(r), k))}</div>`).join("")}</div>
      <p class="small muted">${T("resend_note")}</p><div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn p" data-a="resendgo" ${n ? "" : "disabled"}>${TP("resend_go", n)}</button></div>`);
  },
  resendgo() { closeLayer(); run("resend"); },
  relayretry(el) { delete st.info[el.dataset.x]; closeLayer(); refresh(); },
  copythis(el) { const o = JSON.parse(el.dataset.x); closeLayer(); run("copyItems", { relay: o.relay, keys: [o.key] }); },
  pickopen(el) { const o = JSON.parse(el.dataset.x); pickOpen(o.relay, o.cur); },
  pickback() { const p = st.pk; st.pk = null; openRelay(p.relay, p.cur); },
  pkmode(el) { st.pk.miss = !!el.dataset.x; pickRender(); },
  pkfold(el) { const o = st.pk.open, g = el.dataset.x; o.has(g) ? o.delete(g) : o.add(g); pickBody(); },
  pkmore(el) { st.pk.more.add(el.dataset.x); pickBody(); },
  pksel(el) { const s = st.pk.sel, k = el.dataset.x; s.has(k) ? s.delete(k) : s.add(k); pickBody(); },
  pkgroup(el) {
    const p = st.pk, g = el.dataset.x, needle = p.q.trim().toLowerCase();
    const can = pickItems(snap(), p.relay).filter(x => x.group === g && !x.blocked && (!p.miss || x.needs) && (!needle || x.label.toLowerCase().includes(needle)));
    const all = can.every(x => p.sel.has(x.key)); can.forEach(x => all ? p.sel.delete(x.key) : p.sel.add(x.key)); p.open.add(g); pickBody();
  },
  pkallmiss() { const p = st.pk; pickItems(snap(), p.relay).filter(x => x.needs && !x.blocked).forEach(x => p.sel.add(x.key)); pickBody(); },
  pkclear() { st.pk.sel.clear(); pickBody(); },
  pkgo() { const p = st.pk; st.pk = null; closeLayer(); run("copyItems", { relay: p.relay, keys: [...p.sel] }); },
  rfilter(el) { cur().f = el.dataset.x; render(); },
  addrelayx(el) { const l = appRelays(); if (!l.includes(el.dataset.x)) st.settings.relays = [...l, el.dataset.x]; saveSettings(); closeLayer(); refresh(); },
  addrelaydlg() {
    dialog(`<h3>${T("ri_add_relay")}</h3><input id="addr-in" class="in mono" placeholder="wss://relay.example.com" autocapitalize="off"><div id="addr-err" class="err"></div>
      <div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn p" data-a="addrelaygo">${T("ri_open")}</button></div>`);
    $("#addr-in").focus();
  },
  addrelaygo() { const r = normRelay($("#addr-in").value); if (!r) { $("#addr-err").textContent = T("relay_invalid"); return; } openRelay(r); },
  relaydelask(el) {
    const o = JSON.parse(el.dataset.x), host = o.relay.replace(/^wss:\/\//, "");
    confirmDlg(T("relay_delete_title", host), T("relay_delete_body"), T("delete"), () => run("delRelay", o), true);
  },
  relayother(el) {
    dialog(`<h3>${T("relay_copy_other")}</h3><input id="other-in" class="in mono" placeholder="wss://relay.example.com" autocapitalize="off"><div id="other-err" class="err"></div><p class="small muted">${T("relay_copied_hint")}</p>
      <div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn p" data-a="relayothergo" data-x="${esc(el.dataset.x)}">${T("copy")}</button></div>`);
    $("#other-in").focus();
  },
  relayothergo(el) {
    const r = normRelay($("#other-in").value);
    if (!r) { $("#other-err").textContent = T("relay_invalid"); return; }
    closeLayer(); run("copyRelay", { key: el.dataset.x, relay: r });
  },
  openlist(el) { run("openList", { addr: el.dataset.x }); },
  export(el) {
    const a = acc(), e = snap().entries.find(x => x.d === el.dataset.x), o = st.opened[okey(a.pubkey, e.d)];
    const text = o?.text ?? e.main.content, blob = new Blob([text], { type: isJson(text) ? "application/json" : "text/plain" });
    const url = URL.createObjectURL(blob), l = document.createElement("a");
    l.href = url; l.download = e.d.replace(/\//g, "-") + (isJson(text) ? ".json" : ".txt"); document.body.appendChild(l); l.click(); l.remove();
    setTimeout(() => URL.revokeObjectURL(url), 5000); toast(T("exported"));
  },
  copypick(el) {
    const d = el.dataset.x, a = acc();
    sheet(`<h3>${T("copy_to_title")}</h3>${st.accounts.filter(x => x.pubkey !== a.pubkey && canSign(x)).map(t => `<button class="row" data-a="copygo" data-x='${J({ d, t: t.pubkey })}'>${avatar(t, "l")}<span class="t"><div class="n">${esc(nameOf(t))}</div><div class="m">${methodLabel(t.method)}</div></span></button>`).join("")}`);
  },
  copygo(el) {
    const { d, t } = JSON.parse(el.dataset.x), ta = st.accounts.find(x => x.pubkey === t);
    confirmDlg(T("copy_confirm_title", nameOf(ta)), T("copy_confirm_body", d), T("copy"), () => run("copy", { d, target: t }));
  },
  delask(el) { const d = el.dataset.x; confirmDlg(T("delete_title", d), T("delete_body"), T("delete"), () => run("del", { d }), true); },
  saveask(el) {
    const d = el.dataset.x, a = acc(), e = snap().entries.find(x => x.d === d), o = st.opened[okey(a.pubkey, d)];
    let text = st.edit.text;
    if (isJson(o.text)) { try { text = JSON.stringify(JSON.parse(text)); } catch (err) { st.edit.err = T("json_invalid") + " " + err.message; render(); return; } }
    confirmDlg(T("save_title"), T("save_body") + (e.parts.length ? "\n\n" + T("save_body_parts") : ""), T("save"), () => run("save", { d, text, manifest: o.manifest }));
  },
  listedit(el) {
    const addr = el.dataset.x, e = snap().lists.find(x => address(x) === addr);
    const start = () => { st.draft = { addr, items: [...publicItems(e).map(t => ({ tag: t, priv: false })), ...(st.listPriv[addr] || []).map(t => ({ tag: t, priv: true }))] }; st.draft.orig = JSON.stringify(st.draft.items); render(); };
    if (e.content && !st.listPriv[addr]) run("openList", { addr }).then(ok => ok && start()); else start();
  },
  listcancel() { const f = () => { st.draft = null; render(); }; dirty() ? askDiscard(f) : f(); },
  mkpriv(el) { st.draft.items[+el.dataset.x].priv = true; render(); },
  rmitem(el) { st.draft.items.splice(+el.dataset.x, 1); render(); },
  itemdlg(el) { itemDialog(+el.dataset.x); },
  pickTag(el) { $("#it-tag").value = el.dataset.x; document.querySelectorAll(".chips button").forEach(b => b.classList.toggle("on", b === el)); },
  itemsave(el) {
    const idx = +el.dataset.x, name = $("#it-tag").value.trim(), v = $("#it-val").value.trim(), err = $("#it-err");
    if (!name) return;
    let val = v;
    if (!v) { err.textContent = T("value_empty"); return; }
    if (name === "p") { val = N.toHex(v); if (!val) { err.textContent = T("npub_invalid"); return; } }
    if (name === "relay") { val = normRelay(v); if (!val) { err.textContent = T("relay_invalid"); return; } }
    const t = [name, val, ...$("#it-extra").value.split("·").map(x => x.trim()).filter(Boolean)];
    if (idx >= 0) st.draft.items[idx] = { tag: t, priv: true }; else st.draft.items.push({ tag: t, priv: true });
    closeLayer(); render();
  },
  listsaveask() {
    const d = st.draft;
    confirmDlg(T("save_title"), T("save_list_body"), T("save"), () => run("saveList", { addr: d.addr, pub: d.items.filter(i => !i.priv).map(i => i.tag), priv: d.items.filter(i => i.priv).map(i => i.tag) }));
  },
  renameask(el) {
    const a = st.accounts.find(x => x.pubkey === el.dataset.x);
    dialog(`<h3>${T("rename")}</h3><input id="ren-in" class="in" value="${esc(a.label || "")}" placeholder="${esc(st.profiles[a.pubkey]?.name || shortNpub(a.pubkey))}"><div class="acts"><button class="btn" data-a="close">${T("cancel")}</button><button class="btn p" data-a="renamego" data-x="${a.pubkey}">${T("save")}</button></div>`);
  },
  renamego(el) { const a = st.accounts.find(x => x.pubkey === el.dataset.x); a.label = $("#ren-in").value.trim() || undefined; saveAccounts(); closeLayer(); render(); },
  removeask(el) { const a = st.accounts.find(x => x.pubkey === el.dataset.x); confirmDlg(T("remove_account_title", nameOf(a)), T("remove_account_body"), T("remove"), () => removeAccount(a.pubkey), true); },
  theme(el) { st.settings.theme = el.dataset.x; saveSettings(); },
  accent(el) { st.settings.accent = el.dataset.x; saveSettings(); },
  lodel(el) { run("delLeftovers", { d: el.dataset.x }); },
  setphotos() { st.settings.photos = !photosOn(); saveSettings(); },
  lang(el) { const t = el.dataset.x || null; if (t) LS.set(P + "lang", t); else LS.del(P + "lang"); lang = pickLang(); render(); },
  addrelay() { const u = normRelay($("#relay-in").value); if (!u) { $("#relay-err").textContent = T("relay_invalid"); return; } const l = appRelays(); if (!l.includes(u)) st.settings.relays = [...l, u]; saveSettings(); refresh(); },
  rmrelay(el) { st.settings.relays = appRelays().filter(u => u !== el.dataset.x); saveSettings(); closeLayer(); refresh(); },
  resetrelays() { st.settings.relays = null; saveSettings(); refresh(); },
  restoreask(el) { const t = trashCache.find(x => x.id === el.dataset.x); confirmDlg(T("restore_title", t.d), T("restore_body"), T("restore"), () => run("restore", { id: t.id }).then(render)); },
  async rmtrash(el) { await DB.del(el.dataset.x); await loadTrash(); render(); },
  cleartrash() { confirmDlg(T("trash_clear"), T("trash_clear_body"), T("trash_clear"), async () => { await DB.clear(); await loadTrash(); render(); }, true); },
  async evshare(el) { const u = el.dataset.x; try { if (navigator.share) await navigator.share({ url: u }); else { await navigator.clipboard.writeText(u); toast(T("copied_ok")); } } catch {} },
  async copytext(el) { try { await navigator.clipboard.writeText(el.dataset.x); toast(T("copied_ok")); } catch { toast(el.dataset.x, 6000); } },
  async install() { const p = st.install; if (!p) return; st.install = null; p.prompt(); try { await p.userChoice; } catch {} render(); },
};
// Mantener pulsado un dato o carpeta: modo selección con ese elemento marcado
let pressT = null, pressed = false;
document.addEventListener("pointerdown", ev => {
  pressed = false;
  const el = ev.target.closest("[data-keys]"); if (!el || st.sel) return;
  pressT = setTimeout(() => { pressed = true; st.sel = new Set(JSON.parse(el.dataset.keys)); render(); navigator.vibrate?.(20); }, 500);
});
for (const t of ["pointerup", "pointercancel", "pointermove"]) document.addEventListener(t, ev => { if (t === "pointermove" && Math.abs(ev.movementX) + Math.abs(ev.movementY) < 4) return; clearTimeout(pressT); });
document.addEventListener("contextmenu", ev => { if (ev.target.closest("[data-keys]")) ev.preventDefault(); });
// Enlaces que además copian algo (Obtainium: el enlace del repositorio)
document.addEventListener("click", ev => { const a = ev.target.closest("[data-copylink]"); if (a) navigator.clipboard?.writeText(a.dataset.copylink).then(() => toast(T("about_link_copied")), () => {}); }, true);
document.addEventListener("click", ev => {
  if (pressed) { pressed = false; ev.preventDefault(); return; }
  const el = ev.target.closest("[data-a]"); if (!el) return;
  const f = ACT[el.dataset.a]; if (!f) return;
  if (el.dataset.a !== "shade" && el.dataset.a !== "setactive") ev.preventDefault();
  // TAN-016: en dos columnas, lo de la izquierda manda sobre la derecha: abrir algo la cambia (no apila otra);
  // cualquier otra cosa (filtros, volver…) cierra antes la de la derecha
  if (el.closest(".plist") && splitOn()) {
    const leave = then => dirty() ? askDiscard(then) : then();
    if (el.dataset.a === "go") return leave(() => { st.route[st.route.length - 1] = JSON.parse(el.dataset.x); st.draft = null; st.edit = null; hist(() => history.replaceState({ n: st.route.length }, "")); render(); $(".pdetail")?.scrollTo?.(0, 0); });
    return leave(() => {
      st.route.pop(); st.draft = null; st.edit = null; layerBack = true; history.back();
      if (el.dataset.a === "back") layerQ.push(() => back()); else f(el, ev);
      render();
    });
  }
  f(el, ev);
});
document.addEventListener("input", ev => {
  const k = ev.target.dataset?.in; if (!k) return;
  if (k === "q") { st.q = ev.target.value; render(); }
  if (k === "edit") { st.edit.text = ev.target.value; st.edit.err = ""; }
  if (k === "aq") { cur().q = ev.target.value; render(); }
});
document.addEventListener("focusout", ev => { if (ev.target.id === "edit-ta" && st.rpend) setTimeout(() => document.activeElement?.id !== "edit-ta" && st.rpend && render(), 0); });
document.addEventListener("input", ev => {
  if (ev.target.id === "pk-q" && st.pk) { st.pk.q = ev.target.value; pickBody(); }
});
// Volver a subir desde un archivo: se lee aquí, en el navegador; solo eventos firmados por esta cuenta que verifican
document.addEventListener("change", async ev => {
  if (ev.target.id !== "imp-f" || !ev.target.files?.[0]) return;
  const text = await ev.target.files[0].text(), r = parseImport(text, acc().pubkey);
  if (!r.events.length) { $("#imp-err").textContent = T("imp_none"); return; }
  const sn = snap();
  st.imp = { ...r, chosen: new Set(sn.relays.filter(x => sn.reached.has(x))) }; importSheet();
});
document.addEventListener("keydown", ev => {
  if (ev.key === "Enter" && ev.target.id === "sa-q") { ACT.sago(); return; }
  if (ev.key === "Escape" && $("#layer").innerHTML) { st.pk = null; st.grp = null; st.imp = null; pendingOk = null; closeLayer(); }
  // TAN-013: el tabulador no sale del diálogo
  else if (ev.key === "Tab" && $("#layer").innerHTML) {
    const b = $("#layer [role=dialog]"), f = [...b.querySelectorAll("button,a[href],input,textarea,select,[tabindex]:not([tabindex='-1'])")].filter(x => !x.disabled && x.offsetParent !== null);
    if (!f.length) { ev.preventDefault(); b.focus(); }
    else if (ev.shiftKey && (document.activeElement === f[0] || document.activeElement === b)) { ev.preventDefault(); f.at(-1).focus(); }
    else if (!ev.shiftKey && document.activeElement === f.at(-1)) { ev.preventDefault(); f[0].focus(); }
    else if (!b.contains(document.activeElement)) { ev.preventDefault(); f[0].focus(); }
  }
  else if (ev.key === "Escape" && st.sel) { st.sel = null; render(); }
  if (ev.key === "Enter" && ev.target.id === "bunker-in") loginBunker();
  if (ev.key === "Enter" && ev.target.id === "npub-in") loginNpub();
  if (ev.key === "Enter" && ev.target.id === "relay-in") ACT.addrelay();
});
matchMedia("(prefers-color-scheme: dark)").addEventListener?.("change", () => st.settings.theme === "system" && render());
addEventListener("beforeinstallprompt", e => { e.preventDefault(); st.install = e; render(); });

// ---------- Arranque ----------
(async function start() {
  lang = pickLang();
  if ("serviceWorker" in navigator && location.protocol === "https:") navigator.serviceWorker.register("sw.js").catch(() => {});
  // Limpieza: restos de la versión anterior y cualquier resultado que viniera en la dirección.
  LEGACY.forEach(k => LS.del(k));
  if (location.search) history.replaceState(null, "", location.pathname);
  // Cuentas de Amber de la versión anterior (sin conexión NIP-46): hay que volver a añadirlas.
  if (st.accounts.some(a => a.method === "amber" && !a.bp)) setTimeout(() => toast(T("amber_readd"), 7000), 600);
  loadTrash().then(render);
  render();
  if (!st.accounts.length) return;
  loadProfiles();
  if (acc()) refresh();
})();
