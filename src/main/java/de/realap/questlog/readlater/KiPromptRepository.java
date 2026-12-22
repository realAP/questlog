package de.realap.questlog.readlater;

import org.springframework.data.jpa.repository.JpaRepository;

/** Die eigenen Prompt-Fassungen, nach Namen. */
interface KiPromptRepository extends JpaRepository<KiPrompt, String> {}
