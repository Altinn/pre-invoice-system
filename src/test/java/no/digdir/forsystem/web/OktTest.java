package no.digdir.forsystem.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class OktTest {

    @Test
    void varslerFemMinutterFoerSlutt() {
        var okt = new Okt(Duration.ofMinutes(30));
        assertThat(okt.sekunder()).isEqualTo(1800);
        assertThat(okt.varselSekunder()).isEqualTo(300);
        assertThat(okt.tekst()).isEqualTo("30 minutter");
    }

    @Test
    void kortTidsavbruddVarslerHalvveis() {
        var okt = new Okt(Duration.ofMinutes(2));
        assertThat(okt.varselSekunder()).isEqualTo(60);
        assertThat(okt.tekst()).isEqualTo("2 minutter");
        assertThat(new Okt(Duration.ofMinutes(1)).tekst()).isEqualTo("1 minutt");
        assertThat(new Okt(Duration.ofSeconds(40)).tekst()).isEqualTo("40 sekunder");
    }
}
