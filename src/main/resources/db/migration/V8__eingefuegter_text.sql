-- Rohtext, den der User selbst eingefügt hat (#92-Nachtrag). Steht hier, bis die KI ihn
-- geputzt hat; danach wird die Spalte wieder geleert und article_text ist gefüllt.
alter table read_later_item
  add column pasted_text text;
