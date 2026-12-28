package com.solocrew.crewcast.tv;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.solocrew.crewcast.system.CrewcastPaths;
import com.solocrew.crewcast.system.CrewcastWriteGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The TVs that may watch without the private link key. Kept across restarts, and not touched by "New link". */
@Component
public class PairedTvStore {

    private static final Logger log = LoggerFactory.getLogger(PairedTvStore.class);
    private static final int MAX_TVS = 20;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private List<PairedTv> tvs;

    /** Adds the TV, or replaces it if it was paired before, and returns the key only that TV will know. */
    synchronized String add(String id, String name) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        List<PairedTv> next = new ArrayList<>(loaded());
        next.removeIf(tv -> tv.id().equals(id));
        next.add(new PairedTv(id, name, hash(token), System.currentTimeMillis()));
        while (next.size() > MAX_TVS) {
            next.removeFirst();
        }
        save(next);
        return token;
    }

    public synchronized boolean remove(String id) {
        List<PairedTv> next = new ArrayList<>(loaded());
        if (!next.removeIf(tv -> tv.id().equals(id))) {
            return false;
        }
        save(next);
        return true;
    }

    public synchronized List<PairedTv> list() {
        return List.copyOf(loaded());
    }

    public Optional<PairedTv> findByToken(String token) {
        if (token == null || token.isBlank() || token.length() > 128) {
            return Optional.empty();
        }
        byte[] candidate = hash(token).getBytes(StandardCharsets.US_ASCII);
        return list().stream()
                .filter(tv -> MessageDigest.isEqual(candidate, tv.tokenHash().getBytes(StandardCharsets.US_ASCII)))
                .findFirst();
    }

    private List<PairedTv> loaded() {
        if (tvs == null) {
            tvs = read();
        }
        return tvs;
    }

    private List<PairedTv> read() {
        Path path = CrewcastPaths.pairedTvsFile();
        if (!Files.isRegularFile(path)) {
            return List.of();
        }
        try {
            List<PairedTv> read = mapper.readValue(path.toFile(), new TypeReference<>() {
            });
            return read.stream()
                    .filter(tv -> tv != null && tv.id() != null && tv.name() != null && tv.tokenHash() != null)
                    .toList();
        } catch (IOException e) {
            // Nobody gets in by mistake: the TVs only have to pair again.
            log.warn("Could not read the paired TVs, so they need to pair again: {}", e.toString());
            return List.of();
        }
    }

    private void save(List<PairedTv> next) {
        tvs = List.copyOf(next);
        Path path = CrewcastPaths.pairedTvsFile();
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            CrewcastWriteGuard.check(path);
            Files.createDirectories(path.getParent());
            Files.writeString(temp, mapper.writeValueAsString(tvs), StandardCharsets.UTF_8);
            restrictToOwner(temp);
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.warn("Could not save the paired TVs; this change lasts until Crewcast quits: {}", e.toString());
        }
    }

    private static void restrictToOwner(Path file) {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return;
        }
        try {
            Files.setPosixFilePermissions(file,
                    EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (IOException | UnsupportedOperationException e) {
            log.debug("Could not restrict {}: {}", file, e.toString());
        }
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
