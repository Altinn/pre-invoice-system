package no.digdir.forsystem.export;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Hard safety gate for correction export; false in every environment until OQ-6 is approved. On only where
 * Regnskap test-imports the files (tt02), with the credit-note form still a placeholder (negative amounts).
 */
@ConfigurationProperties(prefix = "forsystem.korrigering")
public record KorrigeringEksportKonfig(boolean eksportEnabled) {
}
