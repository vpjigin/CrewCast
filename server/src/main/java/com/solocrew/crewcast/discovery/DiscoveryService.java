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

import java.net.BindException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * LAN UDP discovery for TVs. Failures never propagate to sharing.
 * <p>
 * Start and stop return immediately and run in order on one daemon thread, so a quick stop/start
 * releases the port before it is bound again.
 */
@Service
public class DiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(DiscoveryService.class);
    private static final long VIDEO_COUNT_CACHE_MS = 10_000L;
    private static final long REPLY_INTERVAL_MS = 1_000L;
    private static final long CLOSE_WAIT_MS = 500L;

    private final Options options;
    private final BooleanSupplier enabled;
    private final IntSupplier httpPort;
    private final IntSupplier videoCount;
    private final Supplier<List<InetSocketAddress>> targets;

    private final ScheduledExecutorService lifecycle = Executors.newSingleThreadScheduledExecutor(
            r -> daemon(r, "crewcast-discovery"));
    private final Map<String, Long> lastReplyAt = new ConcurrentHashMap<>();
    /** Last send error per target, so each is logged once until that target works again. */
    private final Map<String, String> sendErrors = new ConcurrentHashMap<>();

    private volatile boolean wanted;
    private volatile Session session;
    private volatile Future<?> lastStop;
    private volatile String instanceId;
    private volatile String computerName;
    private volatile int cachedVideoCount;
    private volatile long cachedVideoCountAt;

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
                shareRegistry::countVideos,
                null);
    }

    DiscoveryService(Options options, BooleanSupplier enabled, IntSupplier httpPort, IntSupplier videoCount) {
        this(options, enabled, httpPort, videoCount, null);
    }

    DiscoveryService(Options options, BooleanSupplier enabled, IntSupplier httpPort, IntSupplier videoCount,
                     Supplier<List<InetSocketAddress>> targets) {
        this.options = options;
        this.enabled = enabled;
        this.httpPort = httpPort;
        this.videoCount = videoCount;
        this.targets = targets != null ? targets : this::announceTargets;
    }

    public void start() {
        try {
            if (!enabled.getAsBoolean()) {
                return;
            }
            wanted = true;
            lifecycle.execute(this::doStart);
        } catch (Exception e) {
            log.warn("TV discovery failed to start: {}", e.toString());
        }
    }

    public void stop() {
        try {
            wanted = false;
            lastStop = lifecycle.submit(this::doStop);
        } catch (Exception e) {
            log.warn("TV discovery failed to stop: {}", e.toString());
        }
    }

    /** Waits up to {@code timeoutMs} for the last {@link #stop()}, so TVs get the bye before the app exits. */
    public void awaitStopped(long timeoutMs) {
        Future<?> stopping = lastStop;
        if (stopping == null) {
            return;
        }
        try {
            stopping.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.debug("TV discovery did not stop within {} ms", timeoutMs);
        }
    }

    public boolean isRunning() {
        return wanted && session != null;
    }

    public boolean isSocketOpen() {
        Session current = session;
        return current != null && !current.socket.isClosed();
    }

    public int boundPort() {
        Session current = session;
        return current == null || current.socket.isClosed() ? -1 : current.socket.getLocalPort();
    }

    public boolean probeRepliesEnabled() {
        Session current = session;
        return current != null && current.probeReplies;
    }

    @PreDestroy
    public void shutdown() {
        stop();
        awaitStopped(300);
        lifecycle.shutdownNow();
    }

    // Lifecycle: only ever runs on the lifecycle thread.

    private void doStart() {
        if (!wanted || session != null) {
            return;
        }
        try {
            instanceId = DiscoveryIdentity.loadOrCreateInstanceId();
            computerName = DiscoveryIdentity.computerName();
            sendErrors.clear();
            Session created;
            try {
                created = new Session(openSocket(options.port), true);
            } catch (BindException e) {
                log.warn("UDP port {} is in use; TVs can still find this computer, but more slowly. Will keep retrying.",
                        options.port);
                created = new Session(openSocket(0), false);
            }
            begin(created);
            if (!created.probeReplies) {
                scheduleRebind(created);
            }
        } catch (Exception e) {
            log.warn("TV discovery failed to start: {}", e.toString());
        }
    }

    private void doStop() {
        Session current = session;
        if (current == null) {
            return;
        }
        current.active = false;
        session = null;
        lastReplyAt.clear();
        try {
            sendToAll(current.socket, DiscoveryProtocol.bye(instanceId));
        } finally {
            current.close();
        }
    }

    private void scheduleRebind(Session fallback) {
        lifecycle.schedule(() -> rebind(fallback), options.rebindIntervalMs, TimeUnit.MILLISECONDS);
    }

    /** Moves from the fallback port to the real one once it is free. */
    private void rebind(Session fallback) {
        if (!wanted || session != fallback) {
            return;
        }
        try {
            Session replacement = new Session(openSocket(options.port), true);
            fallback.active = false;
            begin(replacement);
            fallback.close();
            log.info("UDP port {} is free again; TV discovery is fully working", options.port);
        } catch (Exception e) {
            scheduleRebind(fallback);
        }
    }

    private void begin(Session started) {
        session = started;
        started.run(daemon(() -> announceLoop(started), "crewcast-discovery-announce"));
        if (started.probeReplies) {
            started.run(daemon(() -> receiveLoop(started), "crewcast-discovery-receive"));
        }
    }

    private DatagramSocket openSocket(int port) throws Exception {
        DatagramSocket created = new DatagramSocket(null);
        try {
            created.setBroadcast(true);
            created.bind(options.loopback
                    ? new InetSocketAddress(InetAddress.getLoopbackAddress(), port)
                    : new InetSocketAddress(port));
            created.setSoTimeout(500);
            return created;
        } catch (Exception e) {
            created.close();
            throw e;
        }
    }

    private void announceLoop(Session current) {
        while (current.active) {
            try {
                sendToAll(current.socket, currentAnnounce());
            } catch (Exception e) {
                logSendError("announce", e);
            }
            try {
                Thread.sleep(options.announceIntervalMs);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void receiveLoop(Session current) {
        byte[] buf = new byte[DiscoveryProtocol.MAX_BYTES + 1];
        while (current.active) {
            try {
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                current.socket.receive(packet);
                handlePacket(current.socket, packet);
            } catch (SocketTimeoutException ignored) {
            } catch (Exception e) {
                if (!current.active || current.socket.isClosed()) {
                    return;
                }
                logSendError("receive", e);
            }
        }
    }

    private void handlePacket(DatagramSocket socket, DatagramPacket packet) {
        InetAddress source = packet.getAddress();
        if (source == null || !LanAddressChecker.isPrivateLanAddress(source.getHostAddress())) {
            return;
        }
        boolean probe = DiscoveryProtocol.parse(packet.getData(), packet.getLength())
                .map(DiscoveryProtocol.Parsed::isProbe)
                .orElse(false);
        if (!probe || !allowReply(source.getHostAddress())) {
            return;
        }
        send(socket, currentAnnounce(), new InetSocketAddress(source, packet.getPort()));
    }

    private void sendToAll(DatagramSocket socket, byte[] payload) {
        for (InetSocketAddress target : targets.get()) {
            send(socket, payload, target);
        }
    }

    /** One unreachable network must not stop the others, so errors stay with their target. */
    private void send(DatagramSocket socket, byte[] payload, InetSocketAddress target) {
        String key = target.toString();
        try {
            socket.send(new DatagramPacket(payload, payload.length, target));
            sendErrors.remove(key);
        } catch (Exception e) {
            if (!socket.isClosed()) {
                logSendError(key, e);
            }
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
        if (options.loopback) {
            int port = options.announcePort > 0 ? options.announcePort : boundPort();
            return port > 0 ? List.of(new InetSocketAddress(InetAddress.getLoopbackAddress(), port)) : List.of();
        }
        List<InetSocketAddress> found = new ArrayList<>();
        try {
            for (NetworkInterface ni : LanInterfaceFilter.lanInterfaces()) {
                for (InterfaceAddress address : ni.getInterfaceAddresses()) {
                    if (address != null && address.getAddress() instanceof Inet4Address
                            && address.getBroadcast() != null) {
                        found.add(new InetSocketAddress(address.getBroadcast(), DiscoveryProtocol.DEFAULT_PORT));
                    }
                }
            }
        } catch (Exception e) {
            logSendError("interfaces", e);
        }
        return found;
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

    private void logSendError(String target, Exception e) {
        String message = e.toString();
        if (!message.equals(sendErrors.put(target, message))) {
            log.warn("TV discovery could not reach {} (will retry): {}", target, message);
        }
    }

    private static Thread daemon(Runnable task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }

    /** One bound socket and the threads that use it. */
    private static final class Session {
        private final DatagramSocket socket;
        private final boolean probeReplies;
        /** Only touched on the lifecycle thread. */
        private final List<Thread> threads = new ArrayList<>();
        private volatile boolean active = true;

        private Session(DatagramSocket socket, boolean probeReplies) {
            this.socket = socket;
            this.probeReplies = probeReplies;
        }

        private void run(Thread thread) {
            threads.add(thread);
            thread.start();
        }

        /**
         * Closes the socket and waits for its threads. The system only frees the port once no thread is
         * using the socket any more, so returning earlier would make a quick restart lose the port.
         */
        private void close() {
            active = false;
            socket.close();
            try {
                for (Thread thread : threads) {
                    thread.interrupt();
                    thread.join(CLOSE_WAIT_MS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    record Options(int port, boolean loopback, int announcePort, long announceIntervalMs, long rebindIntervalMs) {
        static Options from(Environment environment) {
            int port = environment.getProperty("crewcast.discovery.port", Integer.class, DiscoveryProtocol.DEFAULT_PORT);
            boolean loopback = environment.getProperty("crewcast.discovery.loopback", Boolean.class, false);
            int announcePort = environment.getProperty("crewcast.discovery.announce-port", Integer.class, 0);
            long interval = environment.getProperty("crewcast.discovery.announce-interval-ms", Long.class, 2000L);
            return new Options(port, loopback, announcePort, Math.max(interval, 50), 30_000L);
        }

        static Options loopback(int port) {
            return new Options(port, true, 0, 200, 200);
        }
    }
}
