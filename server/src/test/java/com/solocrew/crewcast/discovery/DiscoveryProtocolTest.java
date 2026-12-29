package com.solocrew.crewcast.discovery;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscoveryProtocolTest {

    @Test
    void announceHasExactlyAllowedFieldsAndNoSecrets() {
        byte[] payload = DiscoveryProtocol.announce("11111111-1111-1111-1111-111111111111", "Studio", 54321, 12);
        Map<String, Object> fields = DiscoveryProtocol.fields(payload);
        assertEquals(Set.of("v", "app", "type", "instanceId", "name", "httpPort", "videoCount"), fields.keySet());
        assertEquals(1, ((Number) fields.get("v")).intValue());
        assertEquals("crewcast", fields.get("app"));
        assertEquals("announce", fields.get("type"));
        assertEquals("Studio", fields.get("name"));
        assertEquals(54321, ((Number) fields.get("httpPort")).intValue());
        assertEquals(12, ((Number) fields.get("videoCount")).intValue());
        String json = new String(payload, StandardCharsets.UTF_8).toLowerCase();
        assertFalse(json.contains("token"));
        assertFalse(json.contains("key"));
        assertFalse(json.contains("http://"));
        assertFalse(json.contains("/file"));
        assertFalse(json.contains("path"));
        assertTrue(payload.length <= DiscoveryProtocol.MAX_BYTES);
    }

    @Test
    void probeAndByeHaveExactlyAllowedFields() {
        assertEquals(Set.of("v", "app", "type"), DiscoveryProtocol.fields(DiscoveryProtocol.probe()).keySet());
        assertEquals(Set.of("v", "app", "type", "instanceId"),
                DiscoveryProtocol.fields(DiscoveryProtocol.bye("11111111-1111-1111-1111-111111111111")).keySet());
    }

    @Test
    void malformedOversizedAndUnknownPacketsAreRejected() {
        assertTrue(DiscoveryProtocol.parse("not-json".getBytes(StandardCharsets.UTF_8), 8).isEmpty());
        byte[] oversized = new byte[DiscoveryProtocol.MAX_BYTES + 1];
        assertTrue(DiscoveryProtocol.parse(oversized, oversized.length).isEmpty());
        byte[] unknown = "{\"v\":1,\"app\":\"crewcast\",\"type\":\"hello\"}".getBytes(StandardCharsets.UTF_8);
        assertTrue(DiscoveryProtocol.parse(unknown, unknown.length).isEmpty());
        byte[] otherApp = "{\"v\":1,\"app\":\"other\",\"type\":\"probe\"}".getBytes(StandardCharsets.UTF_8);
        assertTrue(DiscoveryProtocol.parse(otherApp, otherApp.length).isEmpty());
    }
}
