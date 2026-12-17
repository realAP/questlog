/**
 * Anmeldung und Sicherheitsregeln. Querschnitt: offen, damit Fachmodule Routen schützen und auf den
 * angemeldeten Menschen zugreifen können.
 */
@org.springframework.modulith.ApplicationModule(
    displayName = "Login",
    type = org.springframework.modulith.ApplicationModule.Type.OPEN)
package de.realap.questlog.login;
