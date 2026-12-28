package com.solocrew.crewcast.tv;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Lets a TV ask to be let in, and the owner answer on the computer. */
@Service
public class PairingService {

    public enum Status {
        PENDING, ALLOWED, DENIED, EXPIRED
    }

    /** {@code token} is present once, the first time the TV asks after being allowed. */
    public record Answer(Status status, String token) {
    }

    public static final long TIMEOUT_MS = 120_000;
    static final int MAX_PENDING = 3;
    /** After this many refusals an address has to wait until sharing starts again, so it can't keep nagging. */
    static final int MAX_DENIALS = 3;
    private static final int MAX_NAME_LENGTH = 40;

    private static final Logger log = LoggerFactory.getLogger(PairingService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final class Entry {
        private final PairingRequest request;
        private final String tvId;
        private final String address;
        private final long expiresAt;
        private Status status = Status.PENDING;
        private String token;

        private Entry(PairingRequest request, String tvId, String address, long expiresAt) {
            this.request = request;
            this.tvId = tvId;
            this.address = address;
            this.expiresAt = expiresAt;
        }
    }

    private final PairedTvStore store;
    private final LongSupplier clock;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Map<String, Integer> denials = new HashMap<>();
    private final List<PairingListener> listeners = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "crewcast-pairing");
        thread.setDaemon(true);
        return thread;
    });

    @Autowired
    public PairingService(PairedTvStore store) {
        this(store, System::currentTimeMillis);
    }

    PairingService(PairedTvStore store, LongSupplier clock) {
        this.store = store;
        this.clock = clock;
    }

    public void addListener(PairingListener listener) {
        listeners.add(listener);
    }

    /** Empty when this TV has to wait: too many requests are open, or it has been refused too often. */
    public Optional<PairingRequest> request(String tvId, String tvName, String address) {
        PairingRequest request;
        List<String> replaced = new ArrayList<>();
        synchronized (this) {
            dropExpired();
            if (denials.getOrDefault(address, 0) >= MAX_DENIALS) {
                return Optional.empty();
            }
            // Asking again replaces the earlier question from the same TV.
            for (Iterator<Entry> it = entries.values().iterator(); it.hasNext(); ) {
                Entry entry = it.next();
                if (entry.address.equals(address)) {
                    it.remove();
                    replaced.add(entry.request.requestId());
                }
            }
            if (entries.values().stream().filter(e -> e.status == Status.PENDING).count() >= MAX_PENDING) {
                return Optional.empty();
            }
            byte[] id = new byte[16];
            RANDOM.nextBytes(id);
            request = new PairingRequest(HexFormat.of().formatHex(id), cleanName(tvName), newCode());
            entries.put(request.requestId(), new Entry(request, tvId, address, clock.getAsLong() + TIMEOUT_MS));
        }
        replaced.forEach(this::notifyEnded);
        for (PairingListener listener : listeners) {
            listener.onPairingRequest(request);
        }
        timer.schedule(() -> notifyEnded(request.requestId()), TIMEOUT_MS, TimeUnit.MILLISECONDS);
        return Optional.of(request);
    }

    /** What the TV gets when it asks. Unknown requests look expired. */
    public synchronized Answer poll(String requestId) {
        dropExpired();
        Entry entry = entries.get(requestId);
        if (entry == null) {
            return new Answer(Status.EXPIRED, null);
        }
        if (entry.status != Status.PENDING) {
            entries.remove(requestId);
        }
        return new Answer(entry.status, entry.token);
    }

    /** The TV stopped waiting. */
    public void cancel(String requestId) {
        synchronized (this) {
            if (entries.remove(requestId) == null) {
                return;
            }
        }
        notifyEnded(requestId);
    }

    /** The owner's answer. Returns false if the TV had already given up. */
    public boolean decide(String requestId, boolean allow) {
        synchronized (this) {
            dropExpired();
            Entry entry = entries.get(requestId);
            if (entry == null || entry.status != Status.PENDING) {
                return false;
            }
            if (allow) {
                entry.token = store.add(entry.tvId, entry.request.tvName());
                entry.status = Status.ALLOWED;
                denials.remove(entry.address);
                log.info("Paired a TV");
            } else {
                entry.status = Status.DENIED;
                denials.merge(entry.address, 1, Integer::sum);
            }
        }
        notifyEnded(requestId);
        return true;
    }

    /** For the headless server, where the owner types the code. */
    public boolean decideByCode(String code, boolean allow) {
        String requestId;
        synchronized (this) {
            dropExpired();
            requestId = entries.values().stream()
                    .filter(e -> e.status == Status.PENDING && e.request.code().equals(code))
                    .map(e -> e.request.requestId())
                    .findFirst().orElse(null);
        }
        return requestId != null && decide(requestId, allow);
    }

    /** Sharing stopped: open questions go away, and refused addresses may ask again next time. */
    public void reset() {
        List<String> ended;
        synchronized (this) {
            ended = List.copyOf(entries.keySet());
            entries.clear();
            denials.clear();
        }
        ended.forEach(this::notifyEnded);
    }

    @PreDestroy
    void close() {
        timer.shutdownNow();
    }

    private void dropExpired() {
        long now = clock.getAsLong();
        entries.values().removeIf(entry -> now >= entry.expiresAt);
    }

    private void notifyEnded(String requestId) {
        for (PairingListener listener : listeners) {
            listener.onPairingEnded(requestId);
        }
    }

    /** Different from every open request, so two TVs never show the same code. */
    private String newCode() {
        while (true) {
            String code = String.format("%04d", RANDOM.nextInt(10_000));
            if (entries.values().stream().noneMatch(e -> e.request.code().equals(code))) {
                return code;
            }
        }
    }

    static String cleanName(String name) {
        if (name == null) {
            return "TV";
        }
        StringBuilder clean = new StringBuilder();
        name.strip().codePoints()
                .filter(c -> !Character.isISOControl(c) && Character.getType(c) != Character.FORMAT)
                .limit(MAX_NAME_LENGTH)
                .forEach(clean::appendCodePoint);
        String result = clean.toString().strip();
        return result.isEmpty() ? "TV" : result;
    }
}
