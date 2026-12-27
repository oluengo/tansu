// TAN-017: fuera del HTML para poder usar una CSP sin código en línea
document.addEventListener("error", e => { if (e.target?.tagName === "IMG" && e.target.hasAttribute("data-rm")) e.target.remove(); }, true);
(() => {
  const L = (navigator.language || "es").slice(0, 2), lang = ["es", "ca", "en"].includes(L) ? L : "en";
  const S = {
    es: { lead: "evento de Nostr", loading: "Buscando en los relés…", none: "No se ha encontrado en los relés del enlace.", bad: "Enlace no válido.", open: "Abrir en una app de Nostr", copy: "Copiar", copied: "Copiado", sig: "firma", ok: "válida", from: "Leído de %d relés", reply: "En respuesta a", profile: "Perfil", kind: "kind %d", reaction: "Reacción", repost: "Repost", zap: "Zap de %s sats", article: "Artículo", media: "Foto, vídeo o archivo", note: "Nota", share: "Compartir", web: "Web", ln: "Lightning", relays: "Relés que usa", rw: "lee y escribe", r: "lee", w: "escribe", pdate: "Perfil del %s", sigok: "firma comprobada", lic: "Licencia MIT", src: "Código" },
    ca: { lead: "esdeveniment de Nostr", loading: "Cercant als relays…", none: "No s'ha trobat als relays de l'enllaç.", bad: "Enllaç no vàlid.", open: "Obre en una app de Nostr", copy: "Copia", copied: "Copiat", sig: "signatura", ok: "vàlida", from: "Llegit de %d relays", reply: "En resposta a", profile: "Perfil", kind: "kind %d", reaction: "Reacció", repost: "Repost", zap: "Zap de %s sats", article: "Article", media: "Foto, vídeo o fitxer", note: "Nota", share: "Comparteix", web: "Web", ln: "Lightning", relays: "Relés que fa servir", rw: "llegeix i escriu", r: "llegeix", w: "escriu", pdate: "Perfil del %s", sigok: "signatura comprovada", lic: "Llicència MIT", src: "Codi" },
    en: { lead: "Nostr event", loading: "Looking on the relays…", none: "Not found on the link's relays.", bad: "Not a valid link.", open: "Open in a Nostr app", copy: "Copy", copied: "Copied", sig: "signature", ok: "valid", from: "Read from %d relays", reply: "Replying to", profile: "Profile", kind: "kind %d", reaction: "Reaction", repost: "Repost", zap: "Zap of %s sats", article: "Article", media: "Photo, video or file", note: "Note", share: "Share", web: "Website", ln: "Lightning", relays: "Relays they use", rw: "reads and writes", r: "reads", w: "writes", pdate: "Profile from %s", sigok: "signature checked", lic: "MIT license", src: "Code" },
  }[lang];
  document.documentElement.lang = lang;
  const $ = s => document.querySelector(s), esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const N = window.TansuNostr, DEF = ["wss://relay.damus.io", "wss://nos.lol", "wss://relay.primal.net"], IDX = ["wss://purplepag.es"];
  $("#lead").textContent = S.lead; $("#lic").textContent = S.lic; $("#src").textContent = S.src;
  const IC = { open: '<path d="M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"/>', copy: '<rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15V5a1 1 0 0 1 1-1h10"/>',
    share: '<circle cx="18" cy="5" r="2.5"/><circle cx="6" cy="12" r="2.5"/><circle cx="18" cy="19" r="2.5"/><path d="m8.2 10.8 7.6-4.4M8.2 13.2l7.6 4.4"/>', link: '<path d="M10 13a5 5 0 0 0 7.5.5l3-3a5 5 0 0 0-7-7l-1.7 1.7"/><path d="M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.7-1.7"/>',
    zap: '<path d="M13 2 4 14h7l-1 8 9-12h-7z"/>', relay: '<rect x="3" y="4" width="18" height="7" rx="2"/><rect x="3" y="13" width="18" height="7" rx="2"/><path d="M7 7.5h.01M7 16.5h.01"/>' };
  const ic = n => `<svg class="i" viewBox="0 0 24 24" aria-hidden="true">${IC[n]}</svg>`;
  /** Botones solo con icono (el nombre, al pasar por encima o con el lector de pantalla). */
  const icons = (openHref, copyText, copyLabel) => `<div class="ics"><a class="ib" href="${esc(openHref)}" title="${esc(S.open)}" aria-label="${esc(S.open)}">${ic("open")}</a><button class="ib" id="cp" data-x="${esc(copyText)}" title="${esc(copyLabel)}" aria-label="${esc(copyLabel)}">${ic("copy")}</button><button class="ib" id="sh" title="${esc(S.share)}" aria-label="${esc(S.share)}">${ic("share")}</button></div>`;
  const wire = () => {
    $("#cp").onclick = async () => { try { await navigator.clipboard.writeText($("#cp").dataset.x); $("#cp").title = S.copied; $("#cp").style.color = "var(--ok)"; } catch {} };
    $("#sh").onclick = async () => { try { if (navigator.share) await navigator.share({ url: location.href }); else { await navigator.clipboard.writeText(location.href); $("#sh").style.color = "var(--ok)"; } } catch {} };
  };
  const out = h => { $("#out").innerHTML = h; };
  const code = decodeURIComponent(location.hash.slice(1)).replace(/^nostr:/, "").trim(), d = N.decodeCode(code);
  if (!d || !["nevent", "naddr", "nprofile", "note", "npub"].includes(d.type)) return out(`<p class="bad">${S.bad}</p>`);
  const hints = (d.data.relays || []).filter(r => /^wss:\/\//.test(r)).slice(0, 5), relays = [...new Set([...hints, ...DEF, ...(d.type === "nprofile" || d.type === "npub" ? IDX : [])])];
  const filter = d.type === "nevent" ? { ids: [d.data.id] } : d.type === "note" ? { ids: [d.data] } : d.type === "naddr" ? { kinds: [d.data.kind], authors: [d.data.pubkey], "#d": [d.data.identifier] } : { kinds: [0], authors: [d.type === "npub" ? d.data : d.data.pubkey] };
  const fmt = (t, ...a) => { let i = 0; return t.replace(/%[sd]/g, () => a[i++]); };
  (async () => {
    out(`<div class="spin"></div><p class="m" style="text-align:center">${S.loading}</p>`);
    const each = await N.queryEach(relays, [filter], 7000);
    const all = each.flatMap(r => r.events.map(e => ({ e, url: r.url }))).filter(x => N.verify(x.e));
    if (!all.length) return out(`<p>${S.none}</p><div class="btns"><a class="btn p" href="nostr:${esc(code)}">${S.open}</a></div>`);
    const e = all.map(x => x.e).sort((a, b) => b.created_at - a.created_at)[0], found = new Set(all.filter(x => x.e.id === e.id).map(x => x.url));
    let prof = {}; if (e.kind === 0) { try { prof = JSON.parse(e.content); } catch {} }
    else { const p = (await N.query([...IDX, ...relays], [{ kinds: [0], authors: [e.pubkey] }], 5000)).filter(x => N.verify(x)).sort((a, b) => b.created_at - a.created_at)[0]; try { prof = JSON.parse(p?.content || "{}"); } catch {} }
    const name = (prof.display_name || prof.name || "").trim() || N.npub(e.pubkey).slice(0, 14) + "…";
    let nip05 = "";
    const m = /^([^@\s]+)@([a-z0-9.-]+\.[a-z]{2,})$/i.exec(prof.nip05 || "");
    if (m) { try { const j = await (await fetch(`https://${m[2]}/.well-known/nostr.json?name=${encodeURIComponent(m[1])}`, { credentials: "omit", referrerPolicy: "no-referrer" })).json(); if (j?.names?.[m[1]] === e.pubkey) nip05 = prof.nip05.replace(/^_@/, ""); } catch {} }
    // La foto encima de la inicial: si no carga, se queda la inicial
    const avh = () => `<span class="av">${esc(name.slice(0, 1).toUpperCase())}${/^https:\/\//.test(prof.picture || "") ? `<img src="${esc(encodeURI(prof.picture))}" alt="" referrerpolicy="no-referrer" data-rm>` : ""}</span>`;
    const tg = n => e.tags.find(t => t[0] === n)?.[1];
    const when = new Date(e.created_at * 1000).toLocaleString(lang, { dateStyle: "medium", timeStyle: "short" });
    const label = { 0: S.profile, 1: S.note, 6: S.repost, 16: S.repost, 7: S.reaction, 30023: S.article, 1063: S.media, 20: S.media, 21: S.media, 22: S.media }[e.kind] || (e.kind === 9735 ? fmt(S.zap, (() => { try { return Math.floor(+JSON.parse(tg("description")).tags.find(t => t[0] === "amount")[1] / 1000).toLocaleString(lang); } catch { return "?"; } })()) : fmt(S.kind, e.kind));
    let body = "";
    if (e.kind === 0) body = `<div class="body">${esc(prof.about || "")}</div>`;
    else if (e.kind === 30023) body = `<h2>${esc(tg("title") || "")}</h2>${tg("summary") ? `<p class="m">${esc(tg("summary"))}</p>` : ""}<div class="body">${esc(e.content)}</div>`;
    else if (e.kind === 7) body = `<div class="body">${esc(!e.content || e.content === "+" ? "♥\uFE0E" : e.content)}</div>`;
    else if (e.kind === 6) { let o = null; try { o = JSON.parse(e.content); } catch {} body = o ? `<div class="quote">${esc(String(o.content || "").slice(0, 600))}</div>` : ""; }
    else if (e.kind === 9735) { let z = {}; try { z = JSON.parse(tg("description")); } catch {} body = z.content ? `<div class="body">${esc(z.content)}</div>` : ""; }
    else body = `<div class="body">${esc(e.content)}</div>`;
    const client = tg("client");
    const npub = N.npub(e.pubkey), str = v => typeof v === "string" ? v.trim() : "";
    if (e.kind === 0) {
      // Perfil en tarjeta: portada, foto, nombre, NIP-05, npub, descripción, web, Lightning y los relés que usa (NIP-65)
      // TAN-011: la portada en <img src>, nunca dentro de un estilo
      const ban = /^https:\/\//i.test(str(prof.banner)) ? `<img src="${esc(encodeURI(str(prof.banner)))}" alt="" referrerpolicy="no-referrer" data-rm>` : "";
      const w0 = str(prof.website), web = /^https?:\/\//i.test(w0) ? w0 : /^[a-z0-9.-]+\.[a-z]{2,}(\/\S*)?$/i.test(w0) ? "https://" + w0 : "";
      let rl = [];
      try {
        const r = (await N.query([...IDX, ...relays], [{ kinds: [10002], authors: [e.pubkey], limit: 3 }], 5000)).filter(x => x.pubkey === e.pubkey && N.verify(x)).sort((a, b) => b.created_at - a.created_at)[0];
        const m2 = new Map(); for (const t of r?.tags || []) if (t[0] === "r" && /^wss?:\/\//i.test(t[1] || "")) { const u = t[1].trim().replace(/\/+$/, ""), o = m2.get(u) || { u, r: false, w: false }; if (t[2] === "read") o.r = true; else if (t[2] === "write") o.w = true; else o.r = o.w = true; m2.set(u, o); }
        rl = [...m2.values()].slice(0, 30);
      } catch {}
      $("#out").className = "card pc";
      out(`<div class="ban">${ban}</div><div class="pb"><div class="wtop">${avh()}${icons("nostr:" + npub, npub, S.copy + " npub")}</div>
        <div class="n">${esc(name)}</div><div class="m">${nip05 ? esc(nip05) + " ✓ · " : ""}<span style="font-family:ui-monospace,monospace">${esc(npub.slice(0, 12))}…${esc(npub.slice(-4))}</span></div>
        ${str(prof.about) ? `<div class="body" style="font-size:15px">${esc(str(prof.about))}</div>` : ""}
        ${web ? `<div class="kv">${ic("link")} <a href="${esc(web)}" target="_blank" rel="noopener nofollow">${esc(web.replace(/^https?:\/\//, "").replace(/\/$/, ""))}</a></div>` : ""}
        ${str(prof.lud16) ? `<div class="kv">${ic("zap")} <span>${esc(str(prof.lud16))}</span></div>` : ""}
        ${rl.length ? `<div class="sec">${esc(S.relays)}</div><div class="rls">${rl.map(x => `<div class="rl">${ic("relay")}<span class="u">${esc(x.u)}</span><span>${esc(x.r && x.w ? S.rw : x.w ? S.w : S.r)}</span></div>`).join("")}</div>` : ""}
        <div class="m" style="margin-top:12px">${fmt(S.pdate, new Date(e.created_at * 1000).toLocaleDateString(lang))} · <span class="ok">${esc(S.sigok)}</span></div></div>`);
      wire(); document.title = `${name} · Tansu`; return;
    }
    out(`<div class="au">${avh()}<div style="flex:1;min-width:0"><div class="n">${esc(name)}</div><div class="m">${nip05 ? esc(nip05) + " ✓ · " : ""}${esc(npub.slice(0, 16))}…</div></div>${icons("nostr:" + code, code, S.copy + " " + d.type)}</div>
      ${body}
      <div class="m">${esc(label)} · ${esc(when)}${client ? " · " + esc(client) : ""}</div>
      <div class="m">${fmt(S.from, found.size)}: ${esc([...found].map(u => u.replace(/^wss:\/\//, "").replace(/\/$/, "")).join(", "))} · ${S.sig} <span class="ok">✓ ${S.ok}</span></div>`);
    wire();
    document.title = `${name} · Tansu`;
  })();
})();
