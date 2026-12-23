// Kleiner Auftragsdienst für Questlog: POST /extract {"url": "..."} → Artikeltext,
// POST /translate {"text": "..."} → deutscher Text, POST /summarize {"text": "..."} → Kurzfassung.
// Nur im internen Netz erreichbar. Ein Auftrag nach dem anderen.
import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import { mkdtempSync, readFileSync, rmSync, existsSync } from 'node:fs';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { cut } from './tools/blocks.mjs';

const PORT = Number(process.env.PORT ?? 8090);
const CLAUDE = process.env.CLAUDE_BIN ?? 'claude';
const TIMEOUT_MS = Number(process.env.KI_TIMEOUT_MS ?? 240_000);
const PROMPT = readFileSync(new URL('./prompt.md', import.meta.url), 'utf8');
const TRANSLATE = readFileSync(new URL('./translate.md', import.meta.url), 'utf8');
const CLEAN = readFileSync(new URL('./clean.md', import.meta.url), 'utf8');
const SUMMARIZE = readFileSync(new URL('./summarize.md', import.meta.url), 'utf8');
const CHAT = readFileSync(new URL('./chat.md', import.meta.url), 'utf8');
// Kennzeichen des Prompts: So lässt sich später sagen, welche Fassung eine Zusammenfassung schrieb.
/** Fingerabdruck eines Prompts: steht an der Zusammenfassung, damit man sie zuordnen kann. */
const promptId = (text) => createHash('sha256').update(text).digest('hex').slice(0, 8);
const MAX_TEXT = 40_000;
const MAX_RAW = 200_000;
const MAX_PROMPT = 8_000;
const MAX_TURNS = 100;
// Mit KI_DEBUG=1 landet Claudes Antwort selbst im Log, für die Fehlersuche an einem Artikel.
const DEBUG = process.env.KI_DEBUG === '1';
const ALLOWED = [
  'Bash(curl:*)',
  'Bash(node /opt/ki/tools/render.mjs:*)',
  'Bash(node /opt/ki/tools/blocks.mjs:*)',
];
const DENIED = ['WebFetch', 'WebSearch', 'Edit', 'Write', 'NotebookEdit'];
/**
 * Im Chat darf gesucht werden. Nicht abgerufen: Im Zusammenhang steht Artikeltext von fremden
 * Seiten, und wer eine Adresse bestimmen darf, kann daran hängen, was er gerade weiß. Eine
 * Suchanfrage landet bei der Suchmaschine, nicht bei dem, der den Artikel geschrieben hat.
 */
const CHAT_TOOLS = ['WebSearch'];
/** Genug Züge zum Suchen, Lesen und Antworten – aber keine Endlosrecherche. */
const CHAT_TURNS = 8;

// Liegt nicht am Artikel: Dann soll Questlog später noch einmal fragen, statt aufzugeben.
const AUTH = /not logged in|login|auth|credit|rate limit|overloaded|401|429|529/i;

/**
 * Zwei Spuren. „jobs“ ist alles, was im Hintergrund läuft: holen, putzen, übersetzen,
 * zusammenfassen – einer nach dem anderen. „chat“ ist daneben, weil dort jemand auf eine Antwort
 * wartet und nicht hinter einem vier Minuten langen Auftrag stehen soll. Innerhalb einer Spur
 * bleibt es bei einem Claude nach dem anderen.
 */
const lanes = { jobs: Promise.resolve(), chat: Promise.resolve() };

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

/** Was Claude gemeldet hat: Die Meldung steht im JSON der Hülle, auch wenn der Lauf scheitert. */
function reason(out) {
  try {
    const wrapper = JSON.parse(out);
    return [wrapper.result, wrapper.terminal_reason].filter(Boolean).join(' / ');
  } catch {
    return String(out).trim().slice(0, 300) || null;
  }
}

/** Eine Zeile im Log, mit Uhrzeit, damit sich ein Auftrag im Nachhinein nachvollziehen lässt. */
function log(message) {
  console.log(`${new Date().toISOString()} ${message}`);
}

/** Ruft Claude Code ohne Oberfläche auf; die Aufgabe kommt über stdin. Ergebnis: Claudes Antworttext. */
function runClaude(task, dir, tools, turns = tools.length ? 25 : 1, onTool = null) {
  // Mit Horcher Zeile für Zeile (stream-json), damit man schon während des Laufs sieht, womit
  // Claude sich gerade beschäftigt. Ohne Horcher bleibt es beim einen Brocken am Ende.
  const format = onTool ? ['stream-json', '--verbose'] : ['json'];
  const args = ['-p', '--output-format', ...format, '--max-turns', String(turns)];
  if (tools.length) args.push('--allowedTools', ...tools);
  // Was erlaubt ist, darf nicht gleichzeitig verboten sein – „verboten“ gewinnt sonst. Bash bleibt
  // gesperrt, solange nicht ausdrücklich ein Bash-Aufruf erlaubt wurde.
  const bash = tools.some((tool) => tool.startsWith('Bash'));
  args.push(
    '--disallowedTools',
    ...DENIED.filter((tool) => !tools.includes(tool)),
    ...(bash ? [] : ['Bash']),
  );
  return new Promise((done, fail) => {
    const child = spawn(CLAUDE, args, { cwd: dir, stdio: ['pipe', 'pipe', 'pipe'] });
    let out = '';
    let err = '';
    // Beim Mitlesen steht das Ergebnis in der letzten Zeile, nicht in der ganzen Ausgabe.
    let streamed = null;
    let rest = '';
    child.stdout.on('data', (d) => {
      out += d;
      if (!onTool) return;
      rest += d;
      const lines = rest.split('\n');
      rest = lines.pop();
      for (const line of lines) {
        if (!line.trim()) continue;
        let event;
        try {
          event = JSON.parse(line);
        } catch {
          continue; // Halbe Zeile oder Geplapper: überspringen, das Ergebnis kommt noch.
        }
        if (event.type === 'result') streamed = event;
        if (event.type === 'assistant')
          for (const block of event.message?.content ?? [])
            if (block.type === 'tool_use') onTool(block.name, block.input);
      }
    });
    child.stderr.on('data', (d) => (err += d));
    child.stdin.end(task);
    const timer = setTimeout(() => child.kill('SIGKILL'), TIMEOUT_MS);
    child.on('error', fail);
    child.on('close', (code) => {
      clearTimeout(timer);
      if (code !== 0) {
        // Claude schreibt den Grund (401, Limit, Modell) nach stdout, nicht nach stderr.
        const said = reason(out) ?? err.trim() ?? '';
        const e = new Error(`claude beendet mit ${code}: ${said.slice(0, 300) || 'ohne Meldung'}`);
        e.unavailable = AUTH.test(said);
        return fail(e);
      }
      try {
        const wrapper = streamed ?? JSON.parse(out);
        // Was der Durchlauf gekostet hat: Runden, Dauer, Dollar. Steht so in Claudes Antwort.
        log(
          `claude fertig: ${wrapper.num_turns ?? '?'} Runden, ` +
            `${Math.round((wrapper.duration_ms ?? 0) / 1000)} s, ` +
            `${(wrapper.total_cost_usd ?? 0).toFixed(4)} USD`,
        );
        if (DEBUG) log(`claude sagt: ${String(wrapper.result).slice(0, 2000)}`);
        const cost = Number(wrapper.total_cost_usd ?? 0);
        if (wrapper.is_error) {
          const e = new Error(`claude: ${String(wrapper.result).slice(0, 300)}`);
          e.unavailable = AUTH.test(String(wrapper.result));
          return fail(e);
        }
        done({ text: String(wrapper.result), cost });
      } catch (e) {
        fail(e);
      }
    });
  });
}

/** Übersetzt einen Abschnitt ins Deutsche, Absatz für Absatz. */
export async function translate(text) {
  const dir = mkdtempSync(join(tmpdir(), 'ki-'));
  log(`übersetzen: ${text.length} Zeichen`);
  try {
    const { text: answer, cost } = await runClaude(TRANSLATE.replace('{{TEXT}}', () => text), dir, []);
    const m = answer.match(/<uebersetzung>([\s\S]*?)<\/uebersetzung>/);
    const result = (m ? m[1] : '').trim();
    if (!result) throw new Error('Keine Übersetzung in der Antwort');
    log(`übersetzt: ${text.length} → ${result.length} Zeichen, ${cost.toFixed(4)} USD`);
    return { text: result, cost };
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

/**
 * Fasst einen Artikel in wenigen Sätzen zusammen, immer auf Deutsch. Ohne eigenen Prompt gilt
 * der aus summarize.md; die App darf ihren eigenen mitschicken.
 */
export async function summarize(text, prompt) {
  const dir = mkdtempSync(join(tmpdir(), 'ki-'));
  const template = prompt?.trim() ? prompt : SUMMARIZE;
  const version = promptId(template);
  log(`zusammenfassen: ${text.length} Zeichen, Prompt ${version}`);
  try {
    const { text: answer, cost } = await runClaude(
      template.replace('{{TEXT}}', () => text),
      dir,
      [],
    );
    const m = answer.match(/<zusammenfassung>([\s\S]*?)<\/zusammenfassung>/);
    const result = (m ? m[1] : '').trim();
    if (!result) throw new Error('Keine Zusammenfassung in der Antwort');
    log(
      `zusammengefasst: ${text.length} → ${result.length} Zeichen, ` +
        `Prompt ${version}, ${cost.toFixed(4)} USD`,
    );
    return { text: result, version, cost };
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

/** Macht aus eingefügtem Rohtext einen sauberen Artikel. */
export async function clean(raw) {
  const dir = mkdtempSync(join(tmpdir(), 'ki-'));
  log(`putzen: ${raw.length} Zeichen roh`);
  try {
    const { text: answer, cost } = await runClaude(CLEAN.replace('{{TEXT}}', () => raw), dir, []);
    const none = answer.match(/<kein-artikel>([\s\S]*?)<\/kein-artikel>/);
    if (none) {
      log(`kein Artikel im Rohtext: ${none[1].trim().slice(0, 200)}`);
      return { text: '', language: null, note: none[1].trim().slice(0, 200) || 'Kein Artikel gefunden', cost };
    }
    const m = answer.match(/<artikel(?:\s+sprache="([a-z-]{2,5})")?\s*>([\s\S]*?)<\/artikel>/i);
    const text = (m ? m[2] : '').trim();
    if (!text) throw new Error('Kein Artikel in der Antwort');
    log(`geputzt: ${raw.length} → ${text.length} Zeichen, Sprache ${m[1] ?? '?'}, ${cost.toFixed(4)} USD`);
    return { text, language: m[1] ?? null, note: null, cost };
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

export async function extract(url) {
  const dir = mkdtempSync(join(tmpdir(), 'ki-'));
  log(`Text holen: ${url}`);
  try {
    const said = await runClaude(PROMPT.replaceAll('{{URL}}', url), dir, ALLOWED);
    const cost = said.cost;
    const answer = lastJson(said.text);
    const status = ['ok', 'partial', 'failed'].includes(answer.status) ? answer.status : 'failed';
    // Was Claude selbst meldet, bevor wir den Text zusammensetzen: Das trennt „Seite nicht
    // geladen“ von „Absätze nicht gefunden“ von „Nummern passen nicht zur Seite“.
    log(
      `claude meldet: status=${answer.status ?? 'fehlt'}, sprache=${answer.language ?? '?'}, ` +
        `datei=${answer.file ?? 'fehlt'}, bloecke=${answer.blocks ? `"${answer.blocks}"` : 'keine'}` +
        `${answer.note ? `, hinweis="${String(answer.note).slice(0, 200)}"` : ''}`,
    );
    let text = '';
    if (status !== 'failed') {
      const file = resolve(dir, String(answer.file ?? 'page.html'));
      if (!file.startsWith(dir + '/') || !existsSync(file)) throw new Error('Seite nicht gespeichert');
      text = cut(readFileSync(file, 'utf8'), answer.blocks ?? '');
      log(`Text zusammengesetzt: ${text.length} Zeichen aus "${answer.blocks ?? ''}"`);
    }
    const result = {
      status: text || status === 'failed' ? status : 'failed',
      text,
      language: answer.language ?? null,
      title: answer.title ?? null,
      note: answer.note ?? (text || status === 'failed' ? null : 'Kein Text ausgewählt'),
      cost,
    };
    log(
      `Antwort an Questlog: status=${result.status}, ${result.text.length} Zeichen, ` +
        `${cost.toFixed(4)} USD` +
        `${result.note ? `, hinweis="${String(result.note).slice(0, 200)}"` : ''}`,
    );
    return result;
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

function reply(res, code, body) {
  res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify(body));
}

/** Ein Auftrag nach dem anderen, je Spur. */
function enqueue(res, work, lane = 'jobs') {
  const job = lanes[lane].then(work);
  lanes[lane] = job.catch(() => {});
  job.then(
    (result) => reply(res, 200, result),
    (e) => {
      console.error(`${new Date().toISOString()} Auftrag fehlgeschlagen: ${e.message}`);
      reply(res, e.unavailable ? 503 : 502, { error: e.message.slice(0, 300) });
    },
  );
}

/**
 * Prüft beim Start, ob die Zugangsdaten gelten: ein Aufruf von /v1/models, der nichts kostet, weil
 * er kein Modell befragt. So steht im Log, ob der Container arbeiten kann – nicht erst beim ersten
 * Artikel. Ohne Schlüssel gar nicht erst fragen.
 */
export async function checkLogin(fetchJson = fetch) {
  const key = process.env.ANTHROPIC_API_KEY;
  const token = process.env.CLAUDE_CODE_OAUTH_TOKEN;
  if (!key && !token) {
    log('keine Zugangsdaten gesetzt: ANTHROPIC_API_KEY oder CLAUDE_CODE_OAUTH_TOKEN fehlt, jeder Auftrag wird scheitern');
    return false;
  }
  if (key && token) {
    log('Achtung: ANTHROPIC_API_KEY und CLAUDE_CODE_OAUTH_TOKEN sind beide gesetzt; Claude nimmt den Schlüssel');
  }
  const headers = key
    ? { 'x-api-key': key, 'anthropic-version': '2023-06-01' }
    : { authorization: `Bearer ${token}`, 'anthropic-version': '2023-06-01' };
  try {
    const res = await fetchJson('https://api.anthropic.com/v1/models?limit=1', { headers });
    if (res.ok) {
      log(`angemeldet, Zugangsdaten gelten (${key ? 'ANTHROPIC_API_KEY' : 'CLAUDE_CODE_OAUTH_TOKEN'})`);
      return true;
    }
    const body = await res.text().catch(() => '');
    log(`Zugangsdaten abgelehnt: HTTP ${res.status} ${body.slice(0, 200)}`);
    if (res.status === 401 && token && !key) {
      log('ein Token aus einer Sandbox gilt draußen nicht: Schlüssel aus der Console nehmen und als ANTHROPIC_API_KEY setzen');
    }
    return false;
  } catch (e) {
    log(`Anmeldung nicht prüfbar: ${e.message}`);
    return false;
  }
}

/**
 * Antwortet auf eine Frage zu einem Artikel. Ohne Sitzung: Die App besitzt das Gespräch und
 * schickt es jedes Mal mit, hier bleibt nichts liegen.
 */
/**
 * Wonach gerade gesucht wird, oder null. Eine einzige Veränderliche reicht, weil die Chat-Spur
 * immer nur ein Gespräch gleichzeitig bedient.
 * ponytail: eine Suche gleichzeitig; bei mehreren Spuren müsste das je Auftrag stehen.
 */
let searching = null;

export async function chat(context, messages) {
  const dir = mkdtempSync(join(tmpdir(), 'ki-'));
  const verlauf = messages
    .map((m) => `${m.role === 'ki' ? 'Du' : 'Leser'}: ${m.text}`)
    .join('\n\n');
  log(`chat: ${messages.length} Beiträge, ${context.length} Zeichen Zusammenhang`);
  try {
    const task = CHAT.replace('{{CONTEXT}}', () => context).replace(
      '{{VERLAUF}}',
      () => verlauf,
    );
    const { text: answer, cost } = await runClaude(
      task,
      dir,
      CHAT_TOOLS,
      CHAT_TURNS,
      (tool, input) => {
        if (tool !== 'WebSearch') return;
        searching = String(input?.query ?? '').slice(0, 120);
        log(`chat sucht: ${searching}`);
      },
    );
    const m = answer.match(/<antwort>([\s\S]*?)<\/antwort>/);
    const result = (m ? m[1] : '').trim();
    if (!result) throw new Error('Keine Antwort in der Antwort');
    log(`chat beantwortet: ${result.length} Zeichen, ${cost.toFixed(4)} USD`);
    return { text: result, cost };
  } finally {
    searching = null;
    rmSync(dir, { recursive: true, force: true });
  }
}

export const server = createServer((req, res) => {
  if (req.method === 'GET' && req.url === '/health') return reply(res, 200, { status: 'up' });
  // Der Standard-Prompt, damit die App ihn zeigen und zu ihm zurückkehren kann.
  // Wonach gerade gesucht wird. Die App fragt das beim Nachladen des Verlaufs ab, damit im
  // Gespräch steht, womit Claude sich beschäftigt, statt nur „denkt nach“.
  if (req.method === 'GET' && req.url === '/chat/live')
    return reply(res, 200, { query: searching });
  if (req.method === 'GET' && req.url === '/summarize/prompt')
    return reply(res, 200, { prompt: SUMMARIZE, version: promptId(SUMMARIZE) });
  if (req.method !== 'POST' || !['/extract', '/translate', '/clean', '/summarize', '/chat'].includes(req.url)) return reply(res, 404, { error: 'unbekannt' });
  let body = '';
  req.on('data', (d) => (body += d));
  req.on('end', () => {
    let input;
    try {
      input = JSON.parse(body);
    } catch {
      return reply(res, 400, { error: 'JSON erwartet' });
    }
    if (req.url === '/clean') {
      const raw = typeof input.text === 'string' ? input.text.trim() : '';
      if (!raw || raw.length > MAX_RAW) return reply(res, 400, { error: `Text mit 1 bis ${MAX_RAW} Zeichen erwartet` });
      return enqueue(res, () => clean(raw));
    }
    if (req.url === '/summarize') {
      const text = typeof input.text === 'string' ? input.text.trim() : '';
      if (!text || text.length > MAX_TEXT) return reply(res, 400, { error: `Text mit 1 bis ${MAX_TEXT} Zeichen erwartet` });
      const prompt = typeof input.prompt === 'string' ? input.prompt : '';
      if (prompt.length > MAX_PROMPT) return reply(res, 400, { error: `Prompt mit höchstens ${MAX_PROMPT} Zeichen erwartet` });
      if (prompt.trim() && !prompt.includes('{{TEXT}}')) return reply(res, 400, { error: 'Prompt ohne {{TEXT}} bekommt den Artikel nicht zu sehen' });
      return enqueue(res, () => summarize(text, prompt));
    }
    if (req.url === '/chat') {
      const context = typeof input.context === 'string' ? input.context.trim() : '';
      const messages = Array.isArray(input.messages) ? input.messages : [];
      const said = messages.filter((m) => m && typeof m.text === 'string' && m.text.trim());
      if (!context || context.length > MAX_TEXT) return reply(res, 400, { error: `Zusammenhang mit 1 bis ${MAX_TEXT} Zeichen erwartet` });
      if (!said.length || said.length > MAX_TURNS) return reply(res, 400, { error: `1 bis ${MAX_TURNS} Beiträge erwartet` });
      return enqueue(res, () => chat(context, said), 'chat');
    }
    if (req.url === '/translate') {
      const text = typeof input.text === 'string' ? input.text.trim() : '';
      if (!text || text.length > MAX_TEXT) return reply(res, 400, { error: `Text mit 1 bis ${MAX_TEXT} Zeichen erwartet` });
      return enqueue(res, () => translate(text));
    }
    const url = input.url;
    if (!/^https?:\/\/[^\s'"]+$/.test(url ?? '')) return reply(res, 400, { error: 'http(s)-Adresse erwartet' });
    return enqueue(res, () => extract(url));
  });
});

if (import.meta.url === `file://${process.argv[1]}`) {
  server.requestTimeout = 0;
  server.listen(PORT, () => log(`ki hört auf ${PORT}`));
  checkLogin();
}
