-- Was ein Artikel bei Claude gekostet hat (#92 Folgewunsch): Text holen, putzen, übersetzen.
-- In Mikro-Dollar, damit nichts gerundet verlorengeht. MOSS rechnet eigene Zeichen ab, die
-- stehen schon in speech_job.billed_characters.
alter table read_later_item
  add column ki_cost_micros bigint not null default 0;
