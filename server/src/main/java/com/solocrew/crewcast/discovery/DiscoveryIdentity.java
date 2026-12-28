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

final class DiscoveryIdentity {

    private DiscoveryIdentity() {
    }

    static String loadOrCreateInstanceId() {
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

    static String computerName() {
        String host = null;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
        }
        if (host == null || host.isBlank()) {
            host = System.getenv("COMPUTERNAME");
        }
        if (host == null || host.isBlank()) {
            host = System.getenv("HOSTNAME");
        }
        if (host == null) {
            return "Crewcast";
        }
        host = host.trim();
        if (host.toLowerCase(Locale.ROOT).endsWith(".local")) {
            host = host.substring(0, host.length() - ".local".length());
        }
        host = host.trim();
        if (host.isBlank()) {
            return "Crewcast";
        }
        if (host.length() > 40) {
            host = host.substring(0, 40);
        }
        return host;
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
