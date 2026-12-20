package de.realap.questlog.readlater;

import java.nio.file.Path;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Vorlesen im Detail: die Kacheln (htmx fragt nach, solange etwas vorbereitet wird), das Anstoßen,
 * die Audiodatei mit Range für den Player und die gemerkte Position.
 */
@Controller
class ListenController {

  private static final String ITEM = ReadLaterRoutes.LIST + "/{itemId:\\d+}";
  private static final String VOICE = ITEM + "/vorlesen";
  private static final String FASSUNG = "fassung";
  private static final String FRAGMENT = "readlater/fragments :: tiles";

  private final Listening listening;
  private final ReadingList list;

  ListenController(Listening listening, ReadingList list) {
    this.listening = listening;
    this.list = list;
  }

  @GetMapping(VOICE)
  String tiles(@PathVariable long itemId, Model model) {
    return render(itemId, listening.voice(itemId), model);
  }

  @PostMapping(VOICE)
  String start(
      @PathVariable long itemId,
      @RequestParam(name = FASSUNG, required = false) VersionKind kind,
      @RequestHeader(name = "HX-Request", required = false) String htmx,
      Model model) {
    Voice voice = listening.select(itemId, kind);
    return htmx == null ? "redirect:" + ReadLaterRoutes.item(itemId) : render(itemId, voice, model);
  }

  @GetMapping(ITEM + "/audio")
  ResponseEntity<Resource> audio(
      @PathVariable long itemId,
      @RequestParam(name = FASSUNG, defaultValue = "ORIGINAL") VersionKind kind) {
    Path file = listening.audio(itemId, kind).orElseThrow(() -> new NotFound("Audio " + itemId));
    MediaType type =
        String.valueOf(file.getFileName()).endsWith(".wav")
            ? MediaType.parseMediaType("audio/wav")
            : MediaType.parseMediaType("audio/mpeg");
    return ResponseEntity.ok().contentType(type).body(new FileSystemResource(file));
  }

  @PostMapping(ITEM + "/position")
  ResponseEntity<Void> position(
      @PathVariable long itemId,
      @RequestParam(name = FASSUNG, defaultValue = "ORIGINAL") VersionKind kind,
      @RequestParam int seconds) {
    listening.position(itemId, kind, seconds);
    return ResponseEntity.noContent().build();
  }

  private String render(long itemId, Voice voice, Model model) {
    ReadLaterItem item = list.get(itemId);
    model.addAttribute("tileItem", itemId);
    model.addAttribute("tileTitle", item.getTitle());
    model.addAttribute("hnUrl", item.getHnUrl());
    model.addAttribute("voice", voice);
    model.addAttribute("oob", true);
    return FRAGMENT;
  }
}
