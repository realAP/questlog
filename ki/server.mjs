// Kleiner Auftragsdienst für Questlog: POST /extract {"url": "..."} → Artikeltext.
// Nur im internen Netz erreichbar. Ein Auftrag nach dem anderen.
import { spawn } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, existsSync } from 'node:fs';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { cut } from './tools/blocks.mjs';

const PORT = Number(process.env.PORT ?? 8090);
const CLAUDE = process.env.CLAUDE_BIN ?? 'claude';
const TIMEOUT_MS = Number(process.env.KI_TIMEOUT_MS ?? 240_000);
const PROMPT = readFileSync(new URL('./prompt.md', import.meta.url), 'utf8');
const ALLOWED = [
  'Bash(curl:*)',
  'Bash(node /opt/ki/tools/render.mjs:*)',
  'Bash(node /opt/ki/tools/blocks.mjs:*)',
];
const DENIED = ['WebFetch', 'WebSearch', 'Edit', 'Write', 'NotebookEdit'];

let queue = Promise.resolve();

/** Das letzte JSON-Objekt in Claudes Antwort. */
export function lastJson(text) {
  const lines = String(text).trim().split('\n').reverse();
  for (const line of lines) {
    const m = line.match(/\{.*\}/);
    if (!m) continue;
    try {
      return JSON.parse(m[0]);
    } catch {
      /* weiter suchen */
    }
  }
  throw new Error('Keine JSON-Antwort von Claude');
}

function runClaude(url, dir) {
  const args = [
    '-p', PROMPT.replaceAll('{{URL}}', url),
    '--output-format', 'json',
    '--max-turns', '25',
    '--allowedTools', ...ALLOWED,
    '--disallowedTools', ...DENIED,
  ];
  return new Promise((done, fail) => {
    const child = spawn(CLAUDE, args, { cwd: dir, stdio: ['ignore', 'pipe', 'pipe'] });
    let out = '';
    let err = '';
    child.stdout.on('data', (d) => (out += d));
    child.stderr.on('data', (d) => (err += d));
    const timer = setTimeout(() => child.kill('SIGKILL'), TIMEOUT_MS);
    child.on('error', fail);
    child.on('close', (code) => {
      clearTimeout(timer);
      if (code !== 0) return fail(new Error(`claude beendet mit ${code}: ${err.slice(0, 300)}`));
      try {
        const wrapper = JSON.parse(out);
        if (wrapper.is_error) {
          const e = new Error(`claude: ${String(wrapper.result).slice(0, 300)}`);
          // Ohne Anmeldung liegt es nicht am Artikel: Questlog soll später noch einmal fragen.
          e.unavailable = /not logged in|login|auth|credit|rate limit|overloaded/i.test(String(wrapper.result));
          return fail(e);
        }
        done(lastJson(wrapper.result));
      } catch (e) {
        fail(e);
      }
    });
  });
}

export async function extract(url) {
  const dir = mkdtempSync(join(tmpdir(), 'ki-'));
  try {
    const answer = await runClaude(url, dir);
    const status = ['ok', 'partial', 'failed'].includes(answer.status) ? answer.status : 'failed';
    let text = '';
    if (status !== 'failed') {
      const file = resolve(dir, String(answer.file ?? 'page.html'));
      if (!file.startsWith(dir + '/') || !existsSync(file)) throw new Error('Seite nicht gespeichert');
      text = cut(readFileSync(file, 'utf8'), answer.blocks ?? '');
    }
    return {
      status: text || status === 'failed' ? status : 'failed',
      text,
      language: answer.language ?? null,
      title: answer.title ?? null,
      note: answer.note ?? (text || status === 'failed' ? null : 'Kein Text ausgewählt'),
    };
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

function reply(res, code, body) {
  res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify(body));
}

export const server = createServer((req, res) => {
  if (req.method === 'GET' && req.url === '/health') return reply(res, 200, { status: 'up' });
  if (req.method !== 'POST' || req.url !== '/extract') return reply(res, 404, { error: 'unbekannt' });
  let body = '';
  req.on('data', (d) => (body += d));
  req.on('end', () => {
    let url;
    try {
      url = JSON.parse(body).url;
    } catch {
      return reply(res, 400, { error: 'JSON erwartet' });
    }
    if (!/^https?:\/\/[^\s'"]+$/.test(url ?? '')) return reply(res, 400, { error: 'http(s)-Adresse erwartet' });
    const job = queue.then(() => extract(url));
    queue = job.catch(() => {});
    job.then(
      (result) => reply(res, 200, result),
      (e) => {
        console.error(`Auftrag fehlgeschlagen: ${e.message}`);
        reply(res, e.unavailable ? 503 : 502, { error: e.message.slice(0, 300) });
      },
    );
  });
});

if (import.meta.url === `file://${process.argv[1]}`) {
  server.requestTimeout = 0;
  server.listen(PORT, () => console.log(`ki hört auf ${PORT}`));
}
