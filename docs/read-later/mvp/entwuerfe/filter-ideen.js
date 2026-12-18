// Explorative Ideen: Tags filtern auf dem Handy, ohne seitlich scrollen zu müssen.
// Jede Idee ist ein eigener kleiner Bildschirm mit eigenem Zustand. Nur die Idee, nicht das fertige Design.
ICONS.tag = ICONS.tag || '<path d="M3.5 12.2V4.5a1 1 0 0 1 1-1h7.7l8.3 8.3a1 1 0 0 1 0 1.4l-7.3 7.3a1 1 0 0 1-1.4 0z"/><circle cx="8" cy="8" r="1.4"/>';
ICONS.x = ICONS.x || '<path d="M6 6l12 12M18 6L6 18"/>';
ICONS.down = '<path d="M6 9l6 6 6-6"/>';
const ic = n => `<svg class="i" viewBox="0 0 24 24">${ICONS[n] || ''}</svg>`;
const e = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

const DATA = [
  ['Warum wir unsere Queue zurück nach Postgres geholt haben', ['Postgres', 'Architektur']],
  ['The hidden cost of feature flags', ['Architektur']],
  ['Spring Modulith in 20 Minuten', ['Spring', 'Architektur']],
  ['A gentle guide to CRDTs', ['Verteilte Systeme']],
  ['Wie ADHS das Zeitgefühl verändert', ['Gesundheit']],
  ['Building a tiny search engine in Rust', ['Rust']],
  ['Postgres 18: what is new for developers', ['Postgres']],
  ['Event Sourcing ohne Framework', ['Architektur', 'Java']],
  ['Designing calm technology', ['Design']],
  ['Schlaf und Konzentration', ['Gesundheit']],
  ['Typst statt LaTeX', ['Werkzeuge']],
];
const COUNT = {}; DATA.forEach(([, t]) => t.forEach(x => { COUNT[x] = (COUNT[x] || 0) + 1; }));
const TAGS = Object.keys(COUNT).sort((a, b) => COUNT[b] - COUNT[a] || a.localeCompare(b));

const rows = (f, onTag) => {
  const l = DATA.filter(([, t]) => !f || t.includes(f));
  return `<p class="fx-count">${f ? `${l.length} mit „${e(f)}“` : `${l.length} ungelesen`}</p><div class="fx-list">${l.map(([title, t]) => `<div class="fx-row"><span class="fx-ck"></span><div><b>${e(title)}</b><div class="fx-m">${onTag
    ? t.map(x => `<span class="fx-tl ${x === f ? 'on' : ''}" data-a="pick" data-v="${e(x)}">#${e(x)}</span>`).join(' ')
    : `${ic('tag')}${t.map(e).join(', ')}`}</div></div></div>`).join('')}</div>`;
};
const chip = (t, f, extra = '') => `<span class="chip ${f === t ? 'on' : ''}" data-a="pick" data-v="${e(t)}"${extra}>${e(t)}<small>${COUNT[t]}</small></span>`;
const search = (val = '', ph = 'Titel suchen', right = '') => `<div class="fx-search">${ic('search')}<input data-in="q" placeholder="${ph}" value="${e(val)}" autocomplete="off">${right}</div>`;

// Jede Idee: Name, Kurzbeschreibung, Stärken/Schwächen, render(state)
const IDEAS = [
  {
    id: 'auf', name: '1 · Die häufigsten, dann „+“',
    text: 'Deine Idee. „Alle“ und die drei häufigsten Tags passen in eine Zeile, ein Chip „+ 7“ klappt den Rest darunter auf. Ein gewählter Tag bleibt auch eingeklappt sichtbar.',
    pro: 'Sofort verständlich, häufige Tags sind einen Tipp entfernt.', con: 'Aufgeklappt schiebt sich die Liste nach unten.',
    render: s => `${search()}<div class="chips wrap fx-chips">${chip('Alle', s.f ? null : 'Alle').replace(/<small>.*<\/small>/, '')}${(s.open ? TAGS : TAGS.slice(0, 3)).map(t => chip(t, s.f)).join('')}${s.f && !s.open && !TAGS.slice(0, 3).includes(s.f) ? chip(s.f, s.f) : ''}<span class="chip add" data-a="toggle">${s.open ? 'Weniger' : `+ ${TAGS.length - 3}`}</span></div>${rows(s.f)}`,
  },
  {
    id: 'sheet', name: '2 · Tag-Knopf in der Suche',
    text: 'Rechts im Suchfeld sitzt ein Tag-Knopf. Er öffnet ein Sheet mit allen Tags als Wolke. Der aktive Filter steht dann als eine Pille unter der Suche, mit ✕.',
    pro: 'Die Liste bleibt ruhig, solange du nicht filterst.', con: 'Ein Tipp mehr, die Tags sieht man nicht auf einen Blick.',
    render: s => `${search('', 'Titel suchen', `<span class="fx-tb ${s.f ? 'on' : ''}" data-a="sheet">${ic('tag')}</span>`)}${s.f ? `<div class="chips wrap fx-chips"><span class="chip on" data-a="pick" data-v="">${e(s.f)}${ic('x')}</span></div>` : ''}${rows(s.f)}
      ${s.sheet ? `<div class="fx-shade" data-a="sheet"></div><div class="fx-sheet"><span class="fx-grab"></span><h3>Nach Tag filtern</h3><div class="chips wrap">${TAGS.map(t => chip(t, s.f)).join('')}</div></div>` : ''}`,
  },
  {
    id: 'titel', name: '3 · Der Titel ist der Umschalter',
    text: 'Wie Ordner in Mail: „Read Later ▾“ antippen, eine Liste mit allen Tags klappt auf. Gewählt heißt die Seite dann „# Postgres“.',
    pro: 'Gar kein zusätzlicher Platz. Der Titel sagt immer, was du gerade siehst.', con: 'Gut versteckt, man muss wissen, dass der Titel tippbar ist.',
    render: s => `<div class="fx-h" data-a="toggle">${s.f ? `# ${e(s.f)}` : 'Read Later'}<span class="fx-dn ${s.open ? 'up' : ''}">${ic('down')}</span></div>
      ${s.open ? `<div class="fx-menu"><div data-a="pick" data-v="">Alle<small>${DATA.length}</small>${s.f ? '' : ic('check')}</div>${TAGS.map(t => `<div data-a="pick" data-v="${e(t)}"># ${e(t)}<small>${COUNT[t]}</small>${s.f === t ? ic('check') : ''}</div>`).join('')}</div>` : ''}
      ${search()}${rows(s.f)}`,
  },
  {
    id: 'suche', name: '4 · Tags kommen aus der Suche',
    text: 'Keine eigene Leiste. Beim Tippen ins Suchfeld erscheinen passende Tags als Vorschlag über den Treffern. Antippen setzt den Filter. Leeres Feld antippen zeigt die häufigsten Tags.',
    pro: 'Suche und Filter sind eins, sehr wenig Oberfläche.', con: 'Wer nicht ins Feld tippt, entdeckt die Tags nicht.',
    render: s => {
      const q = (s.q || '').trim().toLowerCase();
      const sug = s.focus || q ? TAGS.filter(t => !q || t.toLowerCase().includes(q)).slice(0, q ? 4 : 5) : [];
      return `${s.f ? `<div class="fx-search on">${ic('tag')}<span class="fx-tok">${e(s.f)}</span><span class="fx-x" data-a="pick" data-v="">${ic('x')}</span></div>` : search(s.q, 'Titel oder Tag suchen')}
        ${sug.length && !s.f ? `<div class="fx-sug">${sug.map(t => `<div data-a="pick" data-v="${e(t)}">${ic('tag')}${e(t)}<small>${COUNT[t]} Einträge</small></div>`).join('')}</div>` : ''}
        ${rows(s.f)}`;
    },
  },
  {
    id: 'zeile', name: '5 · Tags in den Zeilen antippen',
    text: 'Keine Leiste und kein Menü. Jeder Tag in einer Zeile ist antippbar und filtert. Der Filter steht über der Liste, mit ✕ zum Aufheben.',
    pro: 'Du filterst genau da, wo du den Tag siehst.', con: 'Einen Tag, den gerade kein sichtbarer Eintrag hat, erreichst du so nicht.',
    render: s => `${search()}${s.f ? `<div class="chips wrap fx-chips"><span class="chip on" data-a="pick" data-v="">#${e(s.f)}${ic('x')}</span></div>` : ''}${rows(s.f, true)}`,
  },
  {
    id: 'gruppen', name: '6 · Umschalten: Liste oder nach Tags',
    text: 'Oben ein Segment „Neueste | Tags“. In „Tags“ ist die Liste nach Tag gruppiert, jede Gruppe zeigt ihre Zahl und klappt auf.',
    pro: 'Gibt einen Überblick, worüber du gerade viel sammelst.', con: 'Einträge mit mehreren Tags tauchen mehrfach auf.',
    render: s => `${search()}<div class="seg small fx-seg"><span data-a="mode" data-v="" class="${s.mode ? '' : 'on'}">Neueste</span><span data-a="mode" data-v="1" class="${s.mode ? 'on' : ''}">Tags</span></div>
      ${s.mode ? `<div class="fx-list">${TAGS.map(t => `<div class="fx-grp ${s.f === t ? 'open' : ''}"><div class="fx-gh" data-a="pick" data-v="${s.f === t ? '' : e(t)}"><b>${e(t)}</b><small>${COUNT[t]}</small><span class="fx-dn ${s.f === t ? 'up' : ''}">${ic('down')}</span></div>${s.f === t ? DATA.filter(([, x]) => x.includes(t)).map(([title]) => `<div class="fx-gi">${e(title)}</div>`).join('') : ''}</div>`).join('')}</div>` : rows(null)}`,
  },
];

const ST = {};
function draw(id) {
  const idea = IDEAS.find(i => i.id === id), el = document.querySelector(`[data-idea="${id}"] .fx-scr`);
  const focus = document.activeElement?.closest?.(`[data-idea="${id}"]`) && document.activeElement.dataset.in;
  el.innerHTML = idea.render(ST[id]);
  if (focus) { const inp = el.querySelector(`[data-in="${focus}"]`); if (inp) { inp.focus(); inp.setSelectionRange(inp.value.length, inp.value.length); } }
}
const host = document.getElementById('ideen');
host.innerHTML = IDEAS.map(i => `<div class="fx-card" data-idea="${i.id}"><h3>${i.name}</h3><p>${i.text}</p>
  <div class="fx-dev"><div class="fx-scr"></div></div><p class="fx-pc"><b>+</b> ${i.pro}<br><b>−</b> ${i.con}</p></div>`).join('');
IDEAS.forEach(i => { ST[i.id] = { f: null, open: false, sheet: false, q: '', focus: false, mode: '' }; draw(i.id); });

host.addEventListener('click', ev => {
  const card = ev.target.closest('[data-idea]'); const a = ev.target.closest('[data-a]'); if (!card || !a) return;
  const id = card.dataset.idea, s = ST[id], v = a.dataset.v;
  if (a.dataset.a === 'pick') {
    s.f = !v || v === 'Alle' || (s.f === v && id !== 'gruppen') ? null : v;
    if (id === 'titel') s.open = false;
    if (id === 'sheet') s.sheet = false;
    if (id === 'suche') { s.q = ''; s.focus = false; }
  }
  if (a.dataset.a === 'toggle') s.open = !s.open;
  if (a.dataset.a === 'sheet') s.sheet = !s.sheet;
  if (a.dataset.a === 'mode') { s.mode = v; s.f = null; }
  draw(id);
});
host.addEventListener('input', ev => { const card = ev.target.closest('[data-idea]'); if (!card || ev.target.dataset.in !== 'q') return; ST[card.dataset.idea].q = ev.target.value; if (card.dataset.idea === 'suche') draw('suche'); });
host.addEventListener('focusin', ev => { const card = ev.target.closest('[data-idea="suche"]'); if (card && !ST.suche.focus) { ST.suche.focus = true; draw('suche'); } });
document.addEventListener('pointerdown', ev => { if (ST.suche.focus && !ev.target.closest('[data-idea="suche"] .fx-scr')) { ST.suche.focus = false; ST.suche.q = ''; draw('suche'); } });
