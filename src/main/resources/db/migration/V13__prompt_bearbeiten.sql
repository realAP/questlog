-- Eigene Fassung eines KI-Prompts. Steht hier nichts, gilt der Prompt aus dem Container.
-- Der Name sagt, welcher: heute nur „summarize“.
create table ki_prompt (
  name       varchar(32)  primary key,
  text       text         not null,
  changed_at timestamptz  not null
);
