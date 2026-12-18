// Symbole und Vergrößern per Klick für die Mocks.
// basket, washer, check, clock, plus, back stammen aus templates/fragments/icons.html.
// Neu in derselben Strichart: book, doc, play, link, chat, bell, search, sort, external, archive, flag, sparkle.
const ICONS = {
  basket: '<path d="M3.5 9.5h17"/><path d="M5 9.5l1.4 9.2a1.5 1.5 0 0 0 1.5 1.3h8.2a1.5 1.5 0 0 0 1.5-1.3L19 9.5"/><path d="M8 9.5l2-5M16 9.5l-2-5"/><path d="M9.5 13v3.5M14.5 13v3.5"/>',
  washer: '<rect x="4" y="3" width="16" height="18" rx="2.5"/><path d="M4 7.5h16"/><circle cx="12" cy="14" r="4"/><path d="M7 5.25h.01M9.5 5.25h.01"/>',
  check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
  clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  back: '<path d="M14.5 5.5L8 12l6.5 6.5"/>',
  book: '<path d="M4 5.5A1.5 1.5 0 0 1 5.5 4H11v15H5.5A1.5 1.5 0 0 0 4 20.5z"/><path d="M20 5.5A1.5 1.5 0 0 0 18.5 4H13v15h5.5a1.5 1.5 0 0 1 1.5 1.5z"/>',
  doc: '<path d="M7 3.5h7l4.5 4.5v11a1.5 1.5 0 0 1-1.5 1.5H7A1.5 1.5 0 0 1 5.5 19V5A1.5 1.5 0 0 1 7 3.5z"/><path d="M14 3.5V8h4.5M9 12.5h6M9 16h4"/>',
  play: '<rect x="3" y="5" width="18" height="14" rx="3.5"/><path d="M10.5 9.3v5.4l4.5-2.7z"/>',
  link: '<path d="M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1"/><path d="M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"/>',
  chat: '<path d="M5 5.5h14a1.5 1.5 0 0 1 1.5 1.5v8.5a1.5 1.5 0 0 1-1.5 1.5h-7l-4.5 3.5V17H5a1.5 1.5 0 0 1-1.5-1.5V7A1.5 1.5 0 0 1 5 5.5z"/>',
  bell: '<path d="M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15z"/><path d="M10 20.5a2 2 0 0 0 4 0"/>',
  search: '<circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4"/>',
  sort: '<path d="M7 5v14M4 16l3 3 3-3M17 19V5M14 8l3-3 3 3"/>',
  external: '<path d="M14 4.5h5.5V10M19.5 4.5L11 13"/><path d="M18 14v4.5a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 4 18.5v-11A1.5 1.5 0 0 1 5.5 6H10"/>',
  archive: '<rect x="3.5" y="4.5" width="17" height="4.5" rx="1.2"/><path d="M5 9v9.5A1.5 1.5 0 0 0 6.5 20h11a1.5 1.5 0 0 0 1.5-1.5V9M10 13h4"/>',
  flag: '<path d="M6 20.5V4.5M6 5h11l-2.5 4L17 13H6"/>',
  sparkle: '<path d="M12 3.5c.6 4.2 2.3 5.9 6.5 6.5-4.2.6-5.9 2.3-6.5 6.5-.6-4.2-2.3-5.9-6.5-6.5 4.2-.6 5.9-2.3 6.5-6.5z"/>',
};
const LOGO = '<svg viewBox="0 0 100 100" width="28" height="28" aria-hidden="true"><rect width="100" height="100" rx="23" fill="#2a2724"/><circle cx="50" cy="50" r="30" fill="none" stroke="#4a4541" stroke-width="9"/><circle cx="50" cy="50" r="30" fill="none" stroke="#7fc4ab" stroke-width="9" stroke-linecap="round" pathLength="100" stroke-dasharray="75 100" transform="rotate(-90 50 50)"/><circle cx="50" cy="50" r="5" fill="#f2ede4"/></svg>';

// <svg data-i="book"></svg> bekommt den Inhalt des Symbols.
document.querySelectorAll('svg[data-i]').forEach(svg => {
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.classList.add('i');
  svg.innerHTML = ICONS[svg.dataset.i] || '';
});
document.querySelectorAll('[data-logo]').forEach(el => { el.innerHTML = LOGO; });

// Handyrahmen und Statuszeile.
document.querySelectorAll('.phone').forEach(phone => {
  phone.insertAdjacentHTML('afterbegin', '<div class="status"><span>9:41</span><span class="isl"></span></div>');
  phone.insertAdjacentHTML('beforeend', '<div class="homebar"></div>');
});
document.querySelectorAll('.desk').forEach(desk => {
  desk.insertAdjacentHTML('afterbegin', `<div class="chrome"><i></i><i></i><i></i><span>questlog.example.de${desk.dataset.url || '/'}</span></div>`);
});

// Klick auf einen Rahmen zeigt ihn in voller Größe.
const big = document.createElement('div');
big.id = 'big';
document.body.append(big);
document.querySelectorAll('figure').forEach(fig => fig.addEventListener('click', () => {
  big.replaceChildren(fig.querySelector('.frame, .dframe').cloneNode(true));
  big.classList.add('open');
}));
big.addEventListener('click', () => big.classList.remove('open'));
document.addEventListener('keydown', e => { if (e.key === 'Escape') big.classList.remove('open'); });
