-- Gelöschte Einträge bleiben kurz stehen, damit „Rückgängig“ sie zurückholen kann.
-- Nachts werden sie endgültig entfernt, ebenso sofort, wenn derselbe Link neu gespeichert wird.
alter table read_later_item add column deleted_at timestamptz;
