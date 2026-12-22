package de.realap.questlog.readlater;

import de.realap.questlog.speech.Speech;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Was Read Later kostet. Bezahlt wird nur das Vorlesen: MOSS rechnet je Eingabezeichen ab. Claude
 * läuft über das Abo, da wird kein Durchlauf einzeln berechnet; was der Container als {@code
 * total_cost_usd} meldet, ist der Listenpreis einer API-Abrechnung und steht hier nur zum
 * Vergleich. Ein Guthaben kann keiner der beiden Dienste abfragen, darum geht es hier um
 * Ausgegebenes, nicht um Übriges.
 */
@Service
class Spending {

  /** Was ein Dollar in Euro ist; grob, zum Anzeigen. */
  private static final BigDecimal USD_EUR = BigDecimal.valueOf(0.92);

  private final ReadLaterItemRepository items;
  private final Speech speech;

  Spending(ReadLaterItemRepository items, Speech speech) {
    this.items = items;
    this.speech = speech;
  }

  /**
   * Eine Zeile der Übersicht.
   *
   * @param title worum es geht
   * @param detail wie die Zahl zustande kommt
   * @param amount Betrag in Cent
   */
  record Line(String title, String detail, String amount) {}

  /**
   * Die ganze Übersicht.
   *
   * @param total was wirklich bezahlt wurde
   * @param lines die beiden Dienste
   * @param articles die rechenintensivsten Artikel
   */
  record Overview(String total, List<Line> lines, List<Line> articles) {}

  @Transactional(readOnly = true)
  Overview overview() {
    BigDecimal claude = cents(items.kiCostMicros());
    long characters = speech.billedCharacters();
    BigDecimal tts = speech.price(characters);
    List<Line> lines =
        List.of(
            new Line("Vorlesen", chars(characters) + " Zeichen bei MOSS", euro(tts)),
            new Line(
                "Text holen, putzen, übersetzen, zusammenfassen",
                "Claude, zu Listenpreisen " + euro(claude),
                "im Abo"));
    return new Overview(euro(tts), lines, articles());
  }

  private List<Line> articles() {
    return items
        .findTop20ByDeletedAtIsNullAndKiCostMicrosGreaterThanOrderByKiCostMicrosDesc(0)
        .stream()
        .map(item ->
            new Line(
                item.getTitle() == null ? item.getOpenUrl() : item.getTitle(),
                host(item.getOpenUrl()),
                euro(cents(item.getKiCostMicros()))))
        .toList();
  }

  private static String host(String url) {
    String host = java.net.URI.create(url).getHost();
    return host == null ? url : host;
  }

  /** Mikro-Dollar in Cent, schon in Euro umgerechnet. */
  private static BigDecimal cents(long micros) {
    return BigDecimal.valueOf(micros)
        .multiply(USD_EUR)
        .divide(BigDecimal.valueOf(10_000), 1, RoundingMode.HALF_UP);
  }

  /** Unter einem Euro in Cent, darüber in Euro: So liest es sich am besten. */
  private static String euro(BigDecimal amount) {
    if (amount.compareTo(BigDecimal.valueOf(100)) < 0) {
      return amount.setScale(1, RoundingMode.HALF_UP).toPlainString().replace('.', ',')
          + "\u00a0ct";
    }
    return amount
            .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
            .toPlainString()
            .replace('.', ',')
        + "\u00a0€";
  }

  private static String chars(long characters) {
    return String.format(java.util.Locale.GERMANY, "%,d", characters);
  }
}
