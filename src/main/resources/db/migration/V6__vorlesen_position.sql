-- Vorlesen am Eintrag (#88, #89): welcher Vorlese-Auftrag dazugehört und wo man beim Hören stand.
-- speech_job_id zeigt in das Modul Vorlesen; ohne Fremdschlüssel, die Module bleiben getrennt.
alter table read_later_item
  add column speech_job_id  bigint,
  add column listen_seconds integer not null default 0;
