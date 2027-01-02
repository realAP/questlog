package de.realap.questlog.readlater;

import java.util.List;

/**
 * Die Kachel „Vorlesen“ im Detail. Sie heißt immer so; wo es steht, zeigen Symbol, Farbe und die
 * Zeile darunter. Alles, was die Vorlage braucht, steht fertig darin.
 *
 * @param css Zustand als CSS-Klasse
 * @param line Zeile unter „Vorlesen“: Zustand, bei fertigem Audio die Länge oder Restzeit
 * @param shown ob es die Kachel gibt (bei Videos nicht)
 * @param hasText ob es Artikeltext zum Ansehen gibt
 * @param noText ob das Holen des Textes aufgegeben wurde; dann hilft nur neu versuchen oder
 *     einfügen
 * @param waiting ob der Artikeltext noch geholt wird
 * @param fresh ob das Audio erst erzeugt werden muss
 * @param busy ob das Audio gerade erzeugt wird
 * @param startable ob ein Tipp das Erzeugen anstößt
 * @param ready ob das Audio bereitliegt
 * @param poll ob die Seite nachfragen soll, weil sich gleich etwas ändert
 * @param seconds Länge des Audios, sobald bekannt
 * @param position wo man beim Hören stand, in Sekunden
 * @param price was das Erzeugen kosten wird, etwa „3,4 ct“ oder „gratis“; leer, wenn es nichts mehr
 *     kostet
 * @param versions welche Fassungen es gibt und welche gerade gilt
 */
record Voice(
    String css,
    String line,
    boolean shown,
    boolean hasText,
    boolean noText,
    boolean waiting,
    boolean fresh,
    boolean busy,
    boolean startable,
    boolean ready,
    boolean poll,
    Integer seconds,
    int position,
    String price,
    Versions versions) {

  /**
   * Die Fassungen eines Artikels: Original und Deutsch (#91).
   *
   * @param current die gerade gewählte Fassung, sonst leer
   * @param choose ob vor dem ersten Vorlesen gefragt wird (Artikel nicht auf Deutsch)
   * @param original ob das Original vorgelesen werden kann (Deutsch oder Englisch)
   * @param originalName Sprache des Originals in Worten, etwa „Englisch“
   * @param options Knöpfe im Player, leer wenn es nur eine Fassung geben kann
   */
  record Versions(
      String current, boolean choose, boolean original, String originalName, List<Option> options) {

    static final Versions NONE = new Versions("", false, false, "", List.of());
  }

  /**
   * Ein Knopf im Player, etwa „DE“ oder „EN +“.
   *
   * @param kind {@link VersionKind} als Name
   * @param label Kürzel
   * @param exists ob es die Fassung schon gibt; sonst wird sie beim Tippen erzeugt
   * @param active ob sie gerade läuft
   */
  record Option(String kind, String label, boolean exists, boolean active) {}

  /** Die Zustände der Kachel. */
  enum State {
    /** Keine Kachel, etwa bei Videos. */
    NONE("", ""),
    /** Der Artikeltext wird noch geholt. */
    WAITING("wait", "wartet auf den Text"),
    /** Kein Artikeltext zu bekommen. */
    NO_TEXT("off", "kein Text gefunden"),
    /** Text da, Audio noch nicht erzeugt. */
    NEW("new", "erst erzeugen"),
    /** Wird übersetzt. */
    TRANSLATING("prep", "Übersetzen"),
    /** Audio wird erzeugt. */
    PREPARING("prep", "Audio erzeugen"),
    /** Audio wartet, weil kein API-Schlüssel gesetzt ist. */
    NO_KEY("prep", "wartet auf MOSS-Schlüssel"),
    /** Audio liegt bereit. */
    READY("ready", "bereit"),
    /** Fehlgeschlagen, kann neu angestoßen werden. */
    FAILED("bad", "nochmal versuchen"),
    /** Womöglich bezahlt, aber ohne Ergebnis; wird nicht von selbst wiederholt. */
    STUCK("bad", "hängt fest");

    private final String css;
    private final String line;

    State(String css, String line) {
      this.css = css;
      this.line = line;
    }
  }

  static Voice from(State state, Integer seconds, int position) {
    return from(state, seconds, position, null, "", Versions.NONE);
  }

  /**
   * Die Kachel mit Fassungen.
   *
   * @param progress Zeile statt der üblichen, etwa „Übersetzen 2 von 5“; sonst {@code null}
   * @param price was das Erzeugen kostet, etwa „3,4 ct“
   */
  static Voice from(
      State state,
      Integer seconds,
      int position,
      String progress,
      String price,
      Versions versions) {
    boolean busy = state == State.PREPARING || state == State.NO_KEY || state == State.TRANSLATING;
    return new Voice(
        state.css,
        progress == null ? line(state, seconds, position, price) : progress,
        state != State.NONE,
        state != State.NONE && state != State.WAITING && state != State.NO_TEXT,
        state == State.NO_TEXT,
        state == State.WAITING,
        state == State.NEW,
        busy,
        state == State.NEW || state == State.FAILED,
        state == State.READY,
        busy || state == State.WAITING,
        seconds,
        position,
        price,
        versions);
  }

  private static String line(State state, Integer seconds, int position, String price) {
    if (state == State.NEW && !price.isEmpty()) {
      // „etwa“ nur bei einem echten Betrag: geschätzt wird der Preis, nicht das Gratis-Sein.
      return state.line + ("gratis".equals(price) ? " · " : " · etwa ") + price;
    }
    if (state != State.READY || seconds == null) {
      return state.line;
    }
    return position > 0 && position < seconds
        ? "noch " + clock(seconds - position)
        : clock(seconds);
  }

  /** Sekunden als {@code 15:40} oder {@code 1:02:05}. */
  static String clock(int total) {
    int hours = total / 3600;
    int minutes = total / 60 % 60;
    int rest = total % 60;
    return hours > 0
        ? "%d:%02d:%02d".formatted(hours, minutes, rest)
        : "%d:%02d".formatted(minutes, rest);
  }
}
