package de.realap.questlog.speech;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Einstellungen fürs Vorlesen.
 *
 * @param provider {@code openrouter} oder {@code moss}; beide sprechen fast dieselbe API, siehe
 *     {@link MossClient}
 * @param apiKey Schlüssel des Anbieters; leer heißt, Vorlesen ist aus
 * @param apiBase Adresse der API
 * @param model TTS-Modell
 * @param voiceId Stimme; leer heißt, das Modell nimmt seine eigene
 * @param audioDir hier liegen die fertigen Dateien
 * @param mp3Bitrate Bitrate, mit der WAV in MP3 (mono) umgewandelt wird
 * @param pricePer10k was 10.000 Eingabezeichen kosten, in Euro; 0 heißt, das Modell ist gratis
 * @param maxCharacters so viele Zeichen gehen in einem Auftrag an den Anbieter; längere Texte
 *     werden gestückelt und die Teile danach aneinandergehängt
 * @param connectTimeout Zeitlimit für den Verbindungsaufbau
 * @param requestTimeout Zeitlimit bis zur Antwort auf einen API-Aufruf
 * @param stallTimeout so lange darf ein Download ohne neue Daten hängen
 * @param sendAttempts Versuche, einen Auftrag abzuschicken, solange er sicher nicht ankam
 * @param taskAttempts Anläufe je Stück, wenn MOSS den Auftrag selbst scheitern lässt
 * @param downloadAttempts Versuche je Download, jeweils dort fortgesetzt, wo er abbrach
 * @param pause Wartezeit zwischen zwei Versuchen
 */
@ConfigurationProperties("questlog.speech")
record SpeechProperties(
    @DefaultValue("openrouter") String provider,
    @DefaultValue("") String apiKey,
    @DefaultValue("https://openrouter.ai/api/v1") URI apiBase,
    @DefaultValue("fish-audio/s3-pro:free") String model,
    @DefaultValue("") String voiceId,
    @DefaultValue("data/audio") Path audioDir,
    @DefaultValue("64k") String mp3Bitrate,
    @DefaultValue("0") BigDecimal pricePer10k,
    @DefaultValue("1500") int maxCharacters,
    @DefaultValue("15s") Duration connectTimeout,
    @DefaultValue("60s") Duration requestTimeout,
    @DefaultValue("30s") Duration stallTimeout,
    @DefaultValue("5") int sendAttempts,
    @DefaultValue("3") int taskAttempts,
    @DefaultValue("10") int downloadAttempts,
    @DefaultValue("5s") Duration pause) {

  /** Weniger als ein Zeichen je Auftrag ergibt keinen Sinn. */
  private static final int MIN_CHARACTERS = 1;

  /** Kompakter Konstruktor: die Bitrate geht an ffmpeg und muss so aussehen wie {@code 64k}. */
  SpeechProperties {
    if (!"openrouter".equals(provider) && !"moss".equals(provider)) {
      throw new IllegalArgumentException("provider: openrouter oder moss");
    }
    if ("moss".equals(provider) && (voiceId == null || voiceId.isBlank())) {
      throw new IllegalArgumentException("MOSS braucht eine voice-id");
    }
    if (maxCharacters < MIN_CHARACTERS) {
      throw new IllegalArgumentException("max-characters muss mindestens 1 sein");
    }
    if (mp3Bitrate == null || !mp3Bitrate.matches("\\d{2,3}k")) {
      throw new IllegalArgumentException("mp3-bitrate wie 64k angeben");
    }
  }

  boolean enabled() {
    return apiKey != null && !apiKey.isBlank();
  }

  /** Ob die API von OpenRouter angesprochen wird; sonst gilt die von MOSS. */
  boolean openrouter() {
    return "openrouter".equals(provider);
  }

  /** Ob das Modell nichts kostet. Dann braucht der Nutzer auch keinen Preis zu sehen. */
  boolean free() {
    return pricePer10k.signum() == 0;
  }
}
