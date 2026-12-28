package com.solocrew.crewcast.tv;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.solocrew.crewcast.access.ClientIpResolver;
import com.solocrew.crewcast.discovery.DiscoveryIdentity;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What a TV can use before it is paired. {@code AccessTokenFilter} lets these through only from the home
 * network, never through the public link. See docs/TV-PROTOCOL.md.
 */
@RestController
public class TvController {

    private static final Pattern TV_ID = Pattern.compile("[0-9a-f-]{16,64}");

    private final PairingService pairing;

    public TvController(PairingService pairing) {
        this.pairing = pairing;
    }

    /** The same facts the computer announces over UDP, for a TV where the address was typed in. */
    @GetMapping("/api/tv/info")
    public Info info() {
        return new Info(DiscoveryIdentity.loadOrCreateInstanceId(), DiscoveryIdentity.computerName());
    }

    @PostMapping(value = "/api/tv/pair", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Asked> ask(@RequestBody Ask ask, HttpServletRequest request) {
        if (ask.tvId() == null || !TV_ID.matcher(ask.tvId()).matches()) {
            return ResponseEntity.badRequest().build();
        }
        return pairing.request(ask.tvId(), ask.name(), ClientIpResolver.clientIp(request))
                .map(r -> ResponseEntity.ok(new Asked(r.requestId(), r.code(), PairingService.TIMEOUT_MS / 1000)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build());
    }

    @GetMapping("/api/tv/pair/{requestId}")
    public Status status(@PathVariable String requestId) {
        PairingService.Answer answer = pairing.poll(requestId);
        return new Status(answer.status().name().toLowerCase(Locale.ROOT), answer.token());
    }

    @DeleteMapping("/api/tv/pair/{requestId}")
    public ResponseEntity<Void> cancel(@PathVariable String requestId) {
        pairing.cancel(requestId);
        return ResponseEntity.noContent().build();
    }

    public record Info(String instanceId, String name) {
    }

    public record Ask(String tvId, String name) {
    }

    public record Asked(String requestId, String code, long expiresInSeconds) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Status(String status, String token) {
    }
}
