// Öffnet eine Seite in Chromium, wartet, bis sie geladen ist, und speichert das fertige HTML.
// Für Seiten, die ihren Text erst per JavaScript nachladen.
//
//   node render.mjs https://example.org/artikel page.html
import { writeFileSync } from 'node:fs';
import { chromium } from 'playwright-core';

const [url, out] = process.argv.slice(2);
if (!/^https?:\/\//.test(url ?? '') || !out) {
  process.stderr.write('Nutzung: render.mjs <http(s)-adresse> <ausgabe.html>\n');
  process.exit(2);
}
const browser = await chromium.launch({
  executablePath: process.env.CHROMIUM_PATH ?? '/usr/bin/chromium',
  args: ['--no-sandbox', '--disable-dev-shm-usage'],
});
try {
  const page = await browser.newPage({ locale: 'de-DE' });
  await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 45_000 });
  await page.waitForLoadState('networkidle', { timeout: 15_000 }).catch(() => {});
  writeFileSync(out, await page.content());
  process.stdout.write(`gespeichert: ${out}\n`);
} finally {
  await browser.close();
}
