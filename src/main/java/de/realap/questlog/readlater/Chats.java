package de.realap.questlog.readlater;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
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
  private final ChatContext context;
  private final TransactionTemplate transaction;
  private final Clock clock;

  Chats(
      ChatMessageRepository messages,
      ReadLaterItemRepository items,
      ChatPartner partner,
      ChatContext context,
      TransactionTemplate transaction,
      Clock clock) {
    this.messages = messages;
    this.items = items;
    this.partner = partner;
    this.context = context;
    this.transaction = transaction;
    this.clock = clock;
  }

  /** Der Verlauf, ältester Beitrag zuerst. Ohne Artikel: das übergeordnete Gespräch. */
  List<ChatMessage> history(Long itemId) {
    return itemId == null
        ? messages.findByItemIdIsNullOrderByAskedAtAscMessageIdAsc()
        : messages.findByItemIdOrderByAskedAtAscMessageIdAsc(itemId);
  }

  long count(Long itemId) {
    return itemId == null ? messages.countByItemIdIsNull() : messages.countByItemId(itemId);
  }

  /** Über wie viele Artikel geredet wurde. */
  long talks() {
    return messages.countTalks();
  }

  /** Die jüngsten Beiträge über alle Artikel, für die Übersicht. */
  List<ChatMessage> recent() {
    return messages.findTop300ByItemIdIsNotNullOrderByAskedAtDescMessageIdDesc();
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
  long ask(Long itemId, String question) {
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
    LOG.info("{}: gefragt, {} Zeichen", where(itemId), text.length());
    return waiting;
  }

  /** Ein Gespräch wegwerfen; der Artikel bleibt. */
  void clear(Long itemId) {
    transaction.executeWithoutResult(status -> {
      if (itemId == null) {
        messages.deleteByItemIdIsNull();
      } else {
        messages.deleteByItemId(itemId);
      }
    });
    LOG.info("{}: Gespräch gelöscht", where(itemId));
  }

  /**
   * Die Antwort holen. Läuft im Hintergrund, damit das Abschicken sofort zurückkommt; währenddessen
   * ist keine Transaktion offen.
   */
  @Async
  void answerLater(Long itemId, long waitingId) {
    String about = context.about(itemId);
    List<ChatPartner.Turn> turns = transaction.execute(status -> turns(itemId, waitingId));
    if (about == null || turns == null || turns.isEmpty()) {
      return;
    }
    try {
      ChatPartner.Answer answer = partner.answer(about, turns);
      save(itemId, waitingId, answer);
      LOG.info("{}: geantwortet, {} Zeichen", where(itemId), answer.text().length());
    } catch (ArticleSource.Unavailable | ChatPartner.Failed e) {
      LOG.warn("{}: keine Antwort ({})", where(itemId), e.getMessage());
      transaction.executeWithoutResult(
          status -> messages.findById(waitingId).ifPresent(ChatMessage::gaveUp));
    }
  }

  private void save(Long itemId, long waitingId, ChatPartner.Answer answer) {
    transaction.executeWithoutResult(status -> {
      messages.findById(waitingId).ifPresent(waiting -> waiting.answered(answer.text()));
      // Was das übergeordnete Gespräch kostet, hängt an keinem Artikel und bleibt ungebucht.
      if (itemId != null) {
        items.findById(itemId).ifPresent(item -> item.spentOnKi(answer.cost()));
      }
    });
  }

  /** Der Verlauf für den Container: ohne den leeren Platz, auf die letzten Beiträge gekürzt. */
  private List<ChatPartner.Turn> turns(Long itemId, long waitingId) {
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

  private static String where(Long itemId) {
    return itemId == null ? "Übergeordnet" : "Eintrag " + itemId;
  }
}
