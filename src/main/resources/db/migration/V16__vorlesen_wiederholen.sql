-- MOSS lässt einen Auftrag auch mal an sich selbst scheitern („inference request failed“), oft
-- Sekunden nach der Abgabe. Dann lohnt ein zweiter Anlauf. Der Zähler begrenzt ihn, damit ein
-- wirklich unmöglicher Text nicht endlos gegen eine kostenpflichtige Schnittstelle läuft.
alter table speech_job
  add column attempts integer not null default 0;
