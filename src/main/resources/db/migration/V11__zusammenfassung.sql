-- Die Spalte summary gibt es seit V2, sie blieb bisher leer. Jetzt schreibt die KI hinein.
-- summary_attempts zählt vergebliche Versuche, damit ein Text, an dem es immer scheitert, nicht
-- endlos Geld kostet.
alter table read_later_item
  add column summary_attempts integer not null default 0;
