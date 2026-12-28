package com.solocrew.crewcast.discovery;

import com.solocrew.crewcast.support.CrewcastSpringTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscoveryServiceTest extends CrewcastSpringTestBase {

    private DiscoveryService service;

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.stop();
        }
    }

    @Test
    void probeGetsUnicastAnnounceReply() throws Exception {
        int port = freePort();
        service = newService(port, true);
        service.start();
        awaitRunning(service);

        try (DatagramSocket client = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))) {
            client.setSoTimeout(2000);
            byte[] probe = DiscoveryProtocol.probe();
            client.send(new DatagramPacket(probe, probe.length, InetAddress.getLoopbackAddress(), service.boundPort()));
            byte[] buf = new byte[DiscoveryProtocol.MAX_BYTES];
            DatagramPacket reply = new DatagramPacket(buf, buf.length);
            client.receive(reply);
            var parsed = DiscoveryProtocol.parse(reply.getData(), reply.getLength());
            assertTrue(parsed.isPresent());
            assertTrue(parsed.get().isAnnounce());
            String json = new String(reply.getData(), 0, reply.getLength(), StandardCharsets.UTF_8);
            assertFalse(json.toLowerCase().contains("token"));
            assertEquals(service.boundPort(), reply.getPort());
        }
    }

    @Test
    void badPacketsAreIgnoredAndValidProbeStillWorks() throws Exception {
        int port = freePort();
        service = newService(port, true);
        service.start();
        awaitRunning(service);

        try (DatagramSocket client = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))) {
            client.setSoTimeout(400);
            send(client, service.boundPort(), "not-json".getBytes(StandardCharsets.UTF_8));
            send(client, service.boundPort(), new byte[DiscoveryProtocol.MAX_BYTES + 8]);
            send(client, service.boundPort(), "{\"v\":1,\"app\":\"crewcast\",\"type\":\"hello\"}".getBytes(StandardCharsets.UTF_8));
            send(client, service.boundPort(), DiscoveryProtocol.announce(
                    "11111111-1111-1111-1111-111111111111", "Other", 1, 1));
            assertNoReply(client);

            client.setSoTimeout(2000);
            send(client, service.boundPort(), DiscoveryProtocol.probe());
            byte[] buf = new byte[DiscoveryProtocol.MAX_BYTES];
            DatagramPacket reply = new DatagramPacket(buf, buf.length);
            client.receive(reply);
            assertTrue(DiscoveryProtocol.parse(reply.getData(), reply.getLength()).orElseThrow().isAnnounce());
        }
    }

    @Test
    void portInUseFallsBackWithoutProbeReplies() throws Exception {
        int port = freePort();
        try (DatagramSocket occupier = new DatagramSocket(null)) {
            occupier.setReuseAddress(false);
            occupier.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
            service = newService(port, true);
            service.start();
            awaitRunning(service);
            assertTrue(service.boundPort() > 0);
            assertTrue(service.boundPort() != port);
            assertFalse(service.probeRepliesEnabled());

            try (DatagramSocket client = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))) {
                client.setSoTimeout(400);
                send(client, service.boundPort(), DiscoveryProtocol.probe());
                assertNoReply(client);
            }
        }
    }

    @Test
    void disabledSettingOpensNoSocket() throws Exception {
        service = newService(freePort(), false);
        service.start();
        TimeUnit.MILLISECONDS.sleep(300);
        assertFalse(service.isRunning());
        assertFalse(service.isSocketOpen());
    }

    private static DiscoveryService newService(int port, boolean enabled) {
        return new DiscoveryService(
                DiscoveryService.Options.loopback(port),
                () -> enabled,
                () -> 54321,
                () -> 3);
    }

    private static int freePort() throws Exception {
        try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))) {
            return socket.getLocalPort();
        }
    }

    private static void awaitRunning(DiscoveryService service) throws Exception {
        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            if (service.isRunning() && service.boundPort() > 0) {
                return;
            }
            TimeUnit.MILLISECONDS.sleep(20);
        }
        throw new AssertionError("discovery did not start");
    }

    private static void send(DatagramSocket client, int port, byte[] payload) throws Exception {
        client.send(new DatagramPacket(payload, payload.length, InetAddress.getLoopbackAddress(), port));
    }

    private static void assertNoReply(DatagramSocket client) {
        try {
            byte[] buf = new byte[DiscoveryProtocol.MAX_BYTES];
            client.receive(new DatagramPacket(buf, buf.length));
            throw new AssertionError("unexpected discovery reply");
        } catch (java.net.SocketTimeoutException expected) {
        } catch (AssertionError e) {
            throw e;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
