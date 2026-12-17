package de.realap.questlog;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

/** Einstiegspunkt der Anwendung. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class QuestlogApplication {

  /**
   * Startet die Anwendung.
   *
   * @param args Kommandozeilenargumente
   */
  public static void main(String[] args) {
    SpringApplication.run(QuestlogApplication.class, args);
  }

  /**
   * Die Uhr der Anwendung. Als Bean, damit Tests sie festhalten können.
   *
   * @return die Systemuhr
   */
  @Bean
  Clock clock() {
    return Clock.systemDefaultZone();
  }
}
