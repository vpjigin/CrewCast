package com.solocrew.crewcast.tv;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

/**
 * A TV the owner has let in. Only a hash of its key is kept, so the file can't be used to open shared videos.
 *
 * @param id        random ID the TV made for itself, so pairing again replaces the old entry
 * @param tokenHash SHA-256 of the TV's key, in hex
 * @param pairedAt  epoch milliseconds
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PairedTv(String id, String name, String tokenHash, long pairedAt) {

    public Instant pairedInstant() {
        return Instant.ofEpochMilli(pairedAt);
    }
}
