package com.solocrew.crewcast.discovery;

import com.solocrew.crewcast.access.LanAddressChecker;
import com.solocrew.crewcast.settings.SettingsStore;
import com.solocrew.crewcast.share.ShareRegistry;
import com.solocrew.crewcast.system.LanInterfaceFilter;
import com.solocrew.crewcast.web.ServerPortHolder;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

/**
 * LAN UDP discovery for TVs. Failures never propagate to sharing.
 * Start/stop are idempotent and return immediately; sockets run on daemon threads.
 */
@Service
public class DiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(DiscoveryService.class);
    private static final long VIDEO_COUNT_CACHE_MS = 10_000L;
    private static final long REPLY_INTERVAL_MS = 1_000L;

    private final Options options;
    private final BooleanSupplier enabled;
    private final IntSupplier httpPort;
    private final IntSupplier videoCount;

    private final AtomicInteger generation = new AtomicInteger();
    private final AtomicBoolean starting = new AtomicBoolean();
    private final AtomicBoolean running = new AtomicBoolean();
    private final Map<String, Long> lastReplyAt = new ConcurrentHashMap<>();

    private volatile DatagramSocket socket;
    private volatile boolean probeRepliesEnabled = true;
    private volatile String instanceId;
    private volatile String computerName;
    private volatile int cachedVideoCount;
    private volatile long cachedVideoCountAt;
    private volatile boolean loggedPortInUse;
    private volatile String lastSendError;

    @Autowired
    public DiscoveryService(
            SettingsStore settingsStore,
            ServerPortHolder portHolder,
            ShareRegistry shareRegistry,
            Environment environment) {
        this(
                Options.from(environment),
                () -> settingsStore.getSettings().isLetTvsFindThisComputer(),
                portHolder::getPort,
                shareRegistry::countVideos);
    }

    DiscoveryService(Options options, BooleanSupplier enabled, IntSupplier httpPort, IntSupplier videoCount) {
        this.options = options;
        this.enabled = enabled;
        this.httpPort = httpPort;
        this.videoCount = videoCount;
    }

    public void start() {
        try {
            if (!enabled.getAsBoolean()) {
                return;
            }
            if (running.get() || !starting.compareAndSet(false, true)) {
                return;
            }
            int gen = generation.incrementAndGet();
            Thread starter = new Thread(() -> startInternal(gen), "crewcast-discovery-start");
            starter.setDaemon(true);
            starter.start();
        } catch (Exception e) {
            starting.set(false);
            log.warn("TV discovery failed to start: {}", e.toString());
        }
    }

    public void stop() {
        try {
            generation.incrementAndGet();
            starting.set(false);
            boolean wasRunning = running.getAndSet(false);
            DatagramSocket current = socket;
            socket = null;
            lastReplyAt.clear();
            if (current == null) {
                return;
            }
            String byeId = instanceId;
            Thread stopper = new Thread(() -> {
                try {
                    if (wasRunning && byeId != null) {
                        sendBye(current, byeId);
                    }
                } catch (Exception e) {
                    logSendError(e);
                } finally {
                    current.close();
                }
            }, "crewcast-discovery-stop");
            stopper.setDaemon(true);
            stopper.start();
        } catch (Exception e) {
            log.warn("TV discovery failed to stop: {}", e.toString());
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    public boolean isSocketOpen() {
        DatagramSocket current = socket;
        return current != null && !current.isClosed();
    }

    public int boundPort() {
        DatagramSocket current = socket;
        return current == null || current.isClosed() ? -1 : current.getLocalPort();
    }

    public boolean probeRepliesEnabled() {
        return probeRepliesEnabled;
    }

    @PreDestroy
    public void shutdown() {
        stop();
    }

    private void startInternal(int gen) {
        try {
            if (generation.get() != gen || !enabled.getAsBoolean()) {
                starting.set(false);
                return;
            }
            instanceId = DiscoveryIdentity.loadOrCreateInstanceId();
            computerName = DiscoveryIdentity.computerName();
            BindResult bind = bindSocket();
            if (bind == null) {
                starting.set(false);
                return;
            }
            synchronized (this) {
                if (generation.get() != gen) {
                    bind.socket.close();
                    starting.set(false);
                    return;
                }
                socket = bind.socket;
                probeRepliesEnabled = bind.probeReplies;
                running.set(true);
                starting.set(false);
            }
            Thread announcer = new Thread(() -> announceLoop(gen), "crewcast-discovery-announce");
            announcer.setDaemon(true);
            announcer.start();
            if (probeRepliesEnabled) {
                Thread receiver = new Thread(() -> receiveLoop(gen), "crewcast-discovery-receive");
                receiver.setDaemon(true);
                receiver.start();
            }
        } catch (Exception e) {
            starting.set(false);
            running.set(false);
            closeSocket();
            log.warn("TV discovery failed to start: {}", e.toString());
        }
    }

    private BindResult bindSocket() {
        int requested = options.port;
        try {
            return new BindResult(openSocket(requested), true);
        } catch (SocketException e) {
            if (!loggedPortInUse) {
                loggedPortInUse = true;
                log.warn("UDP port {} is in use; TV discovery will announce from an ephemeral port without probe replies",
                        requested);
            }
            try {
                return new BindResult(openSocket(0), false);
            } catch (Exception fallback) {
                log.warn("TV discovery could not bind a UDP socket: {}", fallback.toString());
                return null;
            }
        } catch (Exception e) {
            log.warn("TV discovery could not bind a UDP socket: {}", e.toString());
            return null;
        }
    }

    private DatagramSocket openSocket(int port) throws Exception {
        DatagramSocket created = new DatagramSocket(null);
        created.setBroadcast(true);
        if (options.loopback) {
            created.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
        } else {
            created.bind(new InetSocketAddress(port));
        }
        created.setSoTimeout(500);
        return created;
    }

    private void announceLoop(int gen) {
        while (running.get() && generation.get() == gen) {
            try {
                sendAnnounce();
            } catch (Exception e) {
                logSendError(e);
            }
            sleepQuietly(options.announceIntervalMs);
        }
    }

    private void receiveLoop(int gen) {
        byte[] buf = new byte[DiscoveryProtocol.MAX_BYTES + 1];
        while (running.get() && generation.get() == gen) {
            DatagramSocket current = socket;
            if (current == null || current.isClosed()) {
                break;
            }
            try {
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                current.receive(packet);
                handlePacket(current, packet);
            } catch (java.net.SocketTimeoutException ignored) {
            } catch (Exception e) {
                if (!running.get() || current.isClosed()) {
                    break;
                }
                logSendError(e);
            }
        }
    }

    private void handlePacket(DatagramSocket current, DatagramPacket packet) {
        if (packet.getLength() > DiscoveryProtocol.MAX_BYTES) {
            return;
        }
        InetAddress source = packet.getAddress();
        if (source == null || !LanAddressChecker.isPrivateLanAddress(source.getHostAddress())) {
            return;
        }
        var parsed = DiscoveryProtocol.parse(packet.getData(), packet.getLength());
        if (parsed.isEmpty()) {
            return;
        }
        DiscoveryProtocol.Parsed message = parsed.get();
        if ((message.isAnnounce() || message.isBye())
                && instanceId != null
                && instanceId.equals(message.instanceId())) {
            return;
        }
        if (!message.isProbe() || !probeRepliesEnabled) {
            return;
        }
        if (!allowReply(source.getHostAddress())) {
            return;
        }
        try {
            byte[] payload = currentAnnounce();
            DatagramPacket reply = new DatagramPacket(
                    payload, payload.length, source, packet.getPort());
            current.send(reply);
        } catch (Exception e) {
            logSendError(e);
        }
    }

    private void sendAnnounce() throws Exception {
        DatagramSocket current = socket;
        if (current == null || current.isClosed()) {
            return;
        }
        byte[] payload = currentAnnounce();
        for (InetSocketAddress target : announceTargets()) {
            DatagramPacket packet = new DatagramPacket(payload, payload.length, target);
            current.send(packet);
        }
        lastSendError = null;
    }

    private void sendBye(DatagramSocket current, String byeId) {
        try {
            byte[] payload = DiscoveryProtocol.bye(byeId);
            for (InetSocketAddress target : announceTargets()) {
                current.send(new DatagramPacket(payload, payload.length, target));
            }
        } catch (Exception e) {
            logSendError(e);
        }
    }

    private byte[] currentAnnounce() {
        return DiscoveryProtocol.announce(instanceId, computerName, Math.max(httpPort.getAsInt(), 0), cachedVideoCount());
    }

    private int cachedVideoCount() {
        long now = System.currentTimeMillis();
        if (now - cachedVideoCountAt > VIDEO_COUNT_CACHE_MS) {
            try {
                cachedVideoCount = Math.max(videoCount.getAsInt(), 0);
            } catch (Exception e) {
                cachedVideoCount = 0;
            }
            cachedVideoCountAt = now;
        }
        return cachedVideoCount;
    }

    private List<InetSocketAddress> announceTargets() {
        List<InetSocketAddress> targets = new ArrayList<>();
        int destPort = options.announcePort > 0 ? options.announcePort : boundPort();
        if (options.loopback) {
            try {
                int port = options.announcePort > 0 ? options.announcePort : destPort;
                if (port > 0) {
                    targets.add(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
                }
            } catch (Exception ignored) {
            }
            return targets;
        }
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) {
                return targets;
            }
            for (NetworkInterface ni : Collections.list(interfaces)) {
                if (!LanInterfaceFilter.isEligible(ni)) {
                    continue;
                }
                for (InterfaceAddress address : ni.getInterfaceAddresses()) {
                    if (address == null || !(address.getAddress() instanceof Inet4Address)) {
                        continue;
                    }
                    InetAddress broadcast = address.getBroadcast();
                    if (broadcast == null) {
                        continue;
                    }
                    targets.add(new InetSocketAddress(broadcast, DiscoveryProtocol.DEFAULT_PORT));
                }
            }
        } catch (Exception e) {
            logSendError(e);
        }
        return targets;
    }

    private boolean allowReply(String source) {
        long now = System.currentTimeMillis();
        Long previous = lastReplyAt.get(source);
        if (previous != null && now - previous < REPLY_INTERVAL_MS) {
            return false;
        }
        lastReplyAt.put(source, now);
        return true;
    }

    private void logSendError(Exception e) {
        String message = e.toString();
        if (message.equals(lastSendError)) {
            return;
        }
        lastSendError = message;
        log.warn("TV discovery send failed (will retry): {}", message);
    }

    private void closeSocket() {
        DatagramSocket current = socket;
        socket = null;
        if (current != null) {
            current.close();
        }
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    record Options(int port, boolean loopback, int announcePort, long announceIntervalMs) {
        static Options from(Environment environment) {
            int port = environment.getProperty("crewcast.discovery.port", Integer.class, DiscoveryProtocol.DEFAULT_PORT);
            boolean loopback = environment.getProperty("crewcast.discovery.loopback", Boolean.class, false);
            int announcePort = environment.getProperty("crewcast.discovery.announce-port", Integer.class, 0);
            long interval = environment.getProperty("crewcast.discovery.announce-interval-ms", Long.class, 2000L);
            return new Options(port, loopback, announcePort, Math.max(interval, 50));
        }

        static Options fromEnvironment() {
            int port = parseInt(System.getProperty("crewcast.discovery.port"), DiscoveryProtocol.DEFAULT_PORT);
            boolean loopback = Boolean.parseBoolean(System.getProperty("crewcast.discovery.loopback", "false"));
            int announcePort = parseInt(System.getProperty("crewcast.discovery.announce-port"), 0);
            long interval = parseInt(System.getProperty("crewcast.discovery.announce-interval-ms"), 2000);
            return new Options(port, loopback, announcePort, Math.max(interval, 50));
        }

        static Options loopback(int port) {
            return new Options(port, true, 0, 200);
        }

        private static int parseInt(String raw, int fallback) {
            if (raw == null || raw.isBlank()) {
                return fallback;
            }
            try {
                return Integer.parseInt(raw.trim());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
    }

    private record BindResult(DatagramSocket socket, boolean probeReplies) {
    }
}
