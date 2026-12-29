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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.port=0",
        "crewcast.discovery.loopback=true",
        "crewcast.discovery.port=0",
        "crewcast.discovery.announce-interval-ms=200"
})
class DiscoverySharingIntegrationTest extends CrewcastSpringTestBase {

    @Autowired
    SharingService sharingService;

    @Autowired
    DiscoveryService discoveryService;

    @Autowired
    ShareRegistry shareRegistry;

    @Autowired
    SettingsStore settingsStore;

    Path shareDir;

    @BeforeEach
    void setUp() throws Exception {
        sharingService.stopSharing();
        var settings = settingsStore.getSettings();
        settings.setShares(new java.util.ArrayList<>());
        settings.setLetTvsFindThisComputer(true);
        settings.setStartTunnelWhenSharingStarts(false);
        settingsStore.update(settings);
        shareDir = Files.createTempDirectory("crewcast-discovery-share-");
        shareDir.toFile().deleteOnExit();
        Files.writeString(shareDir.resolve("clip.mp4"), "video");
        shareRegistry.addFolder(shareDir);
    }

    @AfterEach
    void tearDown() {
        sharingService.stopSharing();
    }

    @Test
    void startAndStopFollowSharing() throws Exception {
        sharingService.startSharing();
        awaitDiscovery(true);
        assertTrue(sharingService.isSharingActive());
        sharingService.stopSharing();
        awaitDiscovery(false);
        assertFalse(discoveryService.isSocketOpen());
    }

    @Test
    void settingOffMeansNoSocketWhileSharing() throws Exception {
        var settings = settingsStore.getSettings();
        settings.setLetTvsFindThisComputer(false);
        settingsStore.update(settings);
        sharingService.startSharing();
        TimeUnit.MILLISECONDS.sleep(400);
        assertTrue(sharingService.isSharingActive());
        assertFalse(discoveryService.isRunning());
        assertFalse(discoveryService.isSocketOpen());
    }

    @Test
    void changingSettingWhileSharingTakesEffectImmediately() throws Exception {
        sharingService.startSharing();
        awaitDiscovery(true);

        var off = settingsStore.getSettings();
        off.setLetTvsFindThisComputer(false);
        sharingService.saveSettings(off);
        awaitDiscovery(false);
        assertTrue(sharingService.isSharingActive());

        var on = settingsStore.getSettings();
        on.setLetTvsFindThisComputer(true);
        sharingService.saveSettings(on);
        awaitDiscovery(true);
        assertTrue(sharingService.isSharingActive());
    }

    private void awaitDiscovery(boolean running) throws Exception {
        long deadline = System.currentTimeMillis() + 4000;
        while (System.currentTimeMillis() < deadline) {
            if (discoveryService.isRunning() == running
                    && discoveryService.isSocketOpen() == running) {
                return;
            }
            TimeUnit.MILLISECONDS.sleep(25);
        }
        throw new AssertionError("discovery running=" + discoveryService.isRunning()
                + " socket=" + discoveryService.isSocketOpen() + " expected " + running);
    }
}
