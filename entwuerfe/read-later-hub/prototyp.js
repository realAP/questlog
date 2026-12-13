// Klickbarer Prototyp für Hub und Read Later. Alles läuft im Browser, nichts wird gespeichert.
// Ein Zustand, eine render()-Funktion; Klicks laufen über data-act, Eingaben über data-input.
ICONS.minus = '<path d="M5 12h14"/>';
ICONS.tag = '<path d="M3.5 12.2V4.5a1 1 0 0 1 1-1h7.7l8.3 8.3a1 1 0 0 1 0 1.4l-7.3 7.3a1 1 0 0 1-1.4 0z"/><circle cx="8" cy="8" r="1.4"/>';
ICONS.trash = '<path d="M4.5 7h15M9.5 7V4.8a.8.8 0 0 1 .8-.8h3.4a.8.8 0 0 1 .8.8V7M6.5 7l.8 12.2a1 1 0 0 0 1 .8h7.4a1 1 0 0 0 1-.8L17.5 7M10 11v5.5M14 11v5.5"/>';
ICONS.x = '<path d="M6 6l12 12M18 6L6 18"/>';
const ico = (n, cls = '') => `<svg class="i ${cls}" viewBox="0 0 24 24">${ICONS[n] || ''}</svg>`;

// ---------- Daten ----------
const SEED = [
  ['Warum wir unsere Queue zurück nach Postgres geholt haben', 'https://blog.fastqueue.dev/queue-postgres', 0, { tags: ['Postgres', 'Architektur'], cat: 'Technik', hn: 214, min: 12 }],
  ['The hidden cost of feature flags', 'https://martinsnotes.io/feature-flags', 1, { tags: ['Architektur'], cat: 'Technik', urgent: true, hn: 88, min: 9 }],
  ['Spring Modulith in 20 Minuten', 'https://youtube.com/watch?v=modulith20', 2, { tags: ['Spring', 'Architektur'], cat: 'Technik', min: 20 }],
  ['A gentle guide to CRDTs', 'https://crdt-notes.org/guide', 4, { tags: ['Verteilte Systeme'], cat: 'Technik', hn: 132, min: 25 }],
  ['Wie ADHS das Zeitgefühl verändert', 'https://wissen.example.de/adhs-zeit', 6, { tags: ['Gesundheit'], cat: 'Gesundheit', urgent: true, min: 7 }],
  ['Building a tiny search engine in Rust', 'https://youtube.com/watch?v=rustsearch', 8, { tags: ['Rust'], cat: 'Technik', hn: 41, min: 34 }],
  ['Postgres 18: what is new for developers', 'https://pgblog.dev/pg18', 12, { tags: ['Postgres'], cat: 'Technik', min: 15 }],
  ['Event Sourcing ohne Framework', 'https://dev.example.de/event-sourcing', 18, { min: 11 }],
  ['Designing calm technology', 'https://calmtech.example.com/essay', 23, { tags: ['Design'], cat: 'Design', hn: 302, min: 14 }],
  ['Notes on Raft', 'https://raft.example.org/notes', 45, { tags: ['Verteilte Systeme'], cat: 'Technik', archived: true, min: 18 }],
  ['Rewriting our CLI in Go', 'https://cli.example.com/go', 52, { archived: true, hn: 19, min: 8 }],
  ['Understanding Postgres VACUUM', 'https://pgblog.dev/vacuum', 20, { tags: ['Postgres'], cat: 'Technik', read: true, hn: 64, min: 12 }],
];
const STD_MIN = { doc: 10, play: 20 }; // Standard-Lesedauer, solange die Anreicherung fehlt
let nextId = 1;
function makeItem(title, url, days, extra = {}) {
  const type = /youtu/.test(url) ? 'play' : 'doc';
  return { id: nextId++, title, url, norm: normalize(url), host: hostOf(url), type, days, min: STD_MIN[type], read: false, readMin: null, remind: 'Nie', tags: [], cat: null, ...extra };
}

// ---------- Hilfen ----------
function hostOf(url) { try { return new URL(withScheme(url)).hostname.replace(/^www\.|^m\./, ''); } catch { return url; } }
function withScheme(url) { return /^https?:\/\//i.test(url) ? url : 'https://' + url; }
// Normalisierte URL für die Duplikaterkennung (Vorschlag aus #58)
function normalize(raw) {
  let u; try { u = new URL(withScheme(raw.trim())); } catch { return raw.trim().toLowerCase(); }
  let host = u.hostname.toLowerCase().replace(/^www\.|^m\./, '');
  let path = u.pathname.replace(/\/+$/, '');
  if (host === 'youtu.be') { u.searchParams.set('v', path.slice(1)); host = 'youtube.com'; path = '/watch'; }
  if (host === 'youtube.com' && path.startsWith('/shorts/')) { u.searchParams.set('v', path.slice(8)); path = '/watch'; }
  [...u.searchParams.keys()].forEach(k => { if (/^utm_|^fbclid$|^ref$|^si$/.test(k)) u.searchParams.delete(k); });
  const q = u.searchParams.toString();
  return host + path + (q ? '?' + q : '');
}
function age(d) { return d === 0 ? 'heute' : d === 1 ? 'gestern' : d < 7 ? `vor ${d} Tagen` : d < 14 ? 'vor 1 Woche' : `vor ${Math.floor(d / 7)} Wochen`; }
function fmtMin(m) { return m < 60 ? `${m} Min` : m % 60 === 0 ? `${m / 60} Std` : `${Math.floor(m / 60)} Std ${m % 60} Min`; }
function fmtLong(m) { return m === 60 ? 'eine Stunde' : m < 60 ? `${m} Minuten` : m % 60 === 0 ? `${m / 60} Stunden` : fmtMin(m); }
const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

// ---------- Zustand ----------
let S;
function reset() {
  nextId = 1;
  const keep = S ? { v: S.v, device: S.device, pick: S.pick, catV: S.catV } : { v: { hub: 'A', list: 'A', detail: 'A', read: 'A' }, device: 'phone', pick: true, catV: 'A' };
  S = {
    ...keep,
    items: SEED.map(([t, u, d, x]) => makeItem(t, u, d, x)),
    view: 'hub', sort: 'new', archive: false, cur: null, from: 'list',
    sheet: null, moment: false, toast: null, leaving: null,
    t: { budget: 60, readMin: 15 }, custom: {}, inputs: { link: '', topic: '', q: '', tag: '', rename: '' }, filter: null, newTags: [], newCat: null, cats: [...CATS0], editTag: null,
    read: { step: 1, picks: [], idx: 0, shuffle: 0, done: [] },
    timers: {},
  };
}
// Auswahl des Users: Hub C, Liste A, Detail B, ohne Dringend, Erinnern, Lesezeit und Lesemodus
const PICKED = { hub: 'C', list: 'A', detail: 'B', read: 'A' };
const items = () => S.items.filter(i => !i.read && !i.archived);
const byId = id => S.items.find(i => i.id === Number(id));
function sorted(list) {
  const l = [...list];
  return S.sort === 'urgent' ? l.sort((a, b) => (b.urgent ? 1 : 0) - (a.urgent ? 1 : 0) || a.days - b.days) : l.sort((a, b) => a.days - b.days);
}
// Suche nach Titel (nur im Auswahl-Modus): Groß-/Kleinschreibung egal, alle Wörter müssen vorkommen
const matches = it => { const q = S.inputs.q.trim().toLowerCase(); return !q || q.split(/\s+/).every(w => (it.title || '').toLowerCase().includes(w)); };
// Kategorien: A = freie Tags (mehrere pro Eintrag), B = eine Kategorie aus fester Liste
const CATS0 = ['Technik', 'Gesundheit', 'Design', 'Wissen', 'Sonstiges'];
const labelsOf = it => S.catV === 'A' ? it.tags : (it.cat ? [it.cat] : []);
const hasFilter = it => !S.filter || labelsOf(it).includes(S.filter);
function allTags() { const c = {}; S.items.forEach(i => i.tags.forEach(t => { c[t] = (c[t] || 0) + 1; })); return Object.keys(c).sort((a, b) => c[b] - c[a] || a.localeCompare(b)); }
function tagCounts(base) { // Zählt in der aktuellen Grundmenge, zeigt nur, was vorkommt
  const c = {}; base.forEach(i => labelsOf(i).forEach(t => { c[t] = (c[t] || 0) + 1; }));
  const keys = Object.keys(c).sort((a, b) => c[b] - c[a] || a.localeCompare(b));
  if (S.filter && !keys.includes(S.filter)) keys.unshift(S.filter);
  return [keys, c];
}
// Idee 2: Tag-Knopf im Suchfeld öffnet ein Sheet, der aktive Filter steht als Pille mit ✕ unter der Suche
function filterRow() {
  return S.filter ? `<div class="chips wrap" style="margin:4px 0 6px"><span class="chip on" data-act="filter" data-v="">${esc(S.filter)}${ico('x')}</span></div>` : '';
}
// Mit Suchbegriff findet die Suche alles: ungelesen, gelesen und archiviert
const searching = () => S.pick && S.inputs.q.trim() !== '';
const baseItems = () => searching() ? S.items.filter(i => !i.loading && matches(i)) : (S.archive ? S.items.filter(i => i.archived && !i.read) : items());
const listItems = () => sorted(baseItems().filter(i => !S.pick || hasFilter(i)));
function searchField() {
  return `<div class="fieldwrap sw" style="margin:14px 0 6px">${ico('search')}<input class="field" type="search" data-input="q" placeholder="Titel suchen" autocomplete="off" value="${esc(S.inputs.q)}"><span class="tagbtn ${S.filter ? 'on' : ''}" data-act="filterSheet" title="Nach Tag filtern">${ico('tag')}</span></div>`;
}

// Vorschläge: Dringendes zuerst, dann das Älteste; so viele, wie ins Budget passen, höchstens fünf.
function pick() {
  const topic = S.inputs.topic.trim().toLowerCase();
  let pool = items().filter(i => !topic || i.title.toLowerCase().includes(topic) || i.host.includes(topic));
  pool.sort((a, b) => (b.urgent ? 1 : 0) - (a.urgent ? 1 : 0) || b.days - a.days);
  if (S.read.shuffle) { // „Andere Vorschläge“: die bisherigen nach hinten, Rest gemischt
    const prev = new Set(S.read.picks);
    pool = [...pool.filter(i => !prev.has(i.id)).sort(() => Math.random() - .5), ...pool.filter(i => prev.has(i.id))];
  }
  const out = []; let sum = 0;
  for (const it of pool) { if (out.length >= 5) break; if (sum + it.min <= S.t.budget) { out.push(it.id); sum += it.min; } }
  S.read.picks = out; S.read.idx = 0; S.read.done = [];
}

// ---------- Bausteine ----------
function meta(it, opts = {}) {
  const p = [`<span class="tag">${ico(it.type)}${esc(it.host)}</span>`, `<span class="tag">${age(it.days)}</span>`];
  if (S.pick && it.read) p.push(`<span class="tag">${ico('check')}Gelesen</span>`);
  else if (S.pick && it.archived) p.push(`<span class="tag">${ico('archive')}Archiv</span>`);
  if (S.pick && labelsOf(it).length) p.push(`<span class="tag">${ico('tag')}${labelsOf(it).map(esc).join(', ')}</span>`);
  if (it.urgent && !S.pick) p.push(`<span class="tag urgent">${ico('flag')}Dringend</span>`);
  if (it.hn && !opts.noHn) p.push(`<span class="tag">${ico('chat')}${it.hn}</span>`);
  if (it.remind !== 'Nie' && !opts.noHn && !S.pick) p.push(`<span class="tag">${ico('bell')}${it.remind}</span>`);
  return p.join('<span class="tag qu">·</span>');
}
const titleOf = it => it.loading ? `<span class="loading">Titel wird geladen …</span>` : esc(it.title);
function bar(label, act, right = '') {
  return `<div class="bar"><span class="navtxt" data-act="${act}">${ico('back')}${label}</span>${right}</div>`;
}
function timeChoice(key, presets) {
  const val = S.t[key];
  if (S.custom[key]) {
    return `<div class="stepper"><span class="iconbtn" data-act="tstep" data-k="${key}" data-d="-1">${ico('minus')}</span><b class="tn">${fmtMin(val)}</b><span class="iconbtn" data-act="tstep" data-k="${key}" data-d="1">${ico('plus')}</span><span class="vor" data-act="tpre" data-k="${key}">Vorgaben</span></div>`;
  }
  return `<div class="seg">${presets.map(p => `<span data-act="tset" data-k="${key}" data-v="${p}" class="${p === val ? 'on' : ''}">${fmtMin(p)}</span>`).join('')}<span data-act="tcustom" data-k="${key}">Andere</span></div>`;
}
const BUDGETS = [15, 30, 60], READS = [5, 15, 30], STEP = { budget: 15, readMin: 5 };
function linkField(autofocus) {
  return `<div class="fieldwrap">${ico('link')}<input class="field" data-input="link" data-enter="save" placeholder="Link einfügen" inputmode="url" autocomplete="off" value="${esc(S.inputs.link)}"${autofocus ? ' data-autofocus' : ''}></div>`;
}
function topicField() {
  return `<div class="fieldwrap">${ico('search')}<input class="field" data-input="topic" data-enter="suggest" placeholder="Thema (optional)" autocomplete="off" value="${esc(S.inputs.topic)}"></div>`;
}

// ---------- Hub ----------
function hub() {
  const n = items().length, v = S.v.hub, desk = S.device === 'desk';
  const head = `<p class="date" style="margin:${desk ? 0 : '12px 0 0'}">Sonntag, 29. November</p><h1 class="h1" style="margin-bottom:${desk ? 28 : 0}px">Questlog</h1>`;
  const apps = [['basket', 'Haushalt', 2, 'Quests warten', 'house'], ['book', 'Read Later', n, 'ungelesen', 'goList']];
  let body;
  if (v === 'A') {
    body = desk
      ? `<div class="gridA">${apps.map(([i, t, c, s, a]) => `<a class="ka" data-act="${a}"><span class="appicon big">${ico(i)}</span><b style="margin-top:18px">${t}</b><span class="s">${c} ${s}</span></a>`).join('')}</div>`
      : `<div style="display:flex;flex-direction:column;gap:12px;margin-top:22px">${apps.map(([i, t, c, s, a]) => `<a class="ka" data-act="${a}"><span class="appicon">${ico(i)}</span><div><b>${t}</b><span class="s">${c} ${s}</span></div>${ico('back', 'go')}</a>`).join('')}</div>`;
  } else if (v === 'B') {
    body = `<div class="tiles ${desk ? 'tilesD' : ''}" style="margin-top:${desk ? 0 : 22}px">${apps.map(([i, t, c, s, a]) => `<a class="tile" data-act="${a}"><span class="appicon">${ico(i)}</span><span class="num">${c}</span><b>${t}</b><span class="s">${s}</span></a>`).join('')}</div>`;
  } else {
    body = `<div class="grp ${desk ? 'grpD' : ''}" style="margin-top:${desk ? 0 : 22}px">${apps.map(([i, t, c, s, a]) => `<a data-act="${a}"><span class="appicon">${ico(i)}</span><div><b>${t}</b><small>${s}</small></div><span class="v"><span class="badge p">${c}</span>${ico('back', 'go')}</span></a>`).join('')}</div>`;
  }
  return desk ? `<div class="dwrap">${head}${body}</div>` : `<div class="scr">${head}${body}</div>`;
}

// ---------- Liste ----------
function rowA(it) {
  const leaving = S.leaving === it.id;
  return `<div class="ra row1 ${S.cur === it.id && S.device === 'desk' ? 'sel' : ''} ${leaving ? 'leaving' : ''}">
    ${it.read ? `<span class="check done">${ico('check')}</span>` : `<span class="check ${leaving ? 'pop' : ''}" data-act="quickRead" data-id="${it.id}">${ico('check')}</span>`}
    <div class="body" data-act="open" data-id="${it.id}"><b class="clamp2">${titleOf(it)}</b><div class="m">${meta(it)}</div></div></div>`;
}
function rowB(it) {
  return `<div class="swipe row1 ${S.leaving === it.id ? 'leaving' : ''}"><span class="act">${ico('check')}<br>Gelesen</span>
    <div class="rb ${S.cur === it.id && S.device === 'desk' ? 'selb' : ''}" ${S.leaving === it.id ? 'style="transform:translateX(-110px)"' : ''} data-swipe="${it.id}" data-act="open" data-id="${it.id}"><span class="ti">${ico(it.type)}</span><div><b class="clamp2">${titleOf(it)}</b><div class="m">${meta(it)}</div></div></div></div>`;
}
function rowC(it) {
  return `<div class="rc ${S.cur === it.id && S.device === 'desk' ? 'sel' : ''}" data-act="open" data-id="${it.id}">${ico(it.type, 'ti')}<div><b>${titleOf(it)}</b><div class="m">${meta(it, { noHn: true })}</div></div></div>`;
}
function emptyList() {
  if (S.pick && S.inputs.q.trim()) return `<div class="empty" style="margin-top:14px">Kein Titel passt zu „${esc(S.inputs.q.trim())}“${S.filter ? ` mit „${esc(S.filter)}“` : ''}.</div>`;
  if (S.pick && S.filter) return `<div class="empty" style="margin-top:14px">Nichts Ungelesenes mit „${esc(S.filter)}“.</div>`;
  return S.archive ? `<div class="empty" style="margin-top:14px">Im Archiv liegt nichts.</div>` : `<div class="empty" style="margin-top:14px">Alles gelesen. Neue Links kommen über ${S.pick ? '„Link einfügen“' : 'das Plus'} oder das Teilen-Menü.</div>`;
}
function list() {
  const v = S.v.list, its = listItems(), n = items().length;
  const backHub = S.archive ? bar('Read Later', 'closeArchive') : bar('Questlog', 'goHub', v === 'B' || S.pick ? '' : `<span class="iconbtn" data-act="addSheet">${ico('plus')}</span>`);
  const title = S.archive ? `<h1 class="h1">Archiv</h1><p class="count">${its.length} archiviert, lange nicht gelesen</p>` : `<h1 class="h1">Read Later</h1><p class="count">${n} ungelesen</p>`;
  const sortSeg = `<div class="seg small" style="margin:14px 0 4px"><span data-act="sort" data-v="new" class="${S.sort === 'new' ? 'on' : ''}">Neueste</span><span data-act="sort" data-v="urgent" class="${S.sort === 'urgent' ? 'on' : ''}">Dringend</span></div>`;
  const archiveLink = S.archive ? '' : `<div class="feet"><a class="foot" data-act="openArchive">${ico('archive')}Archiv · ${S.items.filter(i => i.archived && !i.read).length}</a>${S.pick ? `<a class="foot" data-act="openTags">${ico('tag')}${S.catV === 'A' ? 'Tags' : 'Kategorien'} verwalten</a>` : ''}</div>`;
  if (v === 'A') {
    const main = S.pick ? `<a class="btn primary" data-act="addSheet" style="margin-top:12px">${ico('plus')}Link einfügen</a>`
      : `<a class="btn primary" data-act="startRead" style="margin-top:12px">${ico('sparkle')}Was lese ich jetzt?</a>`;
    const countTxt = searching() ? `${its.length} Treffer in allen Einträgen${S.filter ? ` mit „${esc(S.filter)}“` : ''}` : S.filter ? `${its.length} von ${n} ungelesen mit „${esc(S.filter)}“` : null;
    const t2 = countTxt ? title.replace(/<p class="count">.*<\/p>/, `<p class="count">${countTxt}</p>`) : title;
    return `<div class="scr">${backHub}${t2}${S.pick ? searchField() + filterRow() : sortSeg}<div class="scroll">${its.map(rowA).join('') || emptyList()}${archiveLink}</div>
      ${S.archive ? '' : main}</div>`;
  }
  if (v === 'B') {
    return `<div class="scr">${backHub}${title.replace(/<p class="count">.*<\/p>/, '')}
      ${S.archive ? '' : `<div style="margin:14px 0 12px">${linkField()}</div>
      <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:12px">
        <a class="pill" data-act="startRead"><span class="dot">${ico('sparkle')}</span>Lesemodus</a>
        <span class="tag" style="font-size:15px" data-act="sort" data-v="${S.sort === 'new' ? 'urgent' : 'new'}">${ico('sort')}${S.sort === 'new' ? 'Neueste' : 'Dringend'}</span></div>`}
      <div class="scroll">${its.map(rowB).join('') || emptyList()}${archiveLink}</div></div>`;
  }
  const groups = S.archive ? [['Älter', its]] : [['Diese Woche', its.filter(i => i.days < 7)], ['Letzte Woche', its.filter(i => i.days >= 7 && i.days < 14)], ['Älter', its.filter(i => i.days >= 14)]];
  return `<div class="scr">${backHub}<div class="scroll">${title}
    ${S.archive || !n ? '' : `<div class="start" style="margin-top:14px"><p>Wie viel Zeit hast du?</p><div class="seg">${BUDGETS.map(b => `<span data-act="quickBudget" data-v="${b}">${fmtMin(b)}</span>`).join('')}<span data-act="startRead">Andere</span></div></div>`}
    ${groups.filter(g => g[1].length).map(([h, l]) => `<p class="sec">${h}</p>${l.map(rowC).join('')}`).join('') || emptyList()}${archiveLink}</div></div>`;
}

// ---------- Tags verwalten ----------
const labelNames = () => S.catV === 'A' ? allTags() : S.cats;
const usage = name => S.items.filter(i => labelsOf(i).includes(name)).length;
function tagsPage() {
  const A_ = S.catV === 'A', names = labelNames(), desk = S.device === 'desk';
  return `<div class="scr">${desk ? '' : bar('Read Later', 'closeTags')}<div class="scroll">
    <h1 class="h1">${A_ ? 'Tags' : 'Kategorien'}</h1><p class="count">${names.length} ${A_ ? 'Tags' : 'Kategorien'}</p>
    <p class="q15" style="margin:14px 0">${A_ ? 'Papierkorb fragt nach und löscht dann. Antippen zum Umbenennen. Benennst du einen Tag wie einen anderen, werden beide zusammengeführt.' : 'Papierkorb fragt nach und löscht dann. Antippen zum Umbenennen. Gleicher Name wie eine andere Kategorie führt beide zusammen.'}</p>
    <div class="grp tagl">${names.map(t => S.confirmDel === t
      ? `<div class="confirm"><span class="ct">„${esc(t)}“ löschen?<small>${usage(t) ? `Wird bei ${usage(t)} ${usage(t) === 1 ? 'Eintrag' : 'Einträgen'} entfernt.` : 'Wird von keinem Eintrag benutzt.'}</small></span><span class="cbtn" data-act="confirmCancel">Abbrechen</span><span class="cbtn danger" data-act="labelDelete" data-v="${esc(t)}">Löschen</span></div>`
      : `<div data-act="tagEdit" data-v="${esc(t)}">${ico('tag', 'lead')}${esc(t)}<span class="v">${usage(t)}</span><span class="del" data-act="confirmAsk" data-v="${esc(t)}" title="Löschen">${ico('trash')}</span></div>`).join('')}
    ${A_ ? '' : `<div data-act="tagEdit" data-v="" style="color:var(--p)">${ico('plus')}Kategorie hinzufügen</div>`}</div>
    ${desk ? `<a class="foot" data-act="closeTags">${ico('back')}Zurück zur Liste</a>` : ''}</div></div>`;
}

// ---------- Detail ----------
function labelBlock(it) {
  if (S.catV === 'A') {
    return `<div class="tagrow">${it.tags.map(t => `<span class="chip on sm" data-act="tagSheet">${esc(t)}</span>`).join('')}<span class="chip add sm" data-act="tagSheet">${ico('plus')}${it.tags.length ? 'Tag' : 'Tag hinzufügen'}</span></div>`;
  }
  return `<div class="grp" style="margin-top:16px"><div data-act="catSheet">${ico('tag', 'lead')}Kategorie<span class="v">${it.cat ? esc(it.cat) : 'Keine'}${ico('back', 'go')}</span></div></div>`;
}
function detail() {
  const it = byId(S.cur); if (!it) return '';
  const v = S.v.detail, desk = S.device === 'desk';
  const back = desk ? '' : bar(S.from === 'read' ? 'Lesemodus' : 'Read Later', 'back', v === 'C' ? `<span class="mu" style="font-size:17px" data-act="moreSheet">Mehr</span>` : '');
  const kind = `<p class="tag" style="margin-top:8px">${ico(it.type)}${it.type === 'play' ? 'Video' : 'Artikel'} · ${esc(it.host)} · ${age(it.days)}${it.archived ? ' · archiviert' : ''}</p>`;
  const hn = it.hn ? `<a class="pill" data-act="hn" style="align-self:flex-start;margin-top:16px"><span class="dot">${ico('chat')}</span>${it.hn} Kommentare auf Hacker News</a>` : '';
  const summary = `<div class="empty" style="margin-top:16px">Zusammenfassung kommt später.</div>`;
  const readDone = it.read ? `<p class="readnote" style="margin-top:12px">${ico('check')}Gelesen${it.readMin ? `, ${fmtMin(it.readMin)}` : ''}</p>` : '';
  const urgentSeg = w => `<span class="seg small" style="width:${w}px;height:34px;padding:3px"><span data-act="urgent" data-v="0" class="${it.urgent ? '' : 'on'}">Nein</span><span data-act="urgent" data-v="1" class="${it.urgent ? 'on' : ''}">Ja</span></span>`;
  const settings = `<div class="grp" style="margin-top:16px"><div>${ico('flag', 'lead')}Dringend<span class="v">${urgentSeg(130)}</span></div>
    <div data-act="remindSheet">${ico('bell', 'lead')}Erinnern<span class="v">${it.remind}${ico('back', 'go')}</span></div></div>`;
  if (v === 'A') {
    return `<div class="scr">${back}<div class="scroll">${kind}<h2 class="t30" style="margin-top:6px">${titleOf(it)}</h2>${readDone}${hn}${summary}${settings}</div>
      ${it.read ? '' : `<a class="btn second" data-act="readSheet" style="margin:12px 0 10px">${ico('check')}Gelesen</a>`}
      <a class="btn primary" data-act="openLink">${ico('external')}Öffnen</a></div>`;
  }
  if (v === 'B') {
    return `<div class="scr">${back}<div class="scroll"><div class="readcard" style="margin-top:8px">
        <p class="tag" style="margin:0">${ico(it.type)}${it.type === 'play' ? 'Video' : 'Artikel'} · ${esc(it.host)}</p>
        <h2 style="font-size:${desk ? 30 : 22}px;font-weight:600;line-height:1.25;margin:0">${titleOf(it)}</h2>
        <a class="linkp" data-act="openLink">${ico('external')}Öffnen</a></div>${readDone}${hn}${summary}
      ${S.pick ? labelBlock(it) : `<div style="display:flex;justify-content:space-between;margin-top:16px">
        <span class="tag ${it.urgent ? 'urgent' : ''}" style="font-size:15px" data-act="urgent" data-v="${it.urgent ? 0 : 1}">${ico('flag')}${it.urgent ? 'Dringend' : 'Nicht dringend'}</span>
        <span class="tag" style="font-size:15px" data-act="remindSheet">${ico('bell')}${it.remind === 'Nie' ? 'Keine Erinnerung' : it.remind}</span></div>`}</div>
      ${it.read ? '' : S.pick ? `<div style="height:12px"></div><a class="btn primary" data-act="markReadNoTime">${ico('check')}Gelesen</a>` : `<p class="q15" style="margin:12px 0 10px">Wie lange hast du gelesen?</p><div style="margin-bottom:12px">${timeChoice('readMin', READS)}</div>
      <a class="btn primary" data-act="markRead">${ico('check')}Gelesen</a>`}</div>`;
  }
  const started = S.timers[it.id];
  const mins = started ? Math.max(0, Math.floor((Date.now() - started) / 1000)) : 0;
  return `<div class="scr">${back}<div class="scroll">${desk ? `<div style="display:flex;justify-content:flex-end"><span class="mu" style="font-size:17px" data-act="moreSheet">Mehr</span></div>` : ''}${kind}
      <div class="titlecheck"><h2 class="t30" style="flex:1;margin-top:6px">${titleOf(it)}</h2>${it.read ? '' : `<span class="check" data-act="checkTitle">${ico('check')}</span>`}</div>
      ${readDone}${hn}${summary}</div>
    ${started && !it.read ? `<p class="run" style="margin:12px 0">${ico('clock')}Liest seit ${mins} Min</p>` : '<div style="height:12px"></div>'}
    <a class="btn primary" data-act="openLink">${ico('external')}${started ? 'Weiterlesen' : 'Öffnen'}</a></div>`;
}

// ---------- Lesemodus ----------
function readMode() {
  const v = S.v.read, r = S.read, desk = S.device === 'desk';
  const exitBack = desk ? '' : bar('Read Later', 'exitRead', v === 'B' ? `<span class="stepdots">${[1, 2, 3].map(s => `<i class="${s <= r.step ? 'on' : ''}"></i>`).join('')}</span>` : '');
  const picks = r.picks.map(byId);
  const setup = `<div class="scr">${exitBack}<h1 class="h1" style="margin-top:4px">Lesemodus</h1>
      <p class="q15" style="margin:24px 0 10px">Wie viel Zeit hast du?</p>${timeChoice('budget', BUDGETS)}
      <p class="q15" style="margin:24px 0 10px">Worum soll es gehen?</p>${topicField()}
      <div class="spacer"></div><a class="btn primary" data-act="suggest">${ico('sparkle')}Vorschläge zeigen</a></div>`;
  const none = `<div class="empty" style="margin-top:16px">Nichts passt${S.inputs.topic ? ` zu „${esc(S.inputs.topic)}“` : ''} in ${fmtMin(S.t.budget)}. Versuch ein anderes Thema oder mehr Zeit.</div>`;
  if (v === 'A') {
    if (r.step === 1) return setup;
    if (picks.length && picks.every(i => i.read)) return doneScreen('Alle Vorschläge gelesen');
    const sum = picks.reduce((s, i) => s + i.min, 0);
    return `<div class="scr">${desk ? '' : bar('Lesemodus', 'readSetup')}<h2 class="t30" style="margin-top:4px">Für ${fmtLong(S.t.budget)}</h2>
      ${picks.length ? `<div style="margin:16px 0 4px"><div class="tbar"><i style="width:${Math.min(100, sum / S.t.budget * 100)}%"></i></div><p class="tag" style="margin-top:8px;font-size:14px">${ico('clock')}zusammen etwa ${sum} von ${S.t.budget} Min</p></div>` : none}
      <div class="scroll">${picks.filter(i => !i.read).map(i => `<div class="sug" data-act="open" data-id="${i.id}" data-from="read">${ico(i.type, 'ti')}<div><b>${titleOf(i)}</b>${i.urgent ? '<span class="tag urgent">Dringend</span>' : `<span class="tag">${esc(i.host)}</span>`}</div><span class="min">${i.min} Min</span></div>`).join('')}</div>
      <a class="btn ghost" data-act="reshuffle">Andere Vorschläge</a>
      ${picks.length ? `<a class="btn primary" data-act="open" data-id="${picks.find(i => !i.read).id}" data-from="read">${picks.some(i => i.read) ? 'Weiter mit dem nächsten' : 'Mit dem ersten anfangen'}</a>` : `<a class="btn primary" data-act="readSetup">Zurück</a>`}</div>`;
  }
  if (v === 'B') {
    if (r.step === 1) return `<div class="scr">${exitBack}<div class="center"><h2 class="t30" style="text-align:center">Wie viel Zeit hast du?</h2>${timeChoice('budget', BUDGETS)}</div><a class="btn primary" data-act="bStep" data-v="2">Weiter</a></div>`;
    if (r.step === 2) return `<div class="scr">${desk ? '' : bar('Zurück', 'bStep', `<span class="stepdots"><i class="on"></i><i class="on"></i><i></i></span>`).replace('data-act="bStep"', 'data-act="bStep" data-v="1"')}<div class="center"><h2 class="t30" style="text-align:center">Worauf hast du Lust?</h2>${topicField()}</div>
      <a class="btn ghost" data-act="surprise">Egal, überrasch mich</a><a class="btn primary" data-act="suggest">Vorschläge zeigen</a></div>`;
    const open = picks.filter(i => !i.read);
    if (!picks.length) return `<div class="scr">${exitBack}<div class="center">${none}</div><a class="btn primary" data-act="bStep" data-v="1">Nochmal</a></div>`;
    if (!open.length) return doneScreen('Alle Vorschläge gelesen');
    const cur = open[r.idx % open.length];
    return `<div class="scr">${exitBack}<div class="center">
        <div class="fcard" data-act="open" data-id="${cur.id}" data-from="read"><span class="appicon">${ico(cur.type === 'play' ? 'play' : 'doc')}</span><b>${titleOf(cur)}</b><span class="tag" style="font-size:15px">${esc(cur.host)} · etwa ${cur.min} Min</span></div>
        <div class="dots">${open.map((_, i) => `<i class="${i === r.idx % open.length ? 'on' : ''}"></i>`).join('')}</div></div>
      ${open.length > 1 ? `<a class="btn second" data-act="nextPick" style="margin-bottom:10px">Nächster</a>` : ''}
      <a class="btn primary" data-act="open" data-id="${cur.id}" data-from="read">${ico('external')}Lesen</a></div>`;
  }
  // C: Leseliste für heute
  if (r.step === 1) return setup;
  if (!picks.length) return `<div class="scr">${exitBack}<h2 class="t30" style="margin-top:4px">Heute, ${fmtLong(S.t.budget)}</h2>${none}<div class="spacer"></div><a class="btn primary" data-act="readSetup">Zurück</a></div>`;
  const used = picks.filter(i => i.read).reduce((s, i) => s + (i.readMin || i.min), 0);
  const open = picks.filter(i => !i.read);
  if (!open.length) return doneScreen('Leseliste geschafft');
  return `<div class="scr">${desk ? '' : bar('Read Later', 'exitRead', `<span class="mu" style="font-size:17px" data-act="exitRead">Beenden</span>`)}
    <h2 class="t30" style="margin-top:4px">Heute, ${fmtLong(S.t.budget)}</h2>
    <div style="margin:16px 0 14px"><div class="tbar"><i style="width:${Math.min(100, used / S.t.budget * 100)}%"></i></div><p class="tag" style="margin-top:8px;font-size:14px">${ico('clock')}noch ${Math.max(0, S.t.budget - used)} Min</p></div>
    <div class="scroll">${picks.map(i => `<div class="sugc ${i.read ? 'done' : ''}"><span class="check ${i.read ? 'done' : ''}" ${i.read ? '' : `data-act="sessCheck" data-id="${i.id}"`}>${ico('check')}</span><div data-act="open" data-id="${i.id}" data-from="read"><b>${titleOf(i)}</b><span class="min">${i.read && i.readMin ? fmtMin(i.readMin) : i.min + ' Min'}${i.type === 'play' ? ' · Video' : ''}</span></div></div>`).join('')}</div>
    <a class="btn primary" data-act="open" data-id="${open[0].id}" data-from="read">${ico('external')}Weiter mit dem nächsten</a></div>`;
}
function doneScreen(text) {
  return `<div class="scr"><div class="center" style="align-items:center;text-align:center">
    <span class="appicon big" style="background:var(--p);color:var(--pc);border-radius:50%">${ico('check')}</span><h2 class="t30">${text}</h2></div>
    <a class="btn primary" data-act="exitRead">Zurück zur Liste</a></div>`;
}

// ---------- Sheets ----------
const tagTarget = () => S.sheet === 'add' ? S.newTags : byId(S.cur).tags;
function tagEditor(compact) {
  const cur = tagTarget(), q = S.inputs.tag.trim(), ql = q.toLowerCase();
  const sug = allTags().filter(t => !cur.includes(t) && (!ql || t.toLowerCase().includes(ql)));
  const exact = allTags().some(t => t.toLowerCase() === ql) || cur.some(t => t.toLowerCase() === ql);
  return `${cur.length ? `<div class="chips wrap">${cur.map(t => `<span class="chip on" data-act="tagToggle" data-v="${esc(t)}">${esc(t)}${ico('x')}</span>`).join('')}</div>` : compact ? '' : '<span class="q15">Noch keine Tags.</span>'}
    <div class="fieldwrap">${ico('tag')}<input class="field" data-input="tag" data-enter="tagNew" placeholder="${compact ? 'Tags (optional)' : 'Tag suchen oder neu anlegen'}" autocomplete="off" value="${esc(S.inputs.tag)}"${compact ? '' : ' data-autofocus'}></div>
    <div class="chips wrap">${sug.slice(0, compact ? 5 : 8).map(t => `<span class="chip" data-act="tagToggle" data-v="${esc(t)}">${ico('plus')}${esc(t)}</span>`).join('')}${q && !exact ? `<span class="chip add" data-act="tagNew">${ico('plus')}„${esc(q)}“ neu anlegen</span>` : ''}</div>`;
}
function catPicker() {
  return `<div class="chips wrap">${S.cats.map(c => `<span class="chip ${S.newCat === c ? 'on' : ''}" data-act="newCat" data-v="${esc(c)}">${esc(c)}</span>`).join('')}</div>`;
}
function sheet() {
  const it = byId(S.cur);
  if (S.sheet === 'add') {
    if (S.pick) return `<span class="grab"></span><h3>Link einfügen</h3>${linkField(true)}
      ${S.catV === 'A' ? tagEditor(true) : `<p class="q15" style="margin-bottom:-4px">Kategorie (optional)</p>${catPicker()}`}
      <p class="q15">Der Titel kommt von selbst. Über Kurzbefehl oder Bookmarklet kommt der Link ohne ${S.catV === 'A' ? 'Tags' : 'Kategorie'} rein, das geht dann im Detail.</p>
      <a class="btn primary" data-act="save">Speichern</a>`;
    return `<span class="grab"></span><h3>Link einfügen</h3>${linkField(true)}
      <p class="q15">Wird sofort gespeichert, der Titel kommt von selbst. Auf dem iPhone geht das später direkt aus dem Teilen-Menü.</p>
      <a class="btn primary" data-act="save">Speichern</a>`;
  }
  if (S.sheet === 'read') {
    return `<span class="grab"></span><h3>Gelesen</h3><p class="q15">Wie lange hast du gelesen?</p>${timeChoice('readMin', READS)}
      <a class="btn primary" data-act="markRead" style="margin-top:8px">Fertig</a><a class="btn ghost" data-act="markReadNoTime">Überspringen</a>`;
  }
  if (S.sheet === 'filter') {
    const [keys, c] = tagCounts(baseItems());
    return `<span class="grab"></span><h3>Nach ${S.catV === 'A' ? 'Tag' : 'Kategorie'} filtern</h3>
      <div class="chips wrap">${keys.map(k => `<span class="chip ${S.filter === k ? 'on' : ''}" data-act="filterPick" data-v="${esc(k)}">${esc(k)}<small>${c[k] || 0}</small></span>`).join('') || '<span class="q15">Noch nichts getaggt.</span>'}</div>
      ${S.filter ? `<a class="btn ghost" data-act="filterPick" data-v="">Filter aufheben</a>` : ''}
      <a class="btn ghost" data-act="openTags">${S.catV === 'A' ? 'Tags' : 'Kategorien'} verwalten</a>`;
  }
  if (S.sheet === 'tags') {
    return `<span class="grab"></span><h3>Tags</h3>${tagEditor(false)}
      <p class="q15">Vorhandene Tags werden vorgeschlagen, damit keine doppelten entstehen. Später schlägt die KI Tags vor (#70).</p>
      <a class="btn primary" data-act="closeSheet">Fertig</a>`;
  }
  if (S.sheet === 'tagEdit') {
    const old = S.editTag, nu = S.inputs.rename.trim(), A_ = S.catV === 'A';
    const other = nu && labelNames().find(t => t !== old && t.toLowerCase() === nu.toLowerCase());
    const n = old ? usage(old) : 0;
    return `<span class="grab"></span><h3>${old ? (A_ ? 'Tag bearbeiten' : 'Kategorie bearbeiten') : 'Neue Kategorie'}</h3>
      <div class="fieldwrap">${ico('tag')}<input class="field" data-input="rename" data-enter="renameSave" autocomplete="off" value="${esc(S.inputs.rename)}" data-autofocus></div>
      <p class="q15">${other ? `„${esc(other)}“ gibt es schon. Speichern führt beide zusammen.` : old ? `Wird bei ${n} ${n === 1 ? 'Eintrag' : 'Einträgen'} geändert.` : 'Erscheint danach in der Auswahl.'}</p>
      <a class="btn primary" data-act="renameSave">${other ? 'Zusammenführen' : 'Speichern'}</a>
      ${old ? `<a class="btn ghost danger" data-act="labelDelete">${A_ ? 'Tag' : 'Kategorie'} löschen</a>` : ''}`;
  }
  if (S.sheet === 'cat') {
    return `<span class="grab"></span><h3>Kategorie</h3><div class="grp">${['Keine', ...S.cats].map(o => `<div class="opt" data-act="catSet" data-v="${o}">${o}${(it.cat || 'Keine') === o ? ico('check') : ''}</div>`).join('')}</div>
      <p class="q15">Feste Liste, eine Kategorie pro Eintrag. Später ordnet die KI zu (#70).</p>`;
  }
  if (S.sheet === 'remind') {
    const opts = ['Nie', 'Heute Abend', 'Morgen früh', 'Am Wochenende'];
    return `<span class="grab"></span><h3>Erinnern</h3><div class="grp">${opts.map(o => `<div class="opt" data-act="remind" data-v="${o}">${o}${it.remind === o ? ico('check') : ''}</div>`).join('')}</div>
      <p class="q15">Ob einzeln oder als täglicher Sammel-Hinweis, ist noch offen (#63).</p>`;
  }
  if (S.sheet === 'more') {
    const started = S.timers[it.id];
    const mins = started ? Math.max(1, Math.floor((Date.now() - started) / 1000)) : null;
    return `<span class="grab"></span><h3>Mehr</h3>
      <div class="grp"><div>${ico('flag', 'lead')}Dringend<span class="v"><span class="seg small" style="width:130px;height:34px;padding:3px"><span data-act="urgent" data-v="0" class="${it.urgent ? '' : 'on'}">Nein</span><span data-act="urgent" data-v="1" class="${it.urgent ? 'on' : ''}">Ja</span></span></span></div>
      <div data-act="remindSheet">${ico('bell', 'lead')}Erinnern<span class="v">${it.remind}${ico('back', 'go')}</span></div>
      <div>${ico('clock', 'lead')}Lesezeit<span class="v">${mins ? `gemessen ${mins} Min` : 'startet mit Öffnen'}</span></div></div>
      <a class="btn second" data-act="archiveItem">${ico('archive')}Archivieren</a>`;
  }
  return '';
}

// ---------- Rahmen ----------
function screen() {
  if (S.view === 'hub') return hub();
  if (S.device === 'phone') return S.view === 'list' ? list() : S.view === 'detail' ? detail() : S.view === 'tags' ? tagsPage() : readMode();
  const right = S.view === 'detail' ? detail() : S.view === 'tags' ? tagsPage() : S.view === 'read' ? readMode()
    : `<div class="emptyR"><span class="appicon big">${ico('book')}</span>Wähle links einen Eintrag${S.archive || S.pick ? '' : '<br>oder starte den Lesemodus'}.</div>`;
  return `<div class="two"><div class="left">${list().replace('<div class="scr">', '<div class="scr" style="padding:0 0 24px">')}</div><div class="right">${right}</div></div>`;
}
let lastKey = '';
function render() {
  const dev = document.getElementById('dev');
  const focus = document.activeElement?.dataset?.input;
  const caret = focus ? document.activeElement.selectionStart : null;
  const scrolls = [...dev.querySelectorAll('.scroll')].map(s => s.scrollTop);
  dev.className = `dev ${S.device}`;
  const key = `${S.device}|${S.view}|${S.cur}|${S.read.step}|${S.archive}|${S.v.hub}${S.v.list}${S.v.detail}${S.v.read}`;
  const top = S.device === 'phone' ? `<div class="status"><span>9:41</span><span class="isl"></span></div>` : `<div class="chrome"><i></i><i></i><i></i><span>questlog.example.de${S.view === 'hub' ? '/' : '/read-later' + (S.cur && S.view === 'detail' ? '/' + S.cur : '')}</span></div>`;
  dev.innerHTML = `${top}<div class="app ${key !== lastKey ? 'enter' : ''}">${screen()}</div>
    ${S.sheet ? `<div class="shade" data-act="closeSheet"></div><div class="sheet">${sheet()}</div>` : ''}
    ${S.moment ? `<div class="moment"><span class="c">${ico('check')}</span></div>` : ''}
    ${S.toast ? `<div class="toast"><span>${S.toast.text}</span>${S.toast.act ? `<b data-act="${S.toast.act}" data-id="${S.toast.id || ''}">${S.toast.label}</b>` : ''}</div>` : ''}
    ${S.device === 'phone' ? '<div class="homebar"></div>' : ''}`;
  if (key === lastKey) dev.querySelectorAll('.scroll').forEach((s, i) => { s.scrollTop = scrolls[i] || 0; });
  lastKey = key;
  // Nach Tipp auf einen Vorschlag bleibt das zuletzt benutzte Feld im Sheet aktiv
  const auto = (focus && dev.querySelector(`[data-input="${focus}"]`)) || (S.sheet && S.lastIn && dev.querySelector(`.sheet [data-input="${S.lastIn}"]`)) || dev.querySelector('[data-autofocus]');
  if (auto) { auto.focus(); if (caret != null) auto.setSelectionRange(caret, caret); }
  controls();
}

// ---------- Aktionen ----------
let toastTimer;
function toast(text, act, label, id) {
  clearTimeout(toastTimer);
  S.toast = { text, act, label, id };
  toastTimer = setTimeout(() => { S.toast = null; render(); }, 3500);
}
function celebrate(then) { // Abhaken-Moment aus DESIGN.md: Kreis, Haken, Lichthof, kurze Ruhe
  S.sheet = null; S.moment = true; render();
  setTimeout(() => { S.moment = false; then(); render(); }, 1550);
}
function finishRead(it, minutes) {
  it.read = true; it.readMin = minutes;
  delete S.timers[it.id];
  celebrate(() => {
    if (S.from === 'read') { S.view = 'read'; S.read.idx = 0; }
    else { S.view = S.device === 'desk' ? 'list' : 'list'; S.cur = null; }
    toast('Gelesen', 'undo', 'Rückgängig', it.id);
  });
}
function saveLink() {
  const raw = S.inputs.link.trim();
  if (!raw) return;
  const norm = normalize(raw), dup = S.items.find(i => i.norm === norm);
  if (dup) {
    S.sheet = null; S.inputs.link = ''; S.newTags = []; S.newCat = null; S.inputs.tag = '';
    toast(`Schon gespeichert, ${age(dup.days)}`, 'open', 'Ansehen', dup.id);
    return;
  }
  const it = makeItem('', raw, 0, { loading: true, tags: [...S.newTags], cat: S.newCat }); S.newTags = []; S.newCat = null; S.inputs.tag = '';
  S.items.unshift(it); S.inputs.link = ''; S.sheet = null; S.archive = false;
  toast('Gespeichert');
  setTimeout(() => { // Titel kommt asynchron, wie in #60
    const slug = decodeURIComponent(new URL(withScheme(raw)).pathname.split('/').filter(Boolean).pop() || '');
    it.title = slug ? slug.replace(/[-_]+/g, ' ').replace(/\.\w+$/, '').replace(/^./, c => c.toUpperCase()) : it.host;
    it.loading = false; render();
  }, 1600);
  if (it.type === 'doc') setTimeout(() => { it.hn = 37; render(); }, 2800); // HN-Zuordnung, wie in #61
}
const A = {
  goHub() { S.view = 'hub'; S.cur = null; },
  house() { toast('Der Haushalt ist nicht Teil dieses Prototyps'); },
  goList() { S.view = 'list'; S.archive = false; S.cur = null; },
  openArchive() { S.inputs.q = ''; S.filter = null; S.archive = true; S.view = 'list'; S.cur = null; },
  closeArchive() { S.inputs.q = ''; S.filter = null; S.archive = false; S.cur = null; S.view = 'list'; },
  sort(d) { S.sort = d.v; },
  addSheet() { S.lastIn = null; S.sheet = 'add'; S.newTags = []; S.newCat = null; S.inputs.tag = ''; },
  closeSheet() { S.lastIn = null; S.inputs.tag = ''; S.editTag = null; S.sheet = S.sheet === 'remind' && S.v.detail === 'C' && S.prevSheet === 'more' ? 'more' : null; S.prevSheet = null; },
  save() { saveLink(); },
  open(d) { S.from = d.from || (S.view === 'read' ? 'read' : 'list'); S.cur = Number(d.id); S.view = 'detail'; S.sheet = null; S.toast = null; },
  back() { S.view = S.from === 'read' ? 'read' : 'list'; if (S.from !== 'read') S.cur = null; },
  quickRead(d) { // Abhaken direkt in der Liste
    const it = byId(d.id); S.leaving = it.id; render();
    setTimeout(() => { it.read = true; S.leaving = null; toast('Gelesen', 'undo', 'Rückgängig', it.id); render(); }, 1250);
    return true;
  },
  undo(d) { const it = byId(d.id); it.read = false; it.readMin = null; S.toast = null; },
  urgent(d) { byId(S.cur).urgent = d.v === '1'; },
  remindSheet() { S.prevSheet = S.sheet; S.sheet = 'remind'; },
  remind(d) { byId(S.cur).remind = d.v; S.sheet = S.prevSheet === 'more' ? 'more' : null; S.prevSheet = null; },
  moreSheet() { S.sheet = 'more'; },
  filter(d) { S.filter = d.v && S.filter !== d.v ? d.v : null; },
  filterSheet() { S.sheet = 'filter'; },
  filterPick(d) { S.filter = d.v && S.filter !== d.v ? d.v : null; S.sheet = null; },
  tagSheet() { S.lastIn = null; S.sheet = 'tags'; S.inputs.tag = ''; },
  catSheet() { S.sheet = 'cat'; },
  catSet(d) { byId(S.cur).cat = d.v === 'Keine' ? null : d.v; S.sheet = null; },
  tagToggle(d) {
    const cur = tagTarget(), next = cur.includes(d.v) ? cur.filter(t => t !== d.v) : [...cur, d.v];
    if (S.sheet === 'add') S.newTags = next; else byId(S.cur).tags = next;
    S.inputs.tag = '';
  },
  newCat(d) { S.newCat = S.newCat === d.v ? null : d.v; },
  openTags() { S.confirmDel = null; S.view = 'tags'; S.sheet = null; S.cur = null; S.archive = false; },
  closeTags() { S.view = 'list'; S.cur = null; },
  tagEdit(d) { S.lastIn = null; S.confirmDel = null; S.editTag = d.v || null; S.inputs.rename = d.v || ''; S.sheet = 'tagEdit'; },
  renameSave() {
    const old = S.editTag, nu0 = S.inputs.rename.trim(); if (!nu0) return;
    const merged = labelNames().find(t => t !== old && t.toLowerCase() === nu0.toLowerCase()), nu = merged || nu0;
    if (S.catV === 'A') S.items.forEach(i => { if (i.tags.includes(old)) i.tags = [...new Set(i.tags.map(t => t === old ? nu : t))]; });
    else {
      if (old) S.items.forEach(i => { if (i.cat === old) i.cat = nu; });
      S.cats = [...new Set(old ? S.cats.map(c => c === old ? nu : c) : [...S.cats, nu])];
    }
    if (S.filter === old) S.filter = nu;
    S.sheet = null; S.editTag = null;
    toast(!old ? `„${nu}“ hinzugefügt` : merged ? `Mit „${nu}“ zusammengeführt` : `Umbenannt in „${nu}“`);
  },
  confirmAsk(d) { S.confirmDel = d.v; },
  confirmCancel() { S.confirmDel = null; },
  labelDelete(d) {
    S.confirmDel = null;
    const old = d.v || S.editTag, snap = S.items.map(i => [i.id, [...i.tags], i.cat]), cats = [...S.cats];
    if (S.catV === 'A') S.items.forEach(i => { i.tags = i.tags.filter(t => t !== old); });
    else { S.items.forEach(i => { if (i.cat === old) i.cat = null; }); S.cats = S.cats.filter(c => c !== old); }
    if (S.filter === old) S.filter = null;
    S.undoLabels = { snap, cats }; S.sheet = null; S.editTag = null;
    toast(`„${old}“ gelöscht`, 'undoLabels', 'Rückgängig');
  },
  undoLabels() { const u = S.undoLabels; if (!u) return; u.snap.forEach(([id, t, c]) => { const i = byId(id); i.tags = t; i.cat = c; }); S.cats = u.cats; S.undoLabels = null; S.toast = null; },
  tagNew() {
    const q = S.inputs.tag.trim(); if (!q) return;
    const cur = tagTarget(), known = allTags().find(t => t.toLowerCase() === q.toLowerCase()) || q;
    if (!cur.includes(known)) { if (S.sheet === 'add') S.newTags = [...cur, known]; else byId(S.cur).tags = [...cur, known]; }
    S.inputs.tag = '';
  },
  readSheet() { S.sheet = 'read'; },
  markRead() { finishRead(byId(S.cur), S.t.readMin); return true; },
  markReadNoTime() { finishRead(byId(S.cur), null); return true; },
  checkTitle() { const it = byId(S.cur), st = S.timers[it.id]; finishRead(it, st ? Math.max(1, Math.floor((Date.now() - st) / 1000)) : null); return true; },
  openLink() {
    const it = byId(S.cur);
    if (S.v.detail === 'C' && !S.timers[it.id]) S.timers[it.id] = Date.now();
    toast(S.v.detail === 'C' ? 'Öffnet im Browser, die Lesezeit läuft (im Prototyp 60-fach schnell)' : 'Öffnet den Artikel im Browser');
  },
  hn() { toast('Öffnet die Diskussion auf Hacker News'); },
  archiveItem() { const it = byId(S.cur); it.archived = true; S.sheet = null; S.view = 'list'; S.cur = null; toast('Archiviert', 'unarchive', 'Rückgängig', it.id); },
  unarchive(d) { byId(d.id).archived = false; S.toast = null; },
  tset(d) { S.t[d.k] = Number(d.v); },
  tcustom(d) { S.custom[d.k] = true; },
  tpre(d) { S.custom[d.k] = false; const pre = d.k === 'budget' ? BUDGETS : READS; if (!pre.includes(S.t[d.k])) S.t[d.k] = pre[1]; },
  tstep(d) { S.t[d.k] = Math.max(STEP[d.k], S.t[d.k] + Number(d.d) * STEP[d.k]); },
  startRead() { S.view = 'read'; S.read.step = 1; S.cur = null; },
  quickBudget(d) { S.t.budget = Number(d.v); S.custom.budget = false; S.inputs.topic = ''; S.read.shuffle = 0; pick(); S.view = 'read'; S.read.step = 3; S.cur = null; },
  suggest() { S.read.shuffle = 0; pick(); S.read.step = 3; },
  surprise() { S.inputs.topic = ''; A.suggest(); },
  reshuffle() { S.read.shuffle++; pick(); },
  readSetup() { S.read.step = 1; },
  bStep(d) { S.read.step = Number(d.v); },
  nextPick() { S.read.idx++; },
  sessCheck(d) { const it = byId(d.id); it.read = true; it.readMin = it.min; },
  exitRead() { S.view = 'list'; S.read = { step: 1, picks: [], idx: 0, shuffle: 0, done: [] }; S.cur = null; },
};

// ---------- Ereignisse ----------
const dev = document.getElementById('dev');
let swipe = null, suppressClick = false;
dev.addEventListener('click', e => {
  if (suppressClick) { suppressClick = false; return; }
  const el = e.target.closest('[data-act]');
  if (!el || !A[el.dataset.act]) return;
  e.stopPropagation();
  if (el.dataset.act === 'open' && S.view === 'read' && !el.dataset.from) el.dataset.from = 'read';
  if (!A[el.dataset.act]({ ...el.dataset })) render();
});
dev.addEventListener('focusin', e => { if (e.target.closest('.sheet') && e.target.dataset.input) S.lastIn = e.target.dataset.input; });
dev.addEventListener('input', e => { const k = e.target.dataset.input; if (k) S.inputs[k] = e.target.value; if (k === 'q' || k === 'tag' || k === 'rename') render(); });
dev.addEventListener('keydown', e => { if (e.key === 'Enter' && e.target.dataset.enter) { A[e.target.dataset.enter]({}); render(); } });
// Wischen nach links markiert in Liste B als gelesen
dev.addEventListener('pointerdown', e => {
  const card = e.target.closest('[data-swipe]'); if (!card) return;
  swipe = { card, x: e.clientX, dx: 0, id: Number(card.dataset.swipe), scale: dev.getBoundingClientRect().width / dev.offsetWidth };
});
window.addEventListener('pointermove', e => {
  if (!swipe) return;
  swipe.dx = Math.min(0, (e.clientX - swipe.x) / swipe.scale);
  if (swipe.dx < -6) { swipe.card.style.transition = 'none'; swipe.card.style.transform = `translateX(${swipe.dx}px)`; }
});
window.addEventListener('pointerup', () => {
  if (!swipe) return;
  const { card, dx, id } = swipe; swipe = null;
  if (dx < -6) suppressClick = true;
  card.style.transition = 'transform .3s cubic-bezier(.16,1,.3,1)';
  if (dx < -90) {
    card.style.transform = 'translateX(-110px)';
    setTimeout(() => { S.leaving = id; render(); }, 150);
    setTimeout(() => { byId(id).read = true; S.leaving = null; toast('Gelesen', 'undo', 'Rückgängig', id); render(); }, 900);
  } else card.style.transform = '';
  setTimeout(() => { suppressClick = false; }, 50);
});
// Lesezeit in Detail C sichtbar mitlaufen lassen
setInterval(() => {
  if (S.view === 'detail' && S.v.detail === 'C' && S.timers[S.cur] && !S.moment && document.activeElement?.tagName !== 'INPUT') render();
}, 1000);

// ---------- Steuerung links ----------
const DESC = {
  hub: {
    A: ['Große Karten', ['Ganze Karte antippen öffnet die Unter-App.', 'Die Zahl ungelesener Einträge ändert sich live, wenn du liest oder einfügst.']],
    B: ['Kacheln mit Zahl', ['Die Zahl ist das Größte auf der Kachel.']],
    C: ['Gruppierte Zeilen', ['Zahl als Badge rechts, wie in den iOS-Einstellungen.']],
  },
  list: {
    A: ['Ruhige Liste', ['Kreis links antippen: gelesen, mit Rückgängig.', 'Plus oben rechts: Link einfügen. Probier denselben Link zweimal oder mit ?utm_source=x.', '„Was lese ich jetzt?“ startet den Lesemodus.', 'In der Liste abgehakt bleibt die Lesezeit leer.']],
    B: ['Karten mit Eingabefeld', ['Link ins Feld, Enter: gespeichert, der Titel lädt nach.', 'Karte nach links ziehen (Maus oder Finger): gelesen.', 'Sortierung: auf „Neueste“ tippen.']],
    C: ['Erst die Frage, dann die Liste', ['Eine Zeit oben antippen startet sofort Vorschläge.', 'Gelesen markierst du erst im Detail.']],
  },
  detail: {
    A: ['Öffnen als Hauptaktion', ['„Gelesen“ öffnet ein Sheet mit der Lesezeit, „Überspringen“ geht auch.', 'Dringend und Erinnern direkt auf der Seite.']],
    B: ['Gelesen als Hauptaktion', ['Lesezeit unten immer sichtbar, ein Tipp weniger.', '„Nicht dringend“ und „Keine Erinnerung“ antippen.']],
    C: ['Abhaken am Titel', ['Erst „Öffnen“, dann läuft die Lesezeit (hier 60-fach: 1 s = 1 Min).', 'Kreis am Titel: gelesen mit gemessener Zeit.', '„Mehr“: Dringend, Erinnern, Archivieren.']],
  },
  read: {
    A: ['Ein Bildschirm, dann die Auswahl', ['Zeit und optional Thema, z. B. „postgres“ oder „rust“.', '„Andere Vorschläge“ würfelt neu.']],
    B: ['Schritt für Schritt', ['Eine Frage pro Bildschirm, dann immer nur ein Vorschlag.', 'Nach dem Lesen kommt der nächste.']],
    C: ['Leseliste für heute', ['Kreis abhaken füllt den Zeitbalken.', 'Lesen und zurückkommen: die Leseliste bleibt.']],
  },
};
const NAMES = { hub: 'Hub', list: 'Liste', detail: 'Detail', read: 'Lesemodus' };
const PICK_TIPS = ['Hub: Read Later antippen, die Zahl rechts zählt live mit.', 'Liste: Kreis links antippen = gelesen, mit Rückgängig.', '„Link einfügen“ unten: Titel lädt nach. Probier denselben Link mit ?utm_source=x.', 'Detail: Gelesen unten, Öffnen in der Karte. Die Zusammenfassung kommt später.', 'Suche oben: filtert beim Tippen nach Titel und findet alles, auch Gelesenes und Archiviertes. Probier „postgres“ (ein gelesener Treffer) oder „raft“ (archiviert).', 'Archiv unten in der Liste.'];
function controls() {
  const cur = S.view;
  if (S.pick) {
    document.getElementById('ctl').innerHTML = `
    <a class="back" href="index.html">‹ Mocks</a><h1>Prototyp</h1>
    <div><label>Modus</label><div class="seg"><span data-c="pick" data-v="1" class="on">Deine Auswahl</span><span data-c="pick" data-v="0">Alle Varianten</span></div></div>
    <div><label>Gerät</label><div class="seg"><span data-c="device" data-v="phone" class="${S.device === 'phone' ? 'on' : ''}">Handy</span><span data-c="device" data-v="desk" class="${S.device === 'desk' ? 'on' : ''}">Desktop</span></div></div>
    <div><label>Kategorien</label><div class="seg"><span data-c="cat" data-v="A" class="${S.catV === 'A' ? 'on' : ''}">A Tags</span><span data-c="cat" data-v="B" class="${S.catV === 'B' ? 'on' : ''}">B Kategorie</span></div></div>
    <div class="desc"><b>Kategorien ${S.catV}: ${S.catV === 'A' ? 'Freie Tags, mehrere pro Eintrag' : 'Eine Kategorie aus fester Liste'}</b><ul>${(S.catV === 'A'
      ? ['Liste: Tag-Knopf rechts im Suchfeld öffnet alle Tags. Gewählt steht der Filter als Pille unter der Suche, ✕ hebt ihn auf.', 'Detail: „+ Tag“ öffnet ein Sheet. Tippen schlägt vorhandene Tags vor, Enter legt einen neuen an.', '„Link einfügen“: Tags gleich mitgeben (optional).', '„Tags verwalten“ (unter der Liste oder im Filter-Sheet): umbenennen, zusammenführen, löschen. Probier „Postgres“ → „PostgreSQL“ und danach einen zweiten in „postgresql“.', 'Filter und Suche lassen sich kombinieren, die Zahlen im Sheet zählen mit.']
      : ['Liste: derselbe Knopf im Suchfeld, aber nur mit den festen Kategorien.', 'Detail: Zeile „Kategorie“ öffnet die Auswahl, genau eine pro Eintrag.', '„Link einfügen“: Kategorie gleich mit wählen (optional).', '„Kategorien verwalten“: die feste Liste pflegen, also hinzufügen, umbenennen, zusammenführen, löschen.']).map(t => `<li>${t}</li>`).join('')}</ul></div>
    <div class="desc"><b>Hub C · Liste A · Detail B</b><p class="hint" style="margin:6px 0 0">Ohne Dringend, Erinnern, Lesezeit und Lesemodus.</p><ul>${PICK_TIPS.map(t => `<li>${t}</li>`).join('')}</ul></div>
    <button class="reset" data-c="reset">Daten zurücksetzen</button>`;
    fit(); return;
  }
  const [name, tips] = DESC[cur][S.v[cur]];
  document.getElementById('ctl').innerHTML = `
    <a class="back" href="index.html">‹ Mocks</a><h1>Prototyp</h1>
    <div><label>Modus</label><div class="seg"><span data-c="pick" data-v="1">Deine Auswahl</span><span data-c="pick" data-v="0" class="on">Alle Varianten</span></div></div>
    <p class="hint" style="margin:0">Pro Ansicht eine Variante wählen und durchklicken. Mischen geht. Nichts wird gespeichert.</p>
    <div><label>Gerät</label><div class="seg"><span data-c="device" data-v="phone" class="${S.device === 'phone' ? 'on' : ''}">Handy</span><span data-c="device" data-v="desk" class="${S.device === 'desk' ? 'on' : ''}">Desktop</span></div></div>
    ${Object.keys(NAMES).map(k => `<div class="${k === cur ? 'cur' : ''}"><label>${NAMES[k]}${k === cur ? ' · gerade offen' : ''}</label><div class="seg">${['A', 'B', 'C'].map(x => `<span data-c="${k}" data-v="${x}" class="${S.v[k] === x ? 'on' : ''}">${x}</span>`).join('')}</div></div>`).join('')}
    <div class="desc"><b>${NAMES[cur]} ${S.v[cur]}: ${name}</b><ul>${tips.map(t => `<li>${t}</li>`).join('')}</ul></div>
    <button class="reset" data-c="reset">Daten zurücksetzen</button>`;
  fit();
}
document.getElementById('ctl').addEventListener('click', e => {
  const el = e.target.closest('[data-c]'); if (!el) return;
  const k = el.dataset.c;
  if (k === 'reset') reset();
  else if (k === 'cat') { S.catV = el.dataset.v; S.filter = null; S.sheet = null; }
  else if (k === 'pick') { S.pick = el.dataset.v === '1'; S.v = S.pick ? { ...PICKED } : S.v; S.sheet = null; if (S.view === 'read') S.view = 'list'; }
  else if (k === 'device') { S.device = el.dataset.v; S.sheet = null; if (S.device === 'phone' && S.view === 'list') S.cur = null; }
  else { S.v[k] = el.dataset.v; if (k === 'read') S.read.step = 1; }
  if (!S.pick && S.view === 'tags') S.view = 'list';
  location.hash = (S.pick ? 'auswahl' : Object.entries(S.v).map(([a, b]) => a + '=' + b).join('&')) + '&device=' + S.device;
  render();
});
function fit() { // Gerät in die Bühne einpassen
  const stage = document.getElementById('stage'), holder = document.getElementById('holder');
  const w = S.device === 'phone' ? 393 : 1280, h = S.device === 'phone' ? 852 : 800;
  const s = Math.min(1, (stage.clientWidth - 48) / w, (stage.clientHeight - 48) / h);
  dev.style.transform = `scale(${s})`;
  holder.style.width = w * s + 'px'; holder.style.height = h * s + 'px';
}
window.addEventListener('resize', fit);

// Start: Varianten aus dem Link übernehmen, z. B. prototyp.html#hub=A&list=B&detail=A&read=C&device=phone
reset();
S.v = { ...PICKED };
new URLSearchParams(location.hash.slice(1)).forEach((val, key) => {
  if (key === 'device' && ['phone', 'desk'].includes(val)) S.device = val;
  else if (S.v[key] && ['A', 'B', 'C'].includes(val)) { S.v[key] = val; S.pick = false; }
});
render();
