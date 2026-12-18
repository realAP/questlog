package de.realap.questlog.readlater;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** Listener auf {@link ItemSaved} laufen im Hintergrund, damit Speichern sofort antwortet. */
@Configuration
@EnableAsync
class AsyncConfig {}
