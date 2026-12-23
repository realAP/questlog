package de.realap.questlog.speech;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Arbeitet die Vorlese-Aufträge ab: abschicken, abfragen, laden, umwandeln. Läuft auf einem eigenen
 * Thread, weil ein Download Minuten dauern kann und der gemeinsame Takt sonst blockiert wäre.
 */
// Eigener Thread für lange Downloads, siehe oben; und jeder Schritt bekommt seine eigene Methode.
@SuppressWarnings({"PMD.DoNotUseThreads", "PMD.TooManyMethods"})
@Component
class SpeechWorker implements DisposableBean {

  private static final Logger LOG = LoggerFactory.getLogger(SpeechWorker.class);

  /** Ein Text, der am Stück an MOSS geht. */
  private static final int ONE_PIECE = 1;

  private static final Duration NO_CONNECTION_WAIT = Duration.ofMinutes(1);
  private static final Duration DEFAULT_POLL = Duration.ofSeconds(5);

  private final SpeechJobRepository jobs;
  private final MossClient moss;
  private final AudioDownload download;
  private final Mp3Encoder encoder;
  private final SpeechProperties properties;
  private final Clock clock;
  private final ExecutorService worker;
  private final AtomicBoolean busy = new AtomicBoolean();
  private final ReentrantLock round = new ReentrantLock();

  SpeechWorker(
      SpeechJobRepository jobs,
      MossClient moss,
      AudioDownload download,
      Mp3Encoder encoder,
      SpeechProperties properties,
      Clock clock) {
    this.jobs = jobs;
    this.moss = moss;
    this.download = download;
    this.encoder = encoder;
    this.properties = properties;
    this.clock = clock;
    this.worker = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "speech"));
  }

  @Override
  public void destroy() {
    worker.shutdownNow();
  }

  /** Stößt alle paar Sekunden einen Durchlauf an, solange keiner läuft. */
  @Scheduled(
      initialDelayString = "${questlog.speech.tick:PT5S}",
      fixedDelayString = "${questlog.speech.tick:PT5S}")
  void tick() {
    if (!properties.enabled() || !busy.compareAndSet(false, true)) {
      return;
    }
    worker.execute(() -> {
      try {
        advance();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      } finally {
        busy.set(false);
      }
    });
  }

  /** Ein Durchlauf über alle fälligen Aufträge. */
  void advance() throws InterruptedException {
    round.lock();
    try {
      for (SpeechJob job : jobs.findByStatus(JobStatus.SENDING)) {
        // Lief beim Abschicken etwas schief (Neustart), ist offen, ob MOSS ihn hat und berechnet.
        job.stop(JobStatus.UNCLEAR, "Abbruch beim Abschicken, womöglich bezahlt", now());
        jobs.save(job);
        LOG.warn("Ein Vorlese-Auftrag wurde beim Abschicken unterbrochen und nicht wiederholt");
      }
      for (SpeechJob job :
          jobs.findByStatusInAndNextAttemptAtLessThanEqualOrderByJobIdAsc(
              EnumSet.of(JobStatus.QUEUED, JobStatus.SUBMITTED), now())) {
        if (job.getStatus() == JobStatus.QUEUED) {
          send(job);
        } else {
          fetch(job);
        }
      }
    } finally {
      round.unlock();
    }
  }

  private void send(SpeechJob job) throws InterruptedException {
    List<String> parts = parts(job);
    String piece = parts.get(job.getPartIndex());
    job.sending(now());
    jobs.saveAndFlush(job);
    if (parts.size() == ONE_PIECE) {
      LOG.info(
          "Vorlese-Auftrag {} geht an MOSS: {} Zeichen {}",
          job.getId(),
          piece.length(),
          job.getLanguage());
    } else {
      LOG.info(
          "Vorlese-Auftrag {} geht an MOSS: Teil {} von {}, {} Zeichen {}",
          job.getId(),
          job.getPartIndex() + 1,
          parts.size(),
          piece.length(),
          job.getLanguage());
    }
    try {
      MossClient.Task task = moss.submit(piece, job.getLanguage());
      if (task.number() != null) {
        job.submitted(task.number(), now());
        jobs.save(job);
      }
      if (task.succeeded()) {
        finish(job, task);
      } else {
        later(job, task);
      }
    } catch (MossException failure) {
      failed(job, failure, JobStatus.QUEUED, NO_CONNECTION_WAIT);
    }
  }

  private void fetch(SpeechJob job) throws InterruptedException {
    try {
      MossClient.Task task = moss.task(job.getTaskId());
      if (task.succeeded()) {
        finish(job, task);
      } else if (task.failed()) {
        // MOSS lässt einen Auftrag auch an sich selbst scheitern, oft Sekunden nach der Abgabe.
        // Dann hilft ein zweiter Anlauf mit demselben Stück – begrenzt, weil jeder Geld kostet.
        job.taskFailed(task.reason(), now().plus(properties.pause()), now());
        boolean again = job.getAttempts() < properties.taskAttempts();
        if (!again) {
          job.stop(JobStatus.FAILED, task.reason(), now());
        }
        LOG.warn(
            "Vorlese-Auftrag {} ist bei MOSS fehlgeschlagen ({}. Anlauf von {}), "
                + "{} Zeichen abgeschickt, {}: {}",
            job.getId(),
            job.getAttempts(),
            properties.taskAttempts(),
            parts(job).get(job.getPartIndex()).length(),
            again ? "kommt noch einmal dran" : "aufgegeben",
            task.reason());
        jobs.save(job);
      } else {
        later(job, task);
      }
    } catch (MossException failure) {
      failed(job, failure, JobStatus.SUBMITTED, properties.pause());
    }
  }

  private void later(SpeechJob job, MossClient.Task task) {
    LOG.debug("Vorlese-Auftrag {} läuft noch bei MOSS, nächste Nachfrage folgt", job.getId());
    Duration after =
        task.retryAfter() == null ? DEFAULT_POLL : Duration.ofSeconds(task.retryAfter());
    job.retryAt(JobStatus.SUBMITTED, now().plus(after), null, now());
    jobs.save(job);
  }

  private void failed(SpeechJob job, MossException failure, JobStatus retry, Duration wait) {
    // Die Meldung kommt teils von MOSS und steht nur am Auftrag, nicht im Log.
    String outcome;
    switch (failure.getKind()) {
      case RETRY -> {
        job.retryAt(retry, now().plus(wait), failure.getMessage(), now());
        outcome = "später erneut";
      }
      case MAYBE_BILLED -> {
        job.stop(JobStatus.UNCLEAR, failure.getMessage(), now());
        outcome = "unklar, womöglich bezahlt";
      }
      default -> {
        job.stop(JobStatus.FAILED, failure.getMessage(), now());
        outcome = "fehlgeschlagen";
      }
    }
    LOG.warn("Vorlese-Auftrag {}: {}", job.getId(), outcome);
    jobs.save(job);
  }

  /**
   * Lädt, prüft und wandelt um. Ein halber Download bleibt als {@code .part} liegen; der nächste
   * Durchlauf holt eine frische Adresse und setzt dort fort.
   */
  private void finish(SpeechJob job, MossClient.Task task) throws InterruptedException {
    try {
      Path dir = Files.createDirectories(properties.audioDir());
      Path part = dir.resolve(job.getId() + ".part");
      int total = parts(job).size();
      LOG.info("Vorlese-Auftrag {}: MOSS ist fertig, Audio wird geladen", job.getId());
      download.fetch(URI.create(task.url()), part);
      Optional<Path> file = store(job, dir, part);
      if (file.isEmpty()) {
        job.retryAt(
            JobStatus.SUBMITTED, now().plus(properties.pause()), "WAV unvollständig", now());
      } else if (job.getPartIndex() + 1 < total) {
        LOG.info(
            "Vorlese-Auftrag {}: Teil {} von {} liegt bereit",
            job.getId(),
            job.getPartIndex() + 1,
            total);
        job.partDone(task.billedCharacters(), now());
      } else {
        Path whole = total == ONE_PIECE ? file.get() : joined(job, dir, total);
        job.ready(String.valueOf(whole.getFileName()), task.billedCharacters(), now());
        LOG.info(
            "Vorlese-Auftrag {} fertig: {}, {} berechnete Zeichen",
            job.getId(),
            whole.getFileName(),
            job.getBilledCharacters());
      }
      jobs.save(job);
    } catch (MossException failure) {
      failed(job, failure, JobStatus.SUBMITTED, properties.pause());
    } catch (IOException e) {
      failed(
          job,
          new MossException(MossException.Kind.RETRY, "Datei nicht speicherbar", e),
          JobStatus.SUBMITTED,
          NO_CONNECTION_WAIT);
    }
  }

  /** Legt die Datei unter ihrem Format ab und macht aus WAV eine MP3; leer, wenn sie kaputt ist. */
  private Optional<Path> store(SpeechJob job, Path dir, Path part)
      throws IOException, InterruptedException {
    String extension = AudioFile.extension(part);
    boolean wav = AudioFile.WAV.equals(extension);
    if (wav && !AudioFile.wavComplete(part)) {
      Files.delete(part);
      return Optional.empty();
    }
    String name = job.getId() + piece(job);
    Path file =
        Files.move(part, dir.resolve(name + "." + extension), StandardCopyOption.REPLACE_EXISTING);
    if (!wav) {
      return Optional.of(file);
    }
    Optional<Path> mp3 = encoder.encode(file, dir.resolve(name + ".mp3"));
    if (mp3.isPresent()) {
      Files.delete(file);
      return mp3;
    }
    return Optional.of(file);
  }

  /** Bei einem Text am Stück heißt die Datei wie der Auftrag, sonst bekommt sie die Teilnummer. */
  private String piece(SpeechJob job) {
    return parts(job).size() == ONE_PIECE ? "" : "-" + (job.getPartIndex() + 1);
  }

  /**
   * Hängt die Teile in ihrer Reihenfolge zu einer Datei zusammen. Geht das nicht, bleibt der erste
   * Teil als Ergebnis: besser der Anfang des Artikels als nichts.
   */
  private Path joined(SpeechJob job, Path dir, int total) throws IOException, InterruptedException {
    List<Path> pieces = new ArrayList<>(total);
    for (int number = 1; number <= total; number++) {
      Path piece = dir.resolve(job.getId() + "-" + number + ".mp3");
      if (!Files.exists(piece)) {
        LOG.warn(
            "Vorlese-Auftrag {}: Teil {} fehlt, es bleibt bei den Teilen", job.getId(), number);
        return pieces.isEmpty() ? dir.resolve(job.getId() + "-1.mp3") : pieces.getFirst();
      }
      pieces.add(piece);
    }
    Optional<Path> whole = encoder.concat(pieces, dir.resolve(job.getId() + ".mp3"));
    if (whole.isEmpty()) {
      return pieces.getFirst();
    }
    for (Path piece : pieces) {
      Files.deleteIfExists(piece);
    }
    LOG.info("Vorlese-Auftrag {}: {} Teile zu einer Datei zusammengefügt", job.getId(), total);
    return whole.get();
  }

  /** Der Text in Stücken, wie MOSS sie annimmt; kurze Texte bleiben ein einziges Stück. */
  private List<String> parts(SpeechJob job) {
    return TextParts.split(job.getText(), properties.maxCharacters());
  }

  private Instant now() {
    return Instant.now(clock);
  }
}
