package com.solocrew.crewcast.system;

import java.nio.file.Path;

public final class CrewcastPaths {

    private CrewcastPaths() {
    }

    public static Path home() {
        String prop = System.getProperty("crewcast.home");
        if (prop != null && !prop.isBlank()) {
            return Path.of(prop).toAbsolutePath().normalize();
        }
        return Path.of(System.getProperty("user.home"), ".crewcast").toAbsolutePath().normalize();
    }

    public static Path settingsFile() {
        return home().resolve("settings.json");
    }

    public static Path instanceIdFile() {
        return home().resolve("instance-id");
    }

    public static Path pairedTvsFile() {
        return home().resolve("paired-tvs.json");
    }

    public static Path cacheDir() {
        return home().resolve("cache");
    }

    public static Path subtitleCacheDir() {
        return cacheDir().resolve("subtitles");
    }

    public static Path binDir() {
        return home().resolve("bin");
    }

    public static Path logsDir() {
        return home().resolve("logs");
    }

    public static Path logFile() {
        return logsDir().resolve("crewcast.log");
    }
}
