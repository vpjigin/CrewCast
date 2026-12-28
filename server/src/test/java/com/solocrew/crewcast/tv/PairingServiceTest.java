package com.solocrew.crewcast.tv;

import com.solocrew.crewcast.support.CrewcastSpringTestBase;
import com.solocrew.crewcast.system.CrewcastPaths;
import com.solocrew.crewcast.tv.PairingService.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PairingServiceTest extends CrewcastSpringTestBase {

    private static final String TV = "0123456789abcdef-tv";

    private final AtomicLong now = new AtomicLong(1_000);
    private final List<String> asked = new ArrayList<>();
    private final List<String> ended = new ArrayList<>();
    private PairedTvStore store;
    private PairingService pairing;

    @BeforeEach
    void setUp() throws Exception {
        Files.deleteIfExists(CrewcastPaths.pairedTvsFile());
        store = new PairedTvStore();
        pairing = new PairingService(store, now::get);
        pairing.addListener(new PairingListener() {
            @Override
            public void onPairingRequest(PairingRequest request) {
                asked.add(request.requestId());
            }

            @Override
            public void onPairingEnded(String requestId) {
                ended.add(requestId);
            }
        });
    }

    @Test
    void allowingGivesTheTvAKeyOnceAndKeepsOnlyItsHash() throws Exception {
        PairingRequest request = pairing.request(TV, "Living room", "192.168.1.9").orElseThrow();
        assertTrue(request.code().matches("\\d{4}"));
        assertEquals(List.of(request.requestId()), asked);
        assertEquals(Status.PENDING, pairing.poll(request.requestId()).status());

        assertTrue(pairing.decide(request.requestId(), true));
        assertEquals(asked, ended);
        PairingService.Answer answer = pairing.poll(request.requestId());
        assertEquals(Status.ALLOWED, answer.status());
        assertEquals("Living room", store.findByToken(answer.token()).orElseThrow().name());
        assertNull(pairing.poll(request.requestId()).token());

        String saved = Files.readString(CrewcastPaths.pairedTvsFile());
        assertFalse(saved.contains(answer.token()));
        // Still there after a restart, until it is removed.
        PairedTvStore reopened = new PairedTvStore();
        assertTrue(reopened.findByToken(answer.token()).isPresent());
        assertTrue(reopened.remove(TV));
        assertTrue(reopened.findByToken(answer.token()).isEmpty());
        assertTrue(new PairedTvStore().list().isEmpty());
    }

    @Test
    void pairingAgainReplacesTheOldKey() {
        String first = store.add(TV, "TV");
        String second = store.add(TV, "TV");
        assertNotEquals(first, second);
        assertEquals(1, store.list().size());
        assertTrue(store.findByToken(first).isEmpty());
        assertTrue(store.findByToken(second).isPresent());
        assertTrue(store.findByToken("").isEmpty());
        assertTrue(store.findByToken(null).isEmpty());
        assertTrue(store.findByToken(store.list().getFirst().tokenHash()).isEmpty());
    }

    @Test
    void aRequestRunsOut() {
        PairingRequest request = pairing.request(TV, "TV", "192.168.1.9").orElseThrow();
        now.addAndGet(PairingService.TIMEOUT_MS);
        assertEquals(Status.EXPIRED, pairing.poll(request.requestId()).status());
        assertFalse(pairing.decide(request.requestId(), true));
        assertTrue(store.list().isEmpty());
    }

    @Test
    void askingAgainReplacesTheEarlierQuestion() {
        PairingRequest first = pairing.request(TV, "TV", "192.168.1.9").orElseThrow();
        PairingRequest second = pairing.request(TV, "TV", "192.168.1.9").orElseThrow();
        assertEquals(List.of(first.requestId()), ended);
        assertFalse(pairing.decide(first.requestId(), true));
        assertTrue(pairing.decideByCode(second.code(), true));
    }

    @Test
    void oneDeviceCannotKeepNagging() {
        for (int i = 0; i < PairingService.MAX_DENIALS; i++) {
            pairing.decide(pairing.request(TV, "TV", "192.168.1.9").orElseThrow().requestId(), false);
        }
        assertTrue(pairing.request(TV, "TV", "192.168.1.9").isEmpty());
        assertTrue(pairing.request(TV, "TV", "192.168.1.10").isPresent());
        pairing.reset();
        assertTrue(pairing.request(TV, "TV", "192.168.1.9").isPresent());
    }

    @Test
    void onlyAFewCanAskAtOnce() {
        for (int i = 0; i < PairingService.MAX_PENDING; i++) {
            assertTrue(pairing.request(TV, "TV", "192.168.1." + i).isPresent());
        }
        assertTrue(pairing.request(TV, "TV", "192.168.1.99").isEmpty());
    }

    @Test
    void namesAreCleanedUp() {
        assertEquals("TV", PairingService.cleanName(" \n\u0007 "));
        assertEquals("TV", PairingService.cleanName(null));
        assertEquals("Bedroom", PairingService.cleanName("Bed\u202Eroom"));
        assertEquals(40, PairingService.cleanName("x".repeat(90)).length());
    }

    @Test
    void aDamagedFileLetsNobodyIn() throws Exception {
        String token = store.add(TV, "TV");
        Files.writeString(CrewcastPaths.pairedTvsFile(), "[{\"id\":\"a\"},null");
        assertTrue(new PairedTvStore().findByToken(token).isEmpty());
        Files.writeString(CrewcastPaths.pairedTvsFile(), "[{\"id\":\"a\"},null]");
        assertTrue(new PairedTvStore().list().isEmpty());
    }
}
