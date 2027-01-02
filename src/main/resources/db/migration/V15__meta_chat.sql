-- Das übergeordnete Gespräch gehört zu keinem Artikel, sondern zur ganzen Sammlung.
-- Es steckt in derselben Tabelle: item_id bleibt dann leer.
alter table chat_message alter column item_id drop not null;
