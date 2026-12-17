package de.realap.questlog.readlater;

import java.io.Serial;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Ein Eintrag oder Tag, den es nicht (mehr) gibt. */
@ResponseStatus(HttpStatus.NOT_FOUND)
class NotFound extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  NotFound(String what) {
    super(what + " gibt es nicht");
  }
}
