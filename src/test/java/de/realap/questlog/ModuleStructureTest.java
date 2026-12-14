package de.realap.questlog;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

/**
 * Prüft die Modulgrenzen mit Spring Modulith: Ein Modul darf nur die öffentliche Schicht eines
 * anderen nutzen, nicht dessen Interna.
 */
class ModuleStructureTest {

  private static final ApplicationModules MODULES =
      ApplicationModules.of(QuestlogApplication.class);

  @Test
  void modulesRespectBoundaries() {
    MODULES.verify();
  }

  @Test
  void writesDocumentation() {
    var folder = "docs/module";
    new Documenter(MODULES, Documenter.Options.defaults().withOutputFolder(folder))
        .writeModulesAsPlantUml()
        .writeIndividualModulesAsPlantUml()
        .writeModuleCanvases();

    assertThat(Files.exists(Path.of(folder, "components.puml"))).isTrue();
  }
}
