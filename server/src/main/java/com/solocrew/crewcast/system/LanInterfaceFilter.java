package com.solocrew.crewcast.system;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Shared LAN interface filter for address detection and TV discovery.
 * Keeps ordinary Wi-Fi, Ethernet, and {@code bridge0}; skips tunnels, virtual adapters, and VPNs.
 * If that leaves nothing with a private IPv4 address, the looser v1.0.3 rules apply, because the only
 * real adapter can look virtual (for example a Hyper-V external switch on Windows).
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

    /** What the filter needs to know about an interface; lets tests use made-up adapters. */
    record Adapter(
            String name,
            String displayName,
            boolean up,
            boolean loopback,
            boolean virtual,
            boolean pointToPoint,
            boolean hasPrivateIpv4) {
    }

    /** Interfaces to use for the Wi-Fi link and TV discovery, in system order. */
    public static List<NetworkInterface> lanInterfaces() throws SocketException {
        Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
        if (all == null) {
            return List.of();
        }
        return select(Collections.list(all), LanInterfaceFilter::describe, isWindows());
    }

    static <T> List<T> select(List<T> interfaces, Function<T, Adapter> describe, boolean windows) {
        List<T> preferred = new ArrayList<>();
        List<T> fallback = new ArrayList<>();
        for (T candidate : interfaces) {
            Adapter a = candidate == null ? null : describe.apply(candidate);
            if (a == null || !a.hasPrivateIpv4()) {
                continue;
            }
            if (isEligible(a.name(), a.displayName(), a.up(), a.loopback(), a.virtual(), a.pointToPoint(), windows)) {
                preferred.add(candidate);
            }
            if (isEligibleFallback(a)) {
                fallback.add(candidate);
            }
        }
        return preferred.isEmpty() ? fallback : preferred;
    }

    private static Adapter describe(NetworkInterface ni) {
        try {
            return new Adapter(
                    ni.getName(),
                    ni.getDisplayName(),
                    ni.isUp(),
                    ni.isLoopback(),
                    ni.isVirtual(),
                    ni.isPointToPoint(),
                    hasPrivateIpv4(ni));
        } catch (SocketException e) {
            return null;
        }
    }

    private static boolean hasPrivateIpv4(NetworkInterface ni) {
        for (InetAddress address : Collections.list(ni.getInetAddresses())) {
            if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                return true;
            }
        }
        return false;
    }

    /** The v1.0.3 LanIpDetector rules. */
    private static boolean isEligibleFallback(Adapter a) {
        if (!a.up() || a.loopback() || a.virtual() || a.name() == null) {
            return false;
        }
        String name = a.name().toLowerCase(Locale.ROOT);
        return !name.startsWith("utun") && !name.startsWith("awdl") && !name.contains("docker")
                && !name.contains("vmnet") && !name.contains("vbox");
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
