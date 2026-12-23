package de.realap.questlog.readlater;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.StringJoiner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Das Gespräch über einen Artikel. Die Frage steht sofort da, die Antwort kommt nach — dazwischen
 * liegt ein Claude-Lauf von einigen Sekunden, den niemand im Browser aussitzen soll.
 *
 * <p>Der Container führt keine Sitzung: Was er wissen muss, steht im Zusammenhang und im Verlauf,
 * und beides schickt diese Klasse bei jeder Frage mit.
 */
@Service
class Chats {

  /** Länger wird kein Gespräch mitgeschickt; was älter ist, hat sich meist erledigt. */
  private static final int MAX_TURNS = 40;

  private static final Logger LOG = LoggerFactory.getLogger(Chats.class);

  private final ChatMessageRepository messages;
  private final ReadLaterItemRepository items;
  private final ChatPartner partner;
  private final TransactionTemplate transaction;
  private final Clock clock;

  Chats(
      ChatMessageRepository messages,
      ReadLaterItemRepository items,
      ChatPartner partner,
      TransactionTemplate transaction,
      Clock clock) {
    this.messages = messages;
    this.items = items;
    this.partner = partner;
    this.transaction = transaction;
    this.clock = clock;
  }

  /** Der Verlauf, ältester Beitrag zuerst. */
  List<ChatMessage> history(long itemId) {
    return messages.findByItemIdOrderByAskedAtAscMessageIdAsc(itemId);
  }

  long count(long itemId) {
    return messages.countByItemId(itemId);
  }

  /** Über wie viele Artikel geredet wurde. */
  long talks() {
    return messages.countTalks();
  }

  /** Die jüngsten Beiträge über alle Artikel, für die Übersicht. */
  List<ChatMessage> recent() {
    return messages.findTop300ByOrderByAskedAtDescMessageIdDesc();
  }

  /**
   * Eine Frage stellen. Sie wird sofort gespeichert, dazu ein leerer Platz für die Antwort.
   *
   * <p>Die Antwort holt {@link #answerLater}, und zwar vom Aufrufer, nicht von hier: Ein Aufruf im
   * selben Objekt geht am Proxy vorbei und liefe dann doch im Vordergrund.
   *
   * @return die Kennung des Platzes, auf den die Antwort gehört
   * @throws IllegalArgumentException bei leerer Frage
   */
  long ask(long itemId, String question) {
    String text = question == null ? "" : question.strip();
    if (text.isEmpty()) {
      throw new IllegalArgumentException("Ohne Frage keine Antwort");
    }
    Instant now = Instant.now(clock);
    long waiting =
        transaction.execute(status -> {
          messages.save(ChatMessage.question(itemId, text, now));
          return messages.save(ChatMessage.pending(itemId, now)).getId();
        });
    LOG.info("Eintrag {}: gefragt, {} Zeichen", itemId, text.length());
    return waiting;
  }

  /** Ein Gespräch wegwerfen; der Artikel bleibt. */
  void clear(long itemId) {
    transaction.executeWithoutResult(status -> messages.deleteByItemId(itemId));
    LOG.info("Eintrag {}: Gespräch gelöscht", itemId);
  }

  /**
   * Die Antwort holen. Läuft im Hintergrund, damit das Abschicken sofort zurückkommt; währenddessen
   * ist keine Transaktion offen.
   */
  @Async
  void answerLater(long itemId, long waitingId) {
    String context = transaction.execute(status -> context(itemId));
    List<ChatPartner.Turn> turns = transaction.execute(status -> turns(itemId, waitingId));
    if (context == null || turns == null || turns.isEmpty()) {
      return;
    }
    try {
      ChatPartner.Answer answer = partner.answer(context, turns);
      save(itemId, waitingId, answer);
      LOG.info("Eintrag {}: geantwortet, {} Zeichen", itemId, answer.text().length());
    } catch (ArticleSource.Unavailable | ChatPartner.Failed e) {
      LOG.warn("Eintrag {}: keine Antwort ({})", itemId, e.getMessage());
      transaction.executeWithoutResult(
          status -> messages.findById(waitingId).ifPresent(ChatMessage::gaveUp));
    }
  }

  private void save(long itemId, long waitingId, ChatPartner.Answer answer) {
    transaction.executeWithoutResult(status -> {
      messages.findById(waitingId).ifPresent(waiting -> waiting.answered(answer.text()));
      items.findById(itemId).ifPresent(item -> item.spentOnKi(answer.cost()));
    });
  }

  /** Der Verlauf für den Container: ohne den leeren Platz, auf die letzten Beiträge gekürzt. */
  private List<ChatPartner.Turn> turns(long itemId, long waitingId) {
    List<ChatMessage> all =
        history(itemId).stream()
            .filter(message -> !message.getId().equals(waitingId))
            .filter(message -> message.getText() != null)
            .toList();
    List<ChatMessage> recent =
        all.size() <= MAX_TURNS ? all : all.subList(all.size() - MAX_TURNS, all.size());
    return recent.stream()
        .map(message ->
            new ChatPartner.Turn(
                ChatMessage.ANSWER.equals(message.getRole()) ? "ki" : "user", message.getText()))
        .toList();
  }

  /** Was die KI über den Artikel wissen muss. Dieselben Angaben wie in der Mappe, für einen. */
  private String context(long itemId) {
    ReadLaterItem item = items.findById(itemId).orElse(null);
    if (item == null) {
      return null;
    }
    StringJoiner lines = new StringJoiner("\n");
    lines.add("Titel: " + (item.getTitle() == null ? item.getOpenUrl() : item.getTitle()));
    lines.add("Adresse: " + item.getOpenUrl());
    if (!item.getTagNames().isEmpty()) {
      lines.add("Tags: " + String.join(", ", item.getTagNames()));
    }
    if (item.getSummary() != null) {
      lines.add("Kurzfassung: " + item.getSummary());
    }
    String text = item.getArticleText();
    if (text != null && !text.isBlank()) {
      lines.add("");
      lines.add("Artikeltext:");
      lines.add(
          text.length() <= Briefing.TEXT_LIMIT
              ? text
              : text.substring(0, Briefing.TEXT_LIMIT) + " […]");
    }
    return lines.toString();
  }
}
