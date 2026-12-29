package com.solocrew.crewcast.system;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanInterfaceFilterTest {

    @Test
    void keepsWifiEthernetAndBridge0() {
        assertTrue(eligible("en0", "Wi-Fi"));
        assertTrue(eligible("eth0", "Ethernet"));
        assertTrue(eligible("wlan0", "wlan0"));
        assertTrue(eligible("bridge0", "bridge0"));
        assertTrue(eligible("en1", "Thunderbolt Ethernet"));
    }

    @Test
    void skipsDownLoopbackVirtualAndPointToPoint() {
        assertFalse(LanInterfaceFilter.isEligible("en0", "Wi-Fi", false, false, false, false));
        assertFalse(LanInterfaceFilter.isEligible("lo0", "lo0", true, true, false, false));
        assertFalse(LanInterfaceFilter.isEligible("en0", "Wi-Fi", true, false, true, false));
        assertFalse(LanInterfaceFilter.isEligible("ppp0", "ppp0", true, false, false, true));
    }

    @Test
    void skipsTunnelAndVirtualAdapterNames() {
        assertFalse(eligible("utun0", "utun0"));
        assertFalse(eligible("awdl0", "awdl0"));
        assertFalse(eligible("docker0", "docker0"));
        assertFalse(eligible("br-abc123", "br-abc123"));
        assertFalse(eligible("veth0", "veth0"));
        assertFalse(eligible("virbr0", "virbr0"));
        assertFalse(eligible("vmnet1", "vmnet1"));
        assertFalse(eligible("vboxnet0", "vboxnet0"));
        assertFalse(eligible("wg0", "wg0"));
        assertFalse(eligible("tun0", "tun0"));
        assertFalse(eligible("tap0", "tap0"));
        assertFalse(eligible("tailscale0", "tailscale0"));
        assertFalse(eligible("zt0", "zt0"));
    }

    @Test
    void windowsDisplayNameSkipsVpnAndHypervisors() {
        assertFalse(windows("eth0", "Cisco VPN Adapter"));
        assertFalse(windows("eth1", "TAP-Windows Adapter"));
        assertFalse(windows("eth2", "WireGuard Tunnel"));
        assertFalse(windows("eth3", "Tailscale Tunnel"));
        assertFalse(windows("eth4", "Hyper-V Virtual Ethernet Adapter"));
        assertFalse(windows("eth5", "VirtualBox Host-Only Network"));
        assertFalse(windows("eth6", "VMware Network Adapter"));
        assertTrue(windows("eth7", "Intel Ethernet"));
        assertTrue(windows("bridge0", "bridge0"));
    }

    @Test
    void hyperVSwitchIsUsedWhenItIsTheOnlyRealAdapter() {
        var hyperV = adapter("eth4", "Hyper-V Virtual Ethernet Adapter #2", true);
        var unplugged = adapter("eth7", "Intel Ethernet", false);
        assertEquals(List.of(hyperV), select(List.of(hyperV, unplugged), true));
    }

    @Test
    void realAdapterWinsOverHyperV() {
        var hyperV = adapter("eth4", "Hyper-V Virtual Ethernet Adapter", true);
        var wifi = adapter("wlan1", "Intel Wi-Fi 6", true);
        assertEquals(List.of(wifi), select(List.of(hyperV, wifi), true));
    }

    @Test
    void fallbackStillSkipsDockerAndMacTunnels() {
        assertEquals(List.of(), select(List.of(
                adapter("docker0", "docker0", true),
                adapter("utun3", "utun3", true),
                adapter("vmnet8", "vmnet8", true)), false));
    }

    private static LanInterfaceFilter.Adapter adapter(String name, String displayName, boolean privateIpv4) {
        return new LanInterfaceFilter.Adapter(name, displayName, true, false, false, false, privateIpv4);
    }

    private static List<LanInterfaceFilter.Adapter> select(List<LanInterfaceFilter.Adapter> all, boolean windows) {
        return LanInterfaceFilter.select(all, Function.identity(), windows);
    }

    private static boolean windows(String name, String displayName) {
        return LanInterfaceFilter.isEligible(name, displayName, true, false, false, false, true);
    }

    private static boolean eligible(String name, String displayName) {
        return LanInterfaceFilter.isEligible(name, displayName, true, false, false, false);
    }
}
