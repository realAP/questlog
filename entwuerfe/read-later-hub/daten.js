// Beispieleinträge für die Mocks. Titel und Domains sind ausgedacht.
// min: geschätzte Lesedauer. Im MVP noch leer, kommt später über die Anreicherung.
const ITEMS = [
  { title: 'Warum wir unsere Queue zurück nach Postgres geholt haben', host: 'blog.fastqueue.dev', type: 'doc', age: 'heute', week: 0, hn: 214, min: 12 },
  { title: 'The hidden cost of feature flags', host: 'martinsnotes.io', type: 'doc', age: 'gestern', week: 0, urgent: true, hn: 88, min: 9 },
  { title: 'Spring Modulith in 20 Minuten', host: 'youtube.com', type: 'play', age: 'vor 2 Tagen', week: 0, min: 20 },
  { title: 'A gentle guide to CRDTs', host: 'crdt-notes.org', type: 'doc', age: 'vor 4 Tagen', week: 0, hn: 132, min: 25 },
  { title: 'Wie ADHS das Zeitgefühl verändert', host: 'wissen.example.de', type: 'doc', age: 'vor 6 Tagen', week: 1, urgent: true, min: 7 },
  { title: 'Building a tiny search engine in Rust', host: 'youtube.com', type: 'play', age: 'vor 8 Tagen', week: 1, hn: 41, min: 34 },
  { title: 'Postgres 18: what is new for developers', host: 'pgblog.dev', type: 'doc', age: 'vor 2 Wochen', week: 2, min: 15 },
];
const TYPE = { doc: 'Artikel', play: 'Video' };

// Zeile mit Typ, Domain, Alter, Dringlichkeit und Hacker-News-Hinweis.
function meta(it, opts = {}) {
  const parts = [`<span class="tag"><svg data-i="${it.type}"></svg>${it.host}</span>`, `<span class="tag">${it.age}</span>`];
  if (it.urgent) parts.push('<span class="tag urgent"><svg data-i="flag"></svg>Dringend</span>');
  if (it.hn && !opts.noHn) parts.push(`<span class="tag"><svg data-i="chat"></svg>${it.hn}</span>`);
  return parts.join('<span class="tag qu">·</span>');
}

// Füllt jedes Element mit data-items="vorlage" mit den Einträgen, gerendert über die Funktion window[vorlage].
// data-sel markiert den ersten Eintrag als gewählt (Desktop).
document.querySelectorAll('[data-items]').forEach(el => {
  const render = window[el.dataset.items];
  const from = Number(el.dataset.from || 0), count = Number(el.dataset.count || ITEMS.length);
  const week = el.dataset.week;
  el.innerHTML = ITEMS.slice(from, from + count)
    .filter(it => week === undefined || String(it.week) === week)
    .map((it, i) => render(it, i + from, el.dataset)).join('');
});
