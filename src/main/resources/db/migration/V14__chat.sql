-- Gespräche über einen Artikel. Eine Zeile je Beitrag, der Verlauf ergibt sich aus der Zeit.
-- Die Antwort kommt nach: Eine Frage steht hier, bevor die KI gearbeitet hat.
create table chat_message (
  id        bigserial    primary key,
  item_id   bigint       not null references read_later_item (id) on delete cascade,
  role      varchar(8)   not null,
  text      text,
  asked_at  timestamptz  not null,
  failed    boolean      not null default false
);

create index chat_message_item_idx on chat_message (item_id, asked_at);
