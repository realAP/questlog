// Read Later: Sheets, Wischen zum Abhaken mit Rückgängig, Tag-Editor und Tag-Verwaltung.
// Die Seiten kommen vom Server; hier liegt nur, was im Browser passieren muss.
(() => {
  const SHORT = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const ROW_OUT = SHORT ? 50 : 400; // Zeile klappt weg
  const SWIPE = 0.3; // so weit nach rechts, dann gilt die Zeile als gelesen
  const MOMENT = SHORT ? 300 : 1400;

  function csrf() {
    const meta = document.querySelector('meta[name="csrf"]');
    return meta ? { [meta.dataset.header]: meta.content } : {};
  }

  async function post(url, data = {}) {
    const response = await fetch(url, {
      method: 'POST',
      headers: { ...csrf(), 'HX-Request': 'true', 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams(data),
    });
    if (!response.ok) throw new Error(`${url}: ${response.status}`);
    return response;
  }

  // Lädt Liste und Zähler neu, ohne Suchfeld und Fokus anzufassen
  async function refresh() {
    const html = await (await fetch(location.pathname + location.search)).text();
    const fresh = new DOMParser().parseFromString(html, 'text/html');
    for (const id of ['rl-results', 'rl-count']) {
      const now = document.getElementById(id);
      const next = fresh.getElementById(id);
      if (now && next) {
        now.replaceWith(next);
        if (window.htmx) window.htmx.process(next);
      }
    }
  }

  // Titel kommen erst nach dem Speichern aus der Seite. Wir holen nur die Texte und schreiben sie
  // in die Zeilen, die noch warten. Die Liste auszutauschen wäre kürzer, verschluckt aber Tipper
  // und baut die Sheets neu auf.
  async function freshTitles() {
    const waiting = document.querySelectorAll('.rl-title.rl-loading');
    if (!waiting.length) return;
    const response = await fetch(location.pathname + location.search);
    if (!response.ok) return;
    const fresh = new DOMParser().parseFromString(await response.text(), 'text/html');
    for (const now of waiting) {
      const row = now.closest('[data-id]');
      const next = fresh.querySelector(`.rl-row[data-id="${row.dataset.id}"] .rl-title`);
      if (!next) {
        // Die Zeile ist weg, etwa weil sie abgehakt wurde. Nichts mehr abzuwarten.
        now.classList.remove('rl-loading');
      } else if (!next.classList.contains('rl-loading')) {
        now.textContent = next.textContent.trim();
        now.classList.remove('rl-loading');
      }
    }
  }

  setInterval(() => freshTitles().catch(() => {}), 3000);

  const lines = (value) => (value ? value.split('\n').filter(Boolean) : []);
  const same = (a, b) => a.toLowerCase() === b.toLowerCase();

  // htmx bekommt das CSRF-Token für alles, was nicht GET ist
  document.addEventListener('htmx:configRequest', (event) => Object.assign(event.detail.headers, csrf()));

  document.addEventListener('alpine:init', () => {
    const Alpine = window.Alpine;

    Alpine.store('toast', {
      text: '',
      label: '',
      action: null,
      timer: null,
      show(text, label = '', action = null) {
        clearTimeout(this.timer);
        this.text = text;
        this.label = label;
        this.action = action;
        this.timer = setTimeout(() => this.hide(), 3500);
      },
      hide() {
        this.text = '';
        this.action = null;
      },
      run() {
        const action = this.action;
        this.hide();
        if (action) action();
      },
      // Rückmeldung nach einer Weiterleitung, vom Server ins Element geschrieben
      fromServer(el) {
        const { text, label, url, link } = el.dataset;
        let action = null;
        if (label && link === 'true') action = () => { location.href = url; };
        else if (label) action = () => document.getElementById('rl-toast-action').submit();
        this.show(text, label || '', action);
      },
    });

    Alpine.data('readLater', () => ({
      sheet: null,
      moment: false,
      init() {
        window.addEventListener('keydown', (event) => {
          if (event.key === 'Escape') this.sheet = null;
        });
        this.swipe(this.$el);
      },
      // Nach rechts wischen = gelesen. Die Liste wird nach jedem Abhaken neu geladen,
      // deshalb hört der Container zu und nicht die einzelne Zeile.
      swipe(root) {
        let drag = null;
        let swallow = false;
        root.addEventListener('pointerdown', (event) => {
          const inner = event.target.closest('.rl-row[data-read="false"] .rl-inner');
          if (!inner || event.button > 0 || event.target.closest('.rl-arrow, .rl-hcheck')) return;
          drag = { inner, x: event.clientX, y: event.clientY, dx: 0, moving: false };
        });
        root.addEventListener('pointermove', (event) => {
          if (!drag) return;
          const dx = event.clientX - drag.x;
          const dy = event.clientY - drag.y;
          if (!drag.moving) {
            if (Math.abs(dy) > 10 && Math.abs(dy) > Math.abs(dx)) { drag = null; return; }
            if (dx < 10 || Math.abs(dx) < Math.abs(dy)) return;
            drag.moving = true;
            drag.inner.style.transition = 'none';
          }
          drag.dx = Math.max(0, dx);
          drag.inner.style.transform = `translateX(${drag.dx}px)`;
        });
        const end = () => {
          if (!drag) return;
          const { inner, dx, moving } = drag;
          drag = null;
          if (!moving) return;
          swallow = true;
          setTimeout(() => { swallow = false; }, 80);
          inner.style.transition = '';
          if (dx > inner.offsetWidth * SWIPE) {
            inner.style.transform = 'translateX(100%)';
            this.check(inner.closest('.rl-row'));
          } else {
            inner.style.transform = '';
          }
        };
        root.addEventListener('pointerup', end);
        root.addEventListener('pointercancel', end);
        // Nach dem Wischen keinen Artikel öffnen
        root.addEventListener('click', (event) => {
          if (swallow && event.target.closest('.rl-row')) event.preventDefault();
        }, true);
      },
      // Sheet auf. Beim Einfügen steht der Link meistens schon in der Zwischenablage, also holen
      // wir ihn. Das Lesen startet noch im Klick: Handy-Browser erlauben es nur, solange die
      // Berührung zählt, nach dem ersten await ist die Geste vorbei. Klappt es nicht, bleibt das
      // Feld leer, dann tippt man eben.
      async open(name) {
        const clipboard =
          name === 'add' && navigator.clipboard
            ? navigator.clipboard.readText().catch(() => '')
            : null;
        this.sheet = name;
        await this.$nextTick();
        const field = document.querySelector(`[data-sheet="${name}"] [data-autofocus]`);
        if (field) field.focus();
        if (!clipboard || !field || field.value) return;
        const text = (await clipboard).trim();
        if (/^https?:\/\/\S+$/.test(text)) {
          field.value = text;
          field.select();
        }
      },
      // Abhaken aus der Liste (Wischen oder Haken am Desktop): Zeile klappt weg, Toast mit Rückgängig
      check(row) {
        row.classList.add('rl-leaving');
        const id = row.dataset.id;
        setTimeout(async () => {
          try {
            await post(`/read-later/${id}/gelesen`);
            await refresh();
            Alpine.store('toast').show('Gelesen', 'Rückgängig', async () => {
              await post(`/read-later/${id}/ungelesen`);
              await refresh();
            });
          } catch {
            row.classList.remove('rl-leaving');
            row.querySelector('.rl-inner').style.transform = '';
            Alpine.store('toast').show('Hat nicht geklappt, bitte nochmal');
          }
        }, ROW_OUT);
      },
      // Gelesen im Detail: kurzer Moment mit Haken, dann zurück zur Liste
      celebrate(form) {
        this.moment = true;
        setTimeout(() => form.submit(), MOMENT);
      },
    }));

    // Tags vergeben: im Detail sofort gespeichert, beim Einfügen als Formularfelder
    // Vorlesen im Detail: Kachel „Vorlesen“ blendet den Player unten ein und aus.
    // Die Position geht an den Server (beim Pausieren, alle 10 s, beim Verlassen),
    // damit es auf jedem Gerät dort weitergeht.
    const SPEEDS = [1, 1.25, 1.5, 1.75, 2, 0.75];
    const clock = (value) => {
      const all = Math.max(0, Math.floor(value || 0));
      const h = Math.floor(all / 3600);
      const m = Math.floor(all / 60) % 60;
      const sec = String(all % 60).padStart(2, '0');
      return h ? `${h}:${String(m).padStart(2, '0')}:${sec}` : `${m}:${sec}`;
    };
    // Der Player gehört zur Seite, nicht zum Detail: Das Audio liegt als eigenes Objekt im Store und
    // überlebt deshalb jeden Seitenwechsel (htmx tauscht nur den Inhalt). Wer gerade läuft, bleibt
    // laufen, auch wenn man einen anderen Artikel aufmacht; die kleine Leiste führt zurück.
    Alpine.store('listen', {
      item: '',
      title: '',
      href: '',
      open: false,
      ask: false,
      playing: false,
      kind: '',
      src: '',
      autoplay: false,
      pos: 0,
      total: 0,
      speed: Number(localStorage.getItem('rl-speed')) || 1,
      saved: -1,
      audio: null,
      clock,
      init() {
        const audio = new Audio();
        audio.preload = 'none';
        this.audio = audio;
        audio.addEventListener('loadedmetadata', () => {
          if (Number.isFinite(audio.duration)) this.total = audio.duration;
          if (this.pos > 0 && this.pos < this.total - 1) audio.currentTime = this.pos;
        });
        audio.addEventListener('timeupdate', () => {
          this.pos = audio.currentTime;
          if (Math.abs(this.pos - this.saved) >= 10) this.save();
        });
        audio.addEventListener('play', () => { this.playing = true; });
        audio.addEventListener('pause', () => { this.playing = false; this.save(); });
        audio.addEventListener('ended', () => { this.playing = false; this.pos = 0; this.save(); });
        window.addEventListener('pagehide', () => this.save(true));
      },
      // Gehört dieser Eintrag zu dem, was gerade geladen ist?
      mine(item) {
        return String(item) === String(this.item);
      },
      // Läuft etwas, das woanders hingehört? Dann zeigt die Seite die kleine Leiste.
      elsewhere(item) {
        return Boolean(this.item) && Boolean(this.src) && !this.mine(item);
      },
      // Die Kachel eines Artikels ist fertig (beim Laden oder nachdem htmx sie getauscht hat).
      // Ein anderer Artikel darf das Laufende nicht verdrängen; eine andere Fassung schon.
      arrive(data) {
        if (this.elsewhere(data.item) && this.playing) return;
        if (!this.mine(data.item) || data.kind !== this.kind) {
          if (!this.mine(data.item)) this.stop();
          this.item = data.item;
          this.title = data.title;
          this.href = data.href;
          this.kind = data.kind;
          this.src = data.src;
          this.total = Number(data.seconds) || 0;
          this.pos = Number(data.position) || 0;
          this.saved = Math.floor(this.pos);
          if (this.autoplay) { this.autoplay = false; this.open = true; this.play(); }
          return;
        }
        this.title = data.title;
        this.href = data.href;
        if (data.seconds && !this.total) this.total = Number(data.seconds);
        if (!this.playing && data.position) this.pos = Number(data.position);
      },
      // Kachel noch nicht fertig, etwa nach dem Wechsel auf eine neue Fassung: Player zu.
      away(item) {
        if (!this.mine(item)) return;
        if (this.open) this.hide();
        this.kind = '';
        this.src = '';
        this.autoplay = false;
      },
      // Alles stehen lassen: anderer Artikel, oder die kleine Leiste wird weggetippt
      stop() {
        this.audio.pause();
        this.audio.removeAttribute('src');
        this.audio.load();
        this.open = false;
        this.playing = false;
      },
      close() {
        this.save();
        this.stop();
        this.item = '';
        this.title = '';
        this.kind = '';
        this.src = '';
        this.pos = 0;
        this.total = 0;
      },
      // Fassung wählen (Sheet oder Player); die Kachel kommt frisch vom Server
      choose(item, kind) {
        this.ask = false;
        window.htmx.ajax('POST', `/read-later/${item}/vorlesen?fassung=${kind}`, { target: '#rl-tiles', swap: 'outerHTML' });
      },
      switchTo(kind) {
        if (kind === this.kind) return;
        this.save();
        this.autoplay = true;
        this.choose(this.item, kind);
      },
      line(item) {
        if (!this.mine(item)) return '';
        if (this.open) return `${clock(this.pos)} / ${clock(this.total)}`;
        if (this.pos > 0 && this.pos < this.total) return `noch ${clock(this.total - this.pos)}`;
        return this.total ? clock(this.total) : 'bereit';
      },
      // Zeile der kleinen Leiste: wo wir stehen, wie lang, welche Fassung
      miniLine() {
        const kind = this.kind === 'GERMAN' ? 'Deutsch' : 'Original';
        return `${clock(this.pos)} / ${clock(this.total)} · ${kind}`;
      },
      percent() {
        return this.total ? Math.min(100, (this.pos / this.total) * 100) : 0;
      },
      speedText() {
        return `${String(this.speed).replace('.', ',')}×`;
      },
      toggle(item) {
        if (this.open && this.mine(item)) this.hide();
        else { this.open = true; this.play(); }
      },
      hide() {
        this.audio.pause();
        this.open = false;
      },
      play() {
        const audio = this.audio;
        if (!audio.getAttribute('src')) {
          audio.src = this.src;
          this.media();
        }
        audio.playbackRate = this.speed;
        audio.play().catch(() => { this.playing = false; });
      },
      playPause() {
        if (this.audio.paused) this.play();
        else this.audio.pause();
      },
      skip(seconds) {
        this.seek(this.pos + seconds);
      },
      seek(seconds) {
        const to = Math.max(0, Math.min(this.total || 0, seconds));
        this.pos = to;
        if (this.audio.getAttribute('src') && this.audio.readyState > 0) this.audio.currentTime = to;
        this.save();
      },
      grab(event, bar) {
        const box = bar.getBoundingClientRect();
        const at = (x) => this.seek(((x - box.left) / box.width) * this.total);
        at(event.clientX);
        const move = (e) => at(e.clientX);
        const up = () => {
          window.removeEventListener('pointermove', move);
          window.removeEventListener('pointerup', up);
        };
        window.addEventListener('pointermove', move);
        window.addEventListener('pointerup', up);
      },
      faster() {
        this.speed = SPEEDS[(SPEEDS.indexOf(this.speed) + 1) % SPEEDS.length];
        localStorage.setItem('rl-speed', this.speed);
        this.audio.playbackRate = this.speed;
      },
      save(leaving = false) {
        const seconds = Math.floor(this.pos);
        if (!this.item || !this.kind || seconds === this.saved) return;
        this.saved = seconds;
        fetch(`/read-later/${this.item}/position`, {
          method: 'POST',
          keepalive: leaving,
          headers: { ...csrf(), 'Content-Type': 'application/x-www-form-urlencoded' },
          body: new URLSearchParams({ seconds, fassung: this.kind }),
        }).catch(() => { this.saved = -1; });
      },
      // Sperrbildschirm und Kopfhörertasten
      media() {
        if (!('mediaSession' in navigator)) return;
        navigator.mediaSession.metadata = new window.MediaMetadata({ title: this.title, artist: 'Questlog · Vorlesen' });
        navigator.mediaSession.setActionHandler('play', () => this.play());
        navigator.mediaSession.setActionHandler('pause', () => this.audio.pause());
        navigator.mediaSession.setActionHandler('seekbackward', () => this.skip(-15));
        navigator.mediaSession.setActionHandler('seekforward', () => this.skip(15));
      },
    });

    // Langer Titel im Player läuft langsam hin und her, statt abgeschnitten zu werden
    Alpine.data('marquee', () => ({
      init() {
        this.$nextTick(() => this.run());
        this.$watch('$store.listen.open', () => this.$nextTick(() => this.run()));
      },
      run() {
        const box = this.$el;
        const text = box.firstElementChild;
        if (!text || !box.clientWidth) return;
        const over = text.scrollWidth - box.clientWidth;
        box.classList.toggle('rl-run', over > 0);
        if (over > 0) {
          box.style.setProperty('--x', `${-over - 18}px`);
          box.style.setProperty('--d', `${Math.max(6, over / 18)}s`);
        }
      },
    }));

    Alpine.data('tagEditor', () => ({
      tags: [],
      names: [],
      q: '',
      item: null,
      init() {
        this.tags = lines(this.$el.dataset.tags);
        this.names = lines(document.querySelector('[data-tag-names]')?.dataset.tagNames);
        this.item = this.$el.dataset.item || null;
      },
      has(name) {
        return this.tags.some((tag) => same(tag, name));
      },
      suggestions(limit) {
        const query = this.q.trim().toLowerCase();
        return this.names
          .filter((name) => !this.has(name) && (!query || name.toLowerCase().includes(query)))
          .slice(0, limit);
      },
      get exact() {
        const query = this.q.trim();
        return !query || this.names.some((name) => same(name, query)) || this.has(query);
      },
      async toggle(name) {
        if (this.has(name)) await this.remove(name);
        else await this.add(name);
      },
      async addTyped() {
        const query = this.q.trim();
        if (!query) return;
        await this.add(this.names.find((name) => same(name, query)) || query);
        this.q = '';
      },
      async add(name) {
        if (this.has(name)) return;
        if (this.item) {
          this.tags = await (await post(`/read-later/${this.item}/tags`, { name })).json();
        } else {
          this.tags = [...this.tags, name];
        }
        if (!this.names.some((known) => same(known, name))) this.names = [...this.names, name];
        this.q = '';
      },
      async remove(name) {
        if (this.item) {
          this.tags = await (await post(`/read-later/${this.item}/tags/entfernen`, { name })).json();
        } else {
          this.tags = this.tags.filter((tag) => !same(tag, name));
        }
      },
    }));

    // Tags verwalten: Rückfrage in der Zeile, Umbenennen im Sheet
    Alpine.data('tagAdmin', () => ({
      confirm: null,
      editing: null,
      name: '',
      names: [],
      init() {
        this.names = lines(document.querySelector('[data-tag-names]')?.dataset.tagNames);
      },
      edit(row) {
        this.confirm = null;
        this.editing = { id: row.dataset.id, name: row.dataset.name, count: Number(row.dataset.count) };
        this.name = row.dataset.name;
      },
      get other() {
        const wanted = this.name.trim();
        if (!this.editing || !wanted) return null;
        return this.names.find((known) => known !== this.editing.name && same(known, wanted)) || null;
      },
      get hint() {
        if (this.other) return `„${this.other}“ gibt es schon. Speichern führt beide zusammen.`;
        if (!this.editing) return '';
        const n = this.editing.count;
        return `Wird bei ${n} ${n === 1 ? 'Eintrag' : 'Einträgen'} geändert.`;
      },
    }));

    // Bookmarklet: öffnet ein kleines Fenster dieser App, das Token bleibt hier
    Alpine.data('bookmarklet', () => ({
      init() {
        const target = JSON.stringify(`${location.origin}/read-later/teilen?url=`);
        this.$el.href = 'javascript:(()=>{window.open(' + target
          + "+encodeURIComponent(location.href)+'&title='+encodeURIComponent(document.title),"
          + "'questlog','width=440,height=380')})()";
      },
    }));
  });
})();

/** Der Verlauf steht unten: Das Neueste soll zu sehen sein, ohne zu scrollen. */
function talkToEnd() {
  const flow = document.querySelector('.rl-tflow');
  if (flow) flow.scrollTop = flow.scrollHeight;
}
document.addEventListener('DOMContentLoaded', talkToEnd);
document.body.addEventListener('htmx:afterSwap', talkToEnd);

/** Startfrage antippen: Text ins Feld und abschicken. Kein Alpine nötig, das Formular steht da. */
function askThis(button) {
  const form = document.querySelector('.rl-ask');
  if (!form) return;
  form.querySelector('textarea').value = button.textContent.trim();
  form.requestSubmit();
}
