import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { blocks, cut, list, parseRanges } from './tools/blocks.mjs';

const HTML = `<html><head><script>var x</script></head><body>
<nav><ul><li>Start</li></ul></nav><h1>Über  Queues</h1>
<article><p>Erster <b>Absatz</b>.</p><ul><li><p>Punkt eins</p></li><li>Punkt zwei</li></ul>
<p>  </p><p>Letzter Absatz »wörtlich«.</p></article></body></html>`;

test('zerlegt in innerste Absätze, ohne Leeres und Skripte', () => {
  assert.deepEqual(
    blocks(HTML).map((b) => b.text),
    ['Start', 'Über Queues', 'Erster Absatz.', 'Punkt eins', 'Punkt zwei', 'Letzter Absatz »wörtlich«.'],
  );
});

test('Vorschau nummeriert ab 1', () => {
  assert.match(list(HTML), /^\[1\] <li> Start\n\[2\] <h1> Über Queues/);
});

test('cut setzt genau die gewählten Absätze wörtlich zusammen', () => {
  assert.equal(cut(HTML, '2-3,6'), 'Über Queues\n\nErster Absatz.\n\nLetzter Absatz »wörtlich«.');
});

test('Bereiche: sortiert, ohne Doppelte, außerhalb wird ignoriert', () => {
  assert.deepEqual(parseRanges('5,1-2,2,99', 6), [1, 2, 5]);
  assert.throws(() => parseRanges('1;3', 6));
});

test('Server: Auftrag mit falschem Claude endet beim wörtlichen Text', async () => {
  process.env.CLAUDE_BIN = new URL('./fake-claude.sh', import.meta.url).pathname;
  const argsFile = join(tmpdir(), `ki-args-${Date.now()}`);
  process.env.FAKE_ARGS_FILE = argsFile;
  const { server } = await import(`./server.mjs?${Date.now()}`);
  await new Promise((r) => server.listen(0, r));
  const { port } = server.address();
  try {
    const res = await fetch(`http://localhost:${port}/extract`, {
      method: 'POST',
      body: JSON.stringify({ url: 'https://example.org/a' }),
    });
    assert.equal(res.status, 200);
    assert.deepEqual(await res.json(), {
      cost: 0,
      status: 'ok',
      text: 'Titel\n\nErster Absatz.\n\nZweiter Absatz mit »Zitat«.',
      language: 'de',
      title: 'Titel',
      note: null,
    });
    process.env.FAKE_LOGGED_OUT = '1';
    const out = await fetch(`http://localhost:${port}/extract`, {
      method: 'POST',
      body: JSON.stringify({ url: 'https://example.org/b' }),
    });
    delete process.env.FAKE_LOGGED_OUT;
    assert.equal(out.status, 503);
    const de = await fetch(`http://localhost:${port}/translate`, {
      method: 'POST',
      body: JSON.stringify({ text: 'First paragraph.\n\nSecond paragraph.' }),
    });
    assert.equal(de.status, 200);
    assert.deepEqual(await de.json(), { cost: 0, text: 'DE: First paragraph.\n\nDE: Second paragraph.' });

    const empty = await fetch(`http://localhost:${port}/translate`, { method: 'POST', body: '{"text":"  "}' });
    assert.equal(empty.status, 400);

    const bad = await fetch(`http://localhost:${port}/extract`, { method: 'POST', body: '{"url":"file:///etc/passwd"}' });
    assert.equal(bad.status, 400);

    const clean = await fetch(`http://localhost:${port}/clean`, {
      method: 'POST',
      body: JSON.stringify({ text: 'Menü Start\nErster Absatz.\n\nWerbung hier\nZweiter Absatz.' }),
    });
    assert.equal(clean.status, 200);
    const cleaned = await clean.json();
    assert.match(cleaned.text, /Erster Absatz\./);
    assert.match(cleaned.text, /Zweiter Absatz\./);
    assert.doesNotMatch(cleaned.text, /Werbung/);
    assert.equal(cleaned.language, 'de');
    assert.equal(typeof cleaned.cost, 'number');

    const kurz = await fetch(`http://localhost:${port}/summarize`, {
      method: 'POST',
      body: JSON.stringify({ text: 'Queues gehören in die Datenbank.\n\nZweiter Absatz.' }),
    });
    assert.equal(kurz.status, 200);
    const summary = await kurz.json();
    assert.equal(summary.text, 'Queues gehören in die Datenbank.');
    assert.equal(typeof summary.cost, 'number');
    // Die Kennung des Prompts kommt mit, damit Rückmeldungen zuzuordnen sind.
    assert.match(summary.version, /^[0-9a-f]{8}$/);

    const nothing = await fetch(`http://localhost:${port}/summarize`, { method: 'POST', body: '{"text":" "}' });
    assert.equal(nothing.status, 400);

    // Eigener Prompt: Die App darf ihren mitschicken, die Kennung ändert sich dann mit.
    const standard = await (await fetch(`http://localhost:${port}/summarize/prompt`)).json();
    assert.match(standard.prompt, /\{\{TEXT\}\}/);
    const eigen = await fetch(`http://localhost:${port}/summarize`, {
      method: 'POST',
      body: JSON.stringify({
        text: 'Queues gehören in die Datenbank.',
        // „Fasse den Artikel“ und <artikel> braucht der falsche Claude, um zu antworten.
        prompt: 'Fasse den Artikel ganz kurz.\n<artikel>\n{{TEXT}}\n</artikel>',
      }),
    });
    assert.equal(eigen.status, 200);
    assert.notEqual((await eigen.json()).version, standard.version);

    const ohnePlatzhalter = await fetch(`http://localhost:${port}/summarize`, {
      method: 'POST',
      body: JSON.stringify({ text: 'Egal.', prompt: 'Fass zusammen.' }),
    });
    assert.equal(ohnePlatzhalter.status, 400);

    const noRaw = await fetch(`http://localhost:${port}/clean`, { method: 'POST', body: '{"text":"  "}' });
    assert.equal(noRaw.status, 400);

    // Chat: Zusammenhang und Verlauf gehen mit, die Antwort kommt als Text zurück.
    const antwort = await fetch(`http://localhost:${port}/chat`, {
      method: 'POST',
      body: JSON.stringify({
        context: 'Artikel: Queues in der Datenbank.',
        messages: [
          { role: 'user', text: 'Lohnt sich das?' },
          { role: 'ki', text: 'Kommt darauf an.' },
          { role: 'user', text: 'Worauf denn?' },
        ],
      }),
    });
    assert.equal(antwort.status, 200);
    assert.deepEqual(await antwort.json(), { cost: 0, text: 'Dazu: Worauf denn?' });

    const leer = await fetch(`http://localhost:${port}/chat`, {
      method: 'POST',
      body: JSON.stringify({ context: 'Artikel.', messages: [] }),
    });
    assert.equal(leer.status, 400);

    // Während gesucht wird, sagt /chat/live wonach – sonst steht im Gespräch nur „denkt nach“.
    const läuft = fetch(`http://localhost:${port}/chat`, {
      method: 'POST',
      body: JSON.stringify({ context: 'Artikel.', messages: [{ role: 'leser', text: 'Und?' }] }),
    });
    let live = {};
    for (let i = 0; i < 20 && !live.query; i++) {
      await new Promise((r) => setTimeout(r, 50));
      live = await (await fetch(`http://localhost:${port}/chat/live`)).json();
    }
    assert.equal(live.query, 'Kafka Grenzen');
    await läuft;
    // Danach ist nichts mehr unterwegs.
    assert.equal((await (await fetch(`http://localhost:${port}/chat/live`)).json()).query, null);

    // Im Chat darf gesucht, aber nicht abgerufen werden – sonst könnte ein manipulierter
    // Artikel eine Adresse bestimmen und Inhalte der Sammlung daran hängen.
    const args = readFileSync(argsFile, 'utf8');
    assert.match(args, /--allowedTools WebSearch/);
    assert.doesNotMatch(args, /--disallowedTools[^\n]*WebSearch/);
    assert.match(args, /--disallowedTools[^\n]*WebFetch/);
    assert.match(args, /--disallowedTools[^\n]*Bash/);
    assert.match(args, /--max-turns 8/);
  } finally {
    server.close();
  }
});

test('das Image nimmt jeden Prompt mit, den der Server lädt', () => {
  const dir = new URL('.', import.meta.url);
  const server = readFileSync(new URL('server.mjs', dir), 'utf8');
  const docker = readFileSync(new URL('Dockerfile', dir), 'utf8');
  const copied = docker.match(/^COPY ([^\n]*\.md[^\n]*) \.\/$/m)[1].split(' ');
  for (const [, file] of server.matchAll(/new URL\('\.\/([^']+\.md)'/g)) {
    assert.ok(
      copied.includes(file) || copied.includes('*.md'),
      `${file} fehlt im Dockerfile, der Container startet damit nicht`,
    );
  }
});
