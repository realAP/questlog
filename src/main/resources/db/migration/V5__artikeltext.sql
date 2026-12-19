-- Artikeltext für Vorlesen und Lesezeit (#87, #92). Der Text steht in content_snapshot, die Lesezeit
-- in estimated_minutes; beide Spalten gibt es seit V2.
-- text_status leer heißt: noch nicht versucht. text_attempts zählt Fehlschläge, nach drei bleibt es
-- bei FAILED.
alter table read_later_item
  add column text_status   text,
  add column text_note     text,
  add column text_attempts integer not null default 0,
  add column language      text;

create index read_later_item_without_text on read_later_item (saved_at desc)
  where text_status is null and deleted_at is null and read_at is null and archived_at is null;
