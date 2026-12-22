// Zerlegt eine gespeicherte Seite in nummerierte Absätze und setzt ausgewählte wieder zusammen.
//
//   node blocks.mjs list page.html        → nummerierte Vorschau für Claude
//   node blocks.mjs cut page.html 3-17,19 → Text genau dieser Absätze, wörtlich aus der Seite
//
// Claude sieht nur die Vorschau und nennt Nummern. Der Text selbst kommt immer aus „cut“,
// so bleibt er Zeichen für Zeichen, wie er auf der Seite steht.
import { readFileSync } from 'node:fs';
import { parseHTML } from 'linkedom';

const BLOCK = 'h1,h2,h3,h4,h5,h6,p,li,blockquote,pre,figcaption,dt,dd,td';
const DROP = 'script,style,noscript,template,svg,iframe';
const PREVIEW = 220;

/** Alle Absätze der Seite in Lesereihenfolge; verschachtelte zählen nur einmal (der innerste). */
export function blocks(html) {
  const { document } = parseHTML(html);
  document.querySelectorAll(DROP).forEach((el) => el.remove());
  const out = [];
  for (const el of document.querySelectorAll(BLOCK)) {
    if (el.querySelector(BLOCK)) continue;
    const text = el.textContent.replace(/\s+/g, ' ').trim();
    if (text) out.push({ tag: el.tagName.toLowerCase(), text });
  }
  return out;
}

/** „3-17,19“ → [3..17, 19], Nummern ab 1. */
export function parseRanges(spec, max) {
  const picked = new Set();
  for (const part of String(spec).split(',').map((s) => s.trim()).filter(Boolean)) {
    const m = part.match(/^(\d+)(?:-(\d+))?$/);
    if (!m) throw new Error(`Ungültiger Bereich: ${part}`);
    const from = Number(m[1]);
    const to = m[2] ? Number(m[2]) : from;
    for (let i = from; i <= to; i++) if (i >= 1 && i <= max) picked.add(i);
  }
  return [...picked].sort((a, b) => a - b);
}

export function list(html) {
  return blocks(html)
    .map((b, i) => {
      const t = b.text.length > PREVIEW ? `${b.text.slice(0, PREVIEW)}… (${b.text.length} Zeichen)` : b.text;
      return `[${i + 1}] <${b.tag}> ${t}`;
    })
    .join('\n');
}

export function cut(html, spec) {
  const all = blocks(html);
  return parseRanges(spec, all.length).map((i) => all[i - 1].text).join('\n\n');
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const [cmd, file, spec] = process.argv.slice(2);
  const html = readFileSync(file, 'utf8');
  if (cmd === 'list') process.stdout.write(list(html) + '\n');
  else if (cmd === 'cut') process.stdout.write(cut(html, spec) + '\n');
  else {
    process.stderr.write('Nutzung: blocks.mjs list|cut <datei> [bereiche]\n');
    process.exit(2);
  }
}
