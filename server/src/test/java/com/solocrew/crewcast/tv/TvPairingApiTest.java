package com.solocrew.crewcast.tv;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.solocrew.crewcast.access.SharingState;
import com.solocrew.crewcast.facade.SharingService;
import com.solocrew.crewcast.settings.SettingsStore;
import com.solocrew.crewcast.share.ShareRegistry;
import com.solocrew.crewcast.support.CrewcastSpringTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class TvPairingApiTest extends CrewcastSpringTestBase {

    private static final String LAN = "192.168.1.9";
    private static final String BODY = "{\"tvId\":\"0123456789abcdef\",\"name\":\"Living room\"}";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    SharingState sharingState;
    @Autowired
    SharingService sharingService;
    @Autowired
    ShareRegistry shareRegistry;
    @Autowired
    SettingsStore settingsStore;

    @BeforeEach
    void shareWithTheKeyRequired() throws Exception {
        access(true, false);
        Path video = Files.createTempFile("crewcast-tv-", ".mkv");
        video.toFile().deleteOnExit();
        shareRegistry.addFile(video);
        sharingState.setSharingActive(true);
    }

    @AfterEach
    void cleanUp() {
        sharingService.pairedTvs().forEach(tv -> sharingService.removePairedTv(tv.id()));
        sharingService.stopSharing();
        access(true, true);
    }

    private void access(boolean requireKey, boolean sameWifi) {
        var settings = settingsStore.getSettings();
        settings.setRequirePrivateKey(requireKey);
        settings.setAllowSameWifiAccess(sameWifi);
        settingsStore.update(settings);
    }

    private static MockHttpServletRequestBuilder from(String address, MockHttpServletRequestBuilder request) {
        return request.with(r -> {
            r.setRemoteAddr(address);
            return r;
        });
    }

    private static MockHttpServletRequestBuilder ask(String address) {
        return from(address, post("/api/tv/pair")).contentType(MediaType.APPLICATION_JSON).content(BODY);
    }

    private JsonNode json(MockHttpServletRequestBuilder request) throws Exception {
        return new ObjectMapper().readTree(mockMvc.perform(request.header("X-Crewcast-TV", "1"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private String pair() throws Exception {
        JsonNode asked = json(ask(LAN));
        sharingService.answerPairing(asked.get("requestId").asText(), true);
        JsonNode answer = json(from(LAN, get("/api/tv/pair/" + asked.get("requestId").asText())));
        assertEquals("allowed", answer.get("status").asText());
        return answer.get("token").asText();
    }

    private void expect(int code, MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(status().is(code));
    }

    @Test
    void aPairedTvGetsInUntilItIsRemoved() throws Exception {
        expect(403, from(LAN, get("/api/browse")));
        String bearer = "Bearer " + pair();
        expect(200, from(LAN, get("/api/browse")).header("Authorization", bearer));

        // New link is for links that got out. It doesn't touch the owner's TVs.
        sharingService.regenerateAccessToken();
        expect(200, from(LAN, get("/api/browse")).header("Authorization", bearer));

        sharingState.setSharingActive(false);
        expect(503, from(LAN, get("/api/browse")).header("Authorization", bearer));
        sharingState.setSharingActive(true);

        sharingService.removePairedTv(sharingService.pairedTvs().getFirst().id());
        expect(403, from(LAN, get("/api/browse")).header("Authorization", bearer));
    }

    @Test
    void theKeyWorksOnlyInsideTheHomeNetwork() throws Exception {
        String bearer = "Bearer " + pair();
        expect(403, from("203.0.113.7", get("/api/browse")).header("Authorization", bearer));
        expect(403, from("127.0.0.1", get("/api/browse")).header("Authorization", bearer).header("Cf-Connecting-Ip", "203.0.113.7"));
        expect(403, from("127.0.0.1", get("/api/browse")).header("Authorization", bearer).header("Cf-Connecting-Ip", "192.168.1.9"));
        expect(403, from(LAN, get("/api/browse")).header("Authorization", bearer + "0"));
    }

    @Test
    void askingWorksOnlyFromATvInsideTheHomeNetwork() throws Exception {
        expect(403, ask(LAN));
        expect(403, ask("203.0.113.7").header("X-Crewcast-TV", "1"));
        expect(403, ask("127.0.0.1").header("X-Crewcast-TV", "1").header("Cf-Connecting-Ip", "192.168.1.9"));
        expect(400, from(LAN, post("/api/tv/pair")).header("X-Crewcast-TV", "1")
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"no id\"}"));
        sharingState.setSharingActive(false);
        expect(503, ask(LAN).header("X-Crewcast-TV", "1"));
    }

    @Test
    void thePairingHeaderOpensNothingElse() throws Exception {
        for (String path : new String[]{"/api/browse", "/api/tv/pair/../../browse", "/api/tv/pair/x", "/api/tv/pair;/../../browse"}) {
            int code = mockMvc.perform(from(LAN, get(java.net.URI.create(path))).header("X-Crewcast-TV", "1")).andReturn().getResponse().getStatus();
            assertFalse(code == 200, path + " returned " + code);
        }
    }

    @Test
    void refusingAndIdentity() throws Exception {
        JsonNode asked = json(ask(LAN));
        String url = "/api/tv/pair/" + asked.get("requestId").asText();
        assertEquals("pending", json(from(LAN, get(url))).get("status").asText());
        sharingService.answerPairing(asked.get("requestId").asText(), false);
        JsonNode answer = json(from(LAN, get(url)));
        assertEquals("denied", answer.get("status").asText());
        assertFalse(answer.has("token"));
        assertEquals("expired", json(from(LAN, get(url))).get("status").asText());

        JsonNode info = json(from(LAN, get("/api/tv/info")));
        assertEquals(36, info.get("instanceId").asText().length());
        assertEquals(2, info.size());
    }
}
