package com.solocrew.crewcast.discovery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** UDP JSON protocol for LAN TV discovery. Payloads never include keys, links, or paths. */
public final class DiscoveryProtocol {

    public static final int DEFAULT_PORT = 47821;
    public static final int MAX_BYTES = 1024;
    public static final int VERSION = 1;
    public static final String APP = "crewcast";
    public static final String TYPE_ANNOUNCE = "announce";
    public static final String TYPE_PROBE = "probe";
    public static final String TYPE_BYE = "bye";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private DiscoveryProtocol() {
    }

    public static byte[] announce(String instanceId, String name, int httpPort, int videoCount) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("v", VERSION);
        node.put("app", APP);
        node.put("type", TYPE_ANNOUNCE);
        node.put("instanceId", instanceId);
        node.put("name", name);
        node.put("httpPort", httpPort);
        node.put("videoCount", videoCount);
        return write(node);
    }

    public static byte[] probe() {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("v", VERSION);
        node.put("app", APP);
        node.put("type", TYPE_PROBE);
        return write(node);
    }

    public static byte[] bye(String instanceId) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("v", VERSION);
        node.put("app", APP);
        node.put("type", TYPE_BYE);
        node.put("instanceId", instanceId);
        return write(node);
    }

    public static Optional<Parsed> parse(byte[] data, int length) {
        if (data == null || length <= 0 || length > MAX_BYTES) {
            return Optional.empty();
        }
        try {
            String json = new String(data, 0, length, StandardCharsets.UTF_8);
            JsonNode node = MAPPER.readTree(json);
            if (node == null || !node.isObject()) {
                return Optional.empty();
            }
            if (node.path("v").asInt(-1) != VERSION) {
                return Optional.empty();
            }
            if (!APP.equals(node.path("app").asText())) {
                return Optional.empty();
            }
            String type = node.path("type").asText("");
            if (!TYPE_ANNOUNCE.equals(type) && !TYPE_PROBE.equals(type) && !TYPE_BYE.equals(type)) {
                return Optional.empty();
            }
            String instanceId = node.path("instanceId").asText(null);
            return Optional.of(new Parsed(type, instanceId));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public static Map<String, Object> fields(byte[] payload) {
        try {
            JsonNode node = MAPPER.readTree(payload);
            Map<String, Object> out = new LinkedHashMap<>();
            node.fields().forEachRemaining(e -> {
                JsonNode v = e.getValue();
                if (v.isInt() || v.isLong()) {
                    out.put(e.getKey(), v.numberValue());
                } else {
                    out.put(e.getKey(), v.asText());
                }
            });
            return out;
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid discovery payload", e);
        }
    }

    private static byte[] write(ObjectNode node) {
        try {
            byte[] bytes = MAPPER.writeValueAsBytes(node);
            if (bytes.length > MAX_BYTES) {
                throw new IllegalStateException("discovery payload exceeds " + MAX_BYTES + " bytes");
            }
            return bytes;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("failed to encode discovery payload", e);
        }
    }

    public record Parsed(String type, String instanceId) {
        public boolean isProbe() {
            return TYPE_PROBE.equals(type);
        }

        public boolean isAnnounce() {
            return TYPE_ANNOUNCE.equals(type);
        }

        public boolean isBye() {
            return TYPE_BYE.equals(type);
        }
    }
}
