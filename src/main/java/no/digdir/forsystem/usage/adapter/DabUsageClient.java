package no.digdir.forsystem.usage.adapter;

import java.net.URI;
import java.time.OffsetDateTime;

import no.digdir.forsystem.common.Periode;
import no.digdir.forsystem.common.Regelbrudd;
import no.digdir.forsystem.usage.DwhEgenskaper;
import no.digdir.forsystem.usage.DwhSvar;
import no.digdir.forsystem.usage.DwhUsageClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * {@link DwhUsageClient} against the datavarehus's Data API Builder REST endpoint
 * (contract: specs/001-dwh-usage-import/contracts/dwh-api.md). One request per period, filtered on
 * {@code transaction_date} and sized by {@code $first} so the whole month arrives in one page — the
 * view's paging is lossy (OQ-19), so a {@code nextLink} is never followed; {@code DwhRespons} rejects it.
 */
final class DabUsageClient implements DwhUsageClient {

    private static final Logger LOG = LoggerFactory.getLogger(DabUsageClient.class);

    private final RestClient http;
    private final DwhEgenskaper egenskaper;
    private final DwhTokenProvider tokens;

    DabUsageClient(RestClient http, DwhEgenskaper egenskaper, DwhTokenProvider tokens) {
        this.http = http;
        this.egenskaper = egenskaper;
        this.tokens = tokens;
    }

    /**
     * Logs every fetch with its duration (token included) so the edge and read timeouts can be set
     * from measured values (syncroot/README.md, Edge). Never logs the token or the response body.
     */
    @Override
    public DwhSvar hentMaaned(Periode periode) {
        URI uri = uri(periode);
        long start = System.nanoTime();
        long tokenMs = 0;
        try {
            String token = null;
            if (tokens != null) {
                token = tokens.token();
                tokenMs = millisSiden(start);
            }
            String bearer = token;
            long tokenTid = tokenMs;
            byte[] innhold = http.get().uri(uri)
                    .headers(h -> {
                        if (bearer != null) {
                            h.set(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
                            if (egenskaper.rolle() != null && !egenskaper.rolle().isBlank()) {
                                h.set("X-MS-API-ROLE", egenskaper.rolle());
                            }
                        }
                    })
                    .exchange((req, res) -> {
                        int status = res.getStatusCode().value();
                        if (!res.getStatusCode().is2xxSuccessful()) {
                            LOG.warn("DWH-henting {}: HTTP {} etter {} ms (token {} ms)",
                                    periode, status, millisSiden(start), tokenTid);
                            throw new Regelbrudd("Datavarehuset svarte med HTTP " + status + " for " + periode);
                        }
                        byte[] body = res.getBody().readAllBytes();
                        LOG.info("DWH-henting {}: HTTP {}, {} byte på {} ms (token {} ms)",
                                periode, status, body.length, millisSiden(start), tokenTid);
                        return body;
                    });
            return new DwhSvar(innhold, OffsetDateTime.now());
        } catch (RestClientException e) {
            LOG.warn("DWH-henting {}: feilet etter {} ms (token {} ms): {}",
                    periode, millisSiden(start), tokenMs, e.getMessage());
            throw new Regelbrudd("Fikk ikke kontakt med datavarehuset: " + e.getMessage());
        }
    }

    private static long millisSiden(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    URI uri(Periode periode) {
        String fra = periode.førsteDag() + "T00:00:00Z";
        String til = periode.førsteDag().plusMonths(1) + "T00:00:00Z";
        return UriComponentsBuilder.fromUriString(egenskaper.baseUrl())
                .path("/api/{entitet}")
                .queryParam("$filter", "{filter}")
                .queryParam("$first", egenskaper.maksRader())
                .encode()
                .buildAndExpand(egenskaper.entitet(), "transaction_date ge " + fra + " and transaction_date lt " + til)
                .toUri();
    }
}
