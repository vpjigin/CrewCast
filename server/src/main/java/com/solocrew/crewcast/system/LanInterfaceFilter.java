package com.solocrew.crewcast.system;

import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Locale;

/**
 * Shared LAN interface filter for address detection and TV discovery.
 * Keeps ordinary Wi-Fi, Ethernet, and {@code bridge0}; skips tunnels, virtual adapters, and VPNs.
 */
public final class LanInterfaceFilter {

    private static final String[] SKIP_NAME_PREFIXES = {
            "utun", "awdl", "docker", "br-", "veth", "virbr", "vmnet", "vbox",
            "wg", "tun", "tap", "tailscale", "zt"
    };

    private static final String[] WINDOWS_DISPLAY_MARKERS = {
            "vpn", "tap", "wireguard", "tailscale", "hyper-v", "virtualbox", "vmware"
    };

    private LanInterfaceFilter() {
    }

    public static boolean isEligible(NetworkInterface ni) {
        if (ni == null) {
            return false;
        }
        try {
            return isEligible(
                    ni.getName(),
                    ni.getDisplayName(),
                    ni.isUp(),
                    ni.isLoopback(),
                    ni.isVirtual(),
                    ni.isPointToPoint());
        } catch (SocketException e) {
            return false;
        }
    }

    public static boolean isEligible(
            String name,
            String displayName,
            boolean up,
            boolean loopback,
            boolean virtual,
            boolean pointToPoint) {
        return isEligible(name, displayName, up, loopback, virtual, pointToPoint, isWindows());
    }

    static boolean isEligible(
            String name,
            String displayName,
            boolean up,
            boolean loopback,
            boolean virtual,
            boolean pointToPoint,
            boolean windows) {
        if (!up || loopback || virtual || pointToPoint) {
            return false;
        }
        if (name == null || name.isBlank()) {
            return false;
        }
        String lowerName = name.toLowerCase(Locale.ROOT);
        for (String prefix : SKIP_NAME_PREFIXES) {
            if (lowerName.startsWith(prefix)) {
                return false;
            }
        }
        if (windows && displayName != null && !displayName.isBlank()) {
            String lowerDisplay = displayName.toLowerCase(Locale.ROOT);
            for (String marker : WINDOWS_DISPLAY_MARKERS) {
                if (lowerDisplay.contains(marker)) {
                    return false;
                }
            }
        }
        return true;
    }

    static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
