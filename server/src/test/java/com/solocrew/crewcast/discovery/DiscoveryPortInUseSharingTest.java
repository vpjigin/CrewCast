package com.solocrew.crewcast.discovery;

import com.solocrew.crewcast.facade.SharingService;
import com.solocrew.crewcast.settings.SettingsStore;
import com.solocrew.crewcast.share.ShareRegistry;
import com.solocrew.crewcast.support.CrewcastSpringTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.port=0",
        "crewcast.discovery.loopback=true",
        "crewcast.discovery.port=47831",
        "crewcast.discovery.announce-interval-ms=200"
})
class DiscoveryPortInUseSharingTest extends CrewcastSpringTestBase {

    @Autowired
    SharingService sharingService;

    @Autowired
    DiscoveryService discoveryService;

    @Autowired
    ShareRegistry shareRegistry;

    @Autowired
    SettingsStore settingsStore;

    @BeforeEach
    void setUp() throws Exception {
        sharingService.stopSharing();
        var settings = settingsStore.getSettings();
        settings.setShares(new java.util.ArrayList<>());
        settings.setLetTvsFindThisComputer(true);
        settings.setStartTunnelWhenSharingStarts(false);
        settingsStore.update(settings);
        Path shareDir = Files.createTempDirectory("crewcast-discovery-port-");
        shareDir.toFile().deleteOnExit();
        Files.writeString(shareDir.resolve("clip.mp4"), "video");
        shareRegistry.addFolder(shareDir);
    }

    @AfterEach
    void tearDown() {
        sharingService.stopSharing();
    }

    @Test
    void occupiedDiscoveryPortDoesNotBreakSharing() throws Exception {
        try (DatagramSocket occupier = new DatagramSocket(null)) {
            occupier.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 47831));
            sharingService.startSharing();
            long deadline = System.currentTimeMillis() + 4000;
            while (System.currentTimeMillis() < deadline && !discoveryService.isRunning()) {
                TimeUnit.MILLISECONDS.sleep(25);
            }
            assertTrue(sharingService.isSharingActive());
            assertTrue(discoveryService.isRunning());
            assertTrue(discoveryService.boundPort() > 0);
            assertTrue(discoveryService.boundPort() != 47831);
        }
    }
}
