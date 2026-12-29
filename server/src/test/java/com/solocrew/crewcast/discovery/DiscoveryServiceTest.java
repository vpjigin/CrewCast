package com.solocrew.crewcast.discovery;

import com.solocrew.crewcast.support.CrewcastSpringTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
    void probeRepliesReturnOncePortIsFree() throws Exception {
        int port = freePort();
        DatagramSocket occupier = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
        try {
            service = newService(port, true);
            service.start();
            awaitRunning(service);
            assertFalse(service.probeRepliesEnabled());
        } finally {
            occupier.close();
        }
        awaitTrue(service::probeRepliesEnabled);
        assertEquals(port, service.boundPort());
    }

    @Test
    void quickStopStartKeepsPortAndProbeReplies() throws Exception {
        int port = freePort();
        service = newService(port, true);
        service.start();
        awaitRunning(service);
        for (int i = 0; i < 25; i++) {
            service.stop();
            service.start();
            // Until the stop has run, the old socket still looks like a running service.
            service.awaitStopped(3000);
            awaitRunning(service);
            assertEquals(port, service.boundPort());
            assertTrue(service.probeRepliesEnabled());
        }
    }

    @Test
    void failingTargetDoesNotStopOthers() throws Exception {
        try (DatagramSocket tv = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))) {
            tv.setSoTimeout(2000);
            var broken = InetSocketAddress.createUnresolved("unreachable.invalid", 47821);
            var working = (InetSocketAddress) tv.getLocalSocketAddress();
            service = new DiscoveryService(DiscoveryService.Options.loopback(freePort()),
                    () -> true, () -> 54321, () -> 3, () -> List.of(broken, working));
            service.start();
            assertTrue(receive(tv).isAnnounce());

            service.stop();
            DiscoveryProtocol.Parsed last = receive(tv);
            while (last.isAnnounce()) {
                last = receive(tv);
            }
            assertTrue(last.isBye());
        }
    }

    @Test
    void byeIsSentBeforeAwaitStoppedReturns() throws Exception {
        try (DatagramSocket tv = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))) {
            var target = (InetSocketAddress) tv.getLocalSocketAddress();
            service = new DiscoveryService(DiscoveryService.Options.loopback(freePort()),
                    () -> true, () -> 54321, () -> 3, () -> List.of(target));
            service.start();
            awaitRunning(service);
            service.stop();
            service.awaitStopped(2000);
            assertFalse(service.isSocketOpen());
            tv.setSoTimeout(200);
            boolean bye = false;
            while (!bye) {
                bye = receive(tv).isBye();
            }
        }
    }

    @Test
    void ipAddressIsNotUsedAsName() {
        assertEquals("Crewcast", DiscoveryIdentity.displayName("192.168.1.20", null, " "));
        assertEquals("Crewcast", DiscoveryIdentity.displayName("fe80::1", null, null));
        assertEquals("STUDY-PC", DiscoveryIdentity.displayName("10.0.0.4", "STUDY-PC", null));
        assertEquals("Jigins-MacBook", DiscoveryIdentity.displayName("Jigins-MacBook.local", null, null));
        assertEquals(40, DiscoveryIdentity.displayName("a".repeat(60)).length());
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

    private static void awaitTrue(java.util.function.BooleanSupplier condition) throws Exception {
        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            TimeUnit.MILLISECONDS.sleep(20);
        }
        throw new AssertionError("condition not met in time");
    }

    private static DiscoveryProtocol.Parsed receive(DatagramSocket socket) throws Exception {
        byte[] buf = new byte[DiscoveryProtocol.MAX_BYTES];
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        socket.receive(packet);
        return DiscoveryProtocol.parse(packet.getData(), packet.getLength()).orElseThrow();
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
