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
 * @param apiKey Schlüssel für MOSS; leer heißt, Vorlesen ist aus
 * @param apiBase Adresse der MOSS-API
 * @param model TTS-Modell
 * @param voiceId Stimme
 * @param audioDir hier liegen die fertigen Dateien
 * @param mp3Bitrate Bitrate, mit der WAV in MP3 (mono) umgewandelt wird
 * @param pricePer10k was 10.000 Eingabezeichen kosten, in Euro; MOSS rechnet CNY 0,20 ab
 * @param maxCharacters so viele Zeichen gehen in einem Auftrag an MOSS; längere Texte werden
 *     gestückelt und die Teile danach aneinandergehängt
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
    @DefaultValue("") String apiKey,
    @DefaultValue("https://api.mosi.cn/v1") URI apiBase,
    @DefaultValue("moss-tts-2.0-pro-preview") String model,
    @DefaultValue("94aa4989-c7e9-5007-ae42-ab401823e6c9") String voiceId,
    @DefaultValue("data/audio") Path audioDir,
    @DefaultValue("64k") String mp3Bitrate,
    @DefaultValue("0.024") BigDecimal pricePer10k,
    @DefaultValue("8000") int maxCharacters,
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
}
