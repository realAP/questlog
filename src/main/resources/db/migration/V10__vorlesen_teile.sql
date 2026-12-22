-- Lange Artikel passen nicht in einen MOSS-Auftrag (rund 10.000 Zeichen je Anfrage). Sie gehen
-- jetzt stückweise hin; part_index sagt, welches Stück als Nächstes dran ist.
alter table speech_job
  add column part_index integer not null default 0;
