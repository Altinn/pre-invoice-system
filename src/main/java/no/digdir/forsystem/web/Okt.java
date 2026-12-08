package no.digdir.forsystem.web;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The login session's inactivity timeout, and the warning before it runs out (kickoff row «Nettsiden låser
 * seg hvis man har vært inaktiv»). Every page carries the timeout through the layout ({@code ${okt.sekunder()}},
 * a static template variable set by {@link OktMalvariabel}), and {@code forsystem.js} counts down from the last
 * request, warns {@link #varselSekunder()} before the end, and offers «Fortsett å jobbe», which calls {@link #forleng()}.
 * Typing in a form does not reach the server, so it does not keep the session alive; that is why the
 * warning is needed.
 */
@Controller
public class Okt {

    private static final Duration MAKS_VARSEL = Duration.ofMinutes(5);

    private final Duration tidsavbrudd;

    Okt(@Value("${server.servlet.session.timeout:30m}") Duration tidsavbrudd) {
        this.tidsavbrudd = tidsavbrudd;
    }

    /** How long a session lives without a request. */
    public long sekunder() {
        return tidsavbrudd.toSeconds();
    }

    /** When the warning shows: five minutes before the end, or halfway for a timeout shorter than ten minutes. */
    public long varselSekunder() {
        return Math.min(MAKS_VARSEL.toSeconds(), sekunder() / 2);
    }

    /** The timeout as Norwegian text for the dialog, e.g. «30 minutter». */
    public String tekst() {
        long min = tidsavbrudd.toMinutes();
        if (min < 1) {
            return sekunder() + " sekunder";
        }
        return min == 1 ? "1 minutt" : min + " minutter";
    }

    /**
     * «Fortsett å jobbe»: any request keeps the session alive, so there is nothing to do but answer. If the
     * session has already ended, the security chain answers with a redirect to login instead, which the
     * page reads as «you are logged out».
     */
    @GetMapping("/okt/forleng")
    ResponseEntity<Void> forleng() {
        return ResponseEntity.noContent().build();
    }
}
