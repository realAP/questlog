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
      open(name) {
        this.sheet = name;
        this.$nextTick(() => {
          const field = document.querySelector(`[data-sheet="${name}"] [data-autofocus]`);
          if (field) field.focus();
        });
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
