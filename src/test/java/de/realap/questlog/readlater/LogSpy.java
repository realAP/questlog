package de.realap.questlog.readlater;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import org.slf4j.LoggerFactory;

/** Hört mit, was eine Klasse loggt: für Zeilen, auf die sich der User im Betrieb verlässt. */
final class LogSpy implements AutoCloseable {

  private final Logger logger;
  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

  private LogSpy(Class<?> watched) {
    this.logger = (Logger) LoggerFactory.getLogger(watched);
    appender.start();
    logger.addAppender(appender);
  }

  static LogSpy watching(Class<?> watched) {
    return new LogSpy(watched);
  }

  List<String> lines() {
    return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
  }

  List<String> warnings() {
    return appender.list.stream()
        .filter(event -> event.getLevel() == Level.WARN)
        .map(ILoggingEvent::getFormattedMessage)
        .toList();
  }

  @Override
  public void close() {
    logger.detachAppender(appender);
    appender.stop();
  }
}
