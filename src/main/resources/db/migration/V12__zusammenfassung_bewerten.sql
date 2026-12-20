-- Rückmeldung zur Kurzfassung: Daumen hoch oder runter und ein Satz dazu. Damit lässt sich der
-- Prompt verbessern; summary_version sagt, welche Fassung des Prompts sie geschrieben hat.
alter table read_later_item
  add column summary_version  varchar(32),
  add column summary_vote     varchar(8),
  add column summary_comment  text,
  add column summary_rated_at timestamptz;
