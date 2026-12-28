package com.solocrew.crewcast.discovery;

import com.solocrew.crewcast.system.CrewcastPaths;
import com.solocrew.crewcast.system.CrewcastWriteGuard;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Who this computer is to TVs: an ID that never changes, and a name people recognise. */
public final class DiscoveryIdentity {

    private static final String FALLBACK_NAME = "Crewcast";
    private static final int MAX_NAME_LENGTH = 40;
    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");

    private DiscoveryIdentity() {
    }

    public static synchronized String loadOrCreateInstanceId() {
        Path path = CrewcastPaths.instanceIdFile();
        try {
            if (Files.isRegularFile(path)) {
                String existing = Files.readString(path, StandardCharsets.UTF_8).trim();
                if (isUuid(existing)) {
                    restrictOwnerOnly(path);
                    return existing;
                }
            }
            String created = UUID.randomUUID().toString();
            CrewcastWriteGuard.check(path);
            Files.createDirectories(path.getParent());
            Files.writeString(path, created + System.lineSeparator(), StandardCharsets.UTF_8);
            restrictOwnerOnly(path);
            return created;
        } catch (Exception e) {
            return UUID.randomUUID().toString();
        }
    }

    public static String computerName() {
        String host = null;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
        }
        return displayName(host, System.getenv("COMPUTERNAME"), System.getenv("HOSTNAME"));
    }

    /** First candidate that is a real name; bare IP addresses and blanks are skipped. */
    static String displayName(String... candidates) {
        for (String candidate : candidates) {
            String name = clean(candidate);
            if (!name.isEmpty()) {
                return name;
            }
        }
        return FALLBACK_NAME;
    }

    private static String clean(String host) {
        if (host == null) {
            return "";
        }
        String name = host.trim();
        if (name.toLowerCase(Locale.ROOT).endsWith(".local")) {
            name = name.substring(0, name.length() - ".local".length()).trim();
        }
        if (name.contains(":") || IPV4.matcher(name).matches()) {
            return "";
        }
        return name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name;
    }

    private static boolean isUuid(String value) {
        try {
            UUID.fromString(value);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void restrictOwnerOnly(Path file) {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return;
        }
        try {
            Set<PosixFilePermission> perms = EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(file, perms);
        } catch (Exception ignored) {
        }
    }
}
