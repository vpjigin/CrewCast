package com.solocrew.crewcast.web;

import com.solocrew.crewcast.access.AccessSession;
import com.solocrew.crewcast.access.SharingState;
import com.solocrew.crewcast.settings.SettingsStore;
import com.solocrew.crewcast.share.ShareRegistry;
import com.solocrew.crewcast.support.CrewcastSpringTestBase;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.port=0")
@AutoConfigureMockMvc
class SharedFileApiTest extends CrewcastSpringTestBase {

    @LocalServerPort
    int port;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    AccessSession accessSession;

    @Autowired
    SharingState sharingState;

    @Autowired
    ShareRegistry shareRegistry;

    @Autowired
    SettingsStore settingsStore;

    Path shareDir;
    Path pdfFile;
    String pdfId;

    @BeforeEach
    void setUp() throws Exception {
        settingsStore.getSettings().setShares(new java.util.ArrayList<>());
        settingsStore.save();
        var settings = settingsStore.getSettings();
        settings.setRequirePrivateKey(true);
        settings.setAllowSameWifiAccess(true);
        settingsStore.update(settings);
        sharingState.setSharingActive(true);

        shareDir = Files.createTempDirectory("crewcast-share-");
        shareDir.toFile().deleteOnExit();
        pdfFile = shareDir.resolve("notes.pdf");
        Files.writeString(pdfFile, "%PDF-1.4 test", StandardCharsets.UTF_8);
        shareRegistry.addFolder(shareDir);
        pdfId = shareRegistry.listSharedFiles().stream()
                .filter(f -> f.name().equals("notes.pdf"))
                .findFirst()
                .orElseThrow()
                .id();
    }

    @Test
    void listIncludesNonVideoFilesWithKindAndSize() throws Exception {
        String token = accessSession.getToken();
        mockMvc.perform(get("/api/files").param("t", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.files", hasSize(greaterThan(0))))
                .andExpect(jsonPath("$.files[*].name", hasItem("notes.pdf")))
                .andExpect(jsonPath("$.files[?(@.name=='notes.pdf')].kind", hasItem("Document")))
                .andExpect(jsonPath("$.files[?(@.name=='notes.pdf')].sizeBytes", hasItem(greaterThan(0))));
    }

    @Test
    void downloadSetsAttachmentAndFilename() throws Exception {
        String token = accessSession.getToken();
        mockMvc.perform(get("/file/" + pdfId).param("download", "true").param("t", token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString("notes.pdf")));
    }

    @Test
    void downloadUnicodeFilenameUsesRfc5987() throws Exception {
        Path unicode = shareDir.resolve("café résumé.pdf");
        Files.writeString(unicode, "%PDF", StandardCharsets.UTF_8);
        String id = shareRegistry.listSharedFiles().stream()
                .filter(f -> f.name().equals("café résumé.pdf"))
                .findFirst()
                .orElseThrow()
                .id();
        String token = accessSession.getToken();
        mockMvc.perform(get("/file/" + id).param("download", "1").param("t", token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.anyOf(
                                org.hamcrest.Matchers.containsString("filename*=UTF-8''"),
                                org.hamcrest.Matchers.containsString("utf-8''"))));
    }

    @Test
    void downloadWithoutTokenWhenRequiredReturns403() throws Exception {
        mockMvc.perform(get("/file/" + pdfId).param("download", "true")
                        .header("Cf-Connecting-Ip", "203.0.113.10")
                        .with(req -> {
                            req.setRemoteAddr("127.0.0.1");
                            return req;
                        }))
                .andExpect(status().isForbidden());
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void symlinkOutsideShareIsRejected() throws Exception {
        Path outside = Files.createTempFile("outside-", ".txt");
        outside.toFile().deleteOnExit();
        Files.writeString(outside, "secret", StandardCharsets.UTF_8);
        Path link = shareDir.resolve("escape-link.txt");
        Files.createSymbolicLink(link, outside);
        String linkId = ShareRegistry.idForPath(link);
        String token = accessSession.getToken();
        mockMvc.perform(get("/file/" + linkId).param("download", "true").param("t", token))
                .andExpect(status().isNotFound());
    }

    @Test
    void unknownFileIdReturns404() throws Exception {
        String token = accessSession.getToken();
        mockMvc.perform(get("/file/deadbeef").param("download", "true").param("t", token))
                .andExpect(status().isNotFound());
    }

    @Test
    void hiddenFileInFolderNotListedOrDownloadable() throws Exception {
        Path hidden = shareDir.resolve(".secret");
        Files.writeString(hidden, "nope", StandardCharsets.UTF_8);
        String hiddenId = ShareRegistry.idForPath(hidden);
        String token = accessSession.getToken();
        mockMvc.perform(get("/api/files").param("t", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.files[*].name", org.hamcrest.Matchers.not(hasItem(".secret"))));
        mockMvc.perform(get("/file/" + hiddenId).param("download", "true").param("t", token))
                .andExpect(status().isNotFound());
    }

    @Test
    void gitAndNodeModulesSkipped() throws Exception {
        Files.createDirectories(shareDir.resolve(".git"));
        Files.writeString(shareDir.resolve(".git/config"), "git", StandardCharsets.UTF_8);
        Files.createDirectories(shareDir.resolve("node_modules/pkg"));
        Files.writeString(shareDir.resolve("node_modules/pkg/a.txt"), "mod", StandardCharsets.UTF_8);
        String token = accessSession.getToken();
        mockMvc.perform(get("/api/files").param("t", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.files[*].name", hasItem("notes.pdf")))
                .andExpect(jsonPath("$.files[*].name", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("config"))))
                .andExpect(jsonPath("$.files[*].name", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("a.txt"))));
    }

    @Test
    void explicitSingleFileShareOfNonVideoWorks() throws Exception {
        Path sheet = Files.createTempFile("crewcast-explicit-", ".txt");
        sheet.toFile().deleteOnExit();
        Files.writeString(sheet, "explicit", StandardCharsets.UTF_8);
        shareRegistry.addFile(sheet);
        String id = shareRegistry.listSharedFiles().stream()
                .filter(f -> f.name().equals(sheet.getFileName().toString()))
                .findFirst()
                .orElseThrow()
                .id();
        String token = accessSession.getToken();
        mockMvc.perform(get("/api/files").param("t", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.files[*].name", hasItem(sheet.getFileName().toString())));
        mockMvc.perform(get("/file/" + id).param("download", "true").param("t", token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString(sheet.getFileName().toString())));
    }

    @Test
    void rangeFirstBytesReturnsPartialContent() throws Exception {
        Path video = writeSharedBytes("clip.mp4", "ABCDEFGHIJ".getBytes(StandardCharsets.US_ASCII));
        String id = idForName("clip.mp4");
        String token = accessSession.getToken();
        mockMvc.perform(get("/file/" + id).param("t", token).header(HttpHeaders.RANGE, "bytes=0-3"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.ACCEPT_RANGES, "bytes"))
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 0-3/10"))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "video/mp4"))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION))
                .andExpect(content().bytes("ABCD".getBytes(StandardCharsets.US_ASCII)));
        assertTrue(Files.size(video) == 10);
    }

    @Test
    void rangeSuffixReturnsLastBytes() throws Exception {
        writeSharedBytes("clip.mp4", "ABCDEFGHIJ".getBytes(StandardCharsets.US_ASCII));
        String id = idForName("clip.mp4");
        String token = accessSession.getToken();
        mockMvc.perform(get("/file/" + id).param("t", token).header(HttpHeaders.RANGE, "bytes=-3"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 7-9/10"))
                .andExpect(content().bytes("HIJ".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void rangeOpenEndedReturnsRemainder() throws Exception {
        writeSharedBytes("clip.mp4", "ABCDEFGHIJ".getBytes(StandardCharsets.US_ASCII));
        String id = idForName("clip.mp4");
        String token = accessSession.getToken();
        mockMvc.perform(get("/file/" + id).param("t", token).header(HttpHeaders.RANGE, "bytes=7-"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 7-9/10"))
                .andExpect(content().bytes("HIJ".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void rangePastFourGigabytesOnSparseFile() throws Exception {
        Path sparse = shareDir.resolve("huge.mp4");
        long size = 5L * 1024 * 1024 * 1024;
        Assumptions.assumeTrue(tryCreateSparseFile(sparse, size), "sparse files are not supported");
        shareRegistry.addFolder(shareDir);
        String id = idForName("huge.mp4");
        String token = accessSession.getToken();
        long start = 4L * 1024 * 1024 * 1024 + 16;
        mockMvc.perform(get("/file/" + id).param("t", token)
                        .header(HttpHeaders.RANGE, "bytes=" + start + "-" + (start + 1)))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.ACCEPT_RANGES, "bytes"))
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + (start + 1) + "/" + size))
                .andExpect(header().string(HttpHeaders.CONTENT_LENGTH, "2"));
    }

    @Test
    void malformedRangeKeepsExistingSpringBehaviour() throws Exception {
        writeSharedBytes("clip.mp4", "ABCDEFGHIJ".getBytes(StandardCharsets.US_ASCII));
        String id = idForName("clip.mp4");
        String token = accessSession.getToken();
        mockMvc.perform(get("/file/" + id).param("t", token).header(HttpHeaders.RANGE, "bytes=abc"))
                .andExpect(status().isRequestedRangeNotSatisfiable())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes */10"))
                .andExpect(content().bytes("ABCDEFGHIJ".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void multiRangeStillReturnsPartialContent() throws Exception {
        writeSharedBytes("clip.mp4", "ABCDEFGHIJ".getBytes(StandardCharsets.US_ASCII));
        String id = idForName("clip.mp4");
        String token = accessSession.getToken();
        mockMvc.perform(get("/file/" + id).param("t", token).header(HttpHeaders.RANGE, "bytes=0-1,8-9"))
                .andExpect(status().isPartialContent());
    }

    @Test
    void unsatisfiableRangeReturns416WithEmptyBody() throws Exception {
        writeSharedBytes("clip.mp4", "ABCDEFGHIJ".getBytes(StandardCharsets.US_ASCII));
        String id = idForName("clip.mp4");
        String token = accessSession.getToken();
        MvcResult result = mockMvc.perform(get("/file/" + id).param("t", token)
                        .header(HttpHeaders.RANGE, "bytes=9999999999-"))
                .andExpect(status().isRequestedRangeNotSatisfiable())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes */10"))
                .andExpect(content().bytes(new byte[0]))
                .andReturn();
        assertEquals(0, result.getResponse().getContentAsByteArray().length);
    }

    @Test
    void headReturnsMetadataWithoutBody() throws Exception {
        writeSharedBytes("clip.webm", "ABCDEFGHIJ".getBytes(StandardCharsets.US_ASCII));
        String id = idForName("clip.webm");
        String token = accessSession.getToken();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/file/" + id + "?t=" + token))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<byte[]> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, response.statusCode());
        assertEquals("video/webm", response.headers().firstValue(HttpHeaders.CONTENT_TYPE).orElse("").split(";")[0].trim());
        assertEquals("10", response.headers().firstValue(HttpHeaders.CONTENT_LENGTH).orElse(""));
        assertEquals("bytes", response.headers().firstValue(HttpHeaders.ACCEPT_RANGES).orElse(""));
        assertEquals(0, response.body().length);
    }

    @Test
    void mkvDownloadKeepsOriginalBytesAndUsesMatroskaType() throws Exception {
        byte[] payload = new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x01, 0x02, 0x03};
        writeSharedBytes("movie.mkv", payload);
        String id = idForName("movie.mkv");
        String token = accessSession.getToken();
        MvcResult result = mockMvc.perform(get("/file/" + id).param("download", "true").param("t", token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "video/x-matroska"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString("movie.mkv")))
                .andReturn();
        assertArrayEquals(payload, result.getResponse().getContentAsByteArray());
    }

    @Test
    void fileGetWithoutKeyReturns403() throws Exception {
        writeSharedBytes("clip.mp4", "ABCDEFGHIJ".getBytes(StandardCharsets.US_ASCII));
        String id = idForName("clip.mp4");
        mockMvc.perform(get("/file/" + id)
                        .header("Cf-Connecting-Ip", "203.0.113.10")
                        .with(req -> {
                            req.setRemoteAddr("127.0.0.1");
                            return req;
                        }))
                .andExpect(status().isForbidden());
    }

    private Path writeSharedBytes(String name, byte[] bytes) throws Exception {
        Path file = shareDir.resolve(name);
        Files.write(file, bytes);
        shareRegistry.addFolder(shareDir);
        return file;
    }

    private String idForName(String name) throws Exception {
        return shareRegistry.listSharedFiles().stream()
                .filter(f -> f.name().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
    }

    private static boolean tryCreateSparseFile(Path path, long size) {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            channel.position(size - 1);
            channel.write(ByteBuffer.wrap(new byte[] {0x5A}));
            if (Files.size(path) != size) {
                return false;
            }
            Long allocated = allocatedBytes(path);
            return allocated != null && allocated < size;
        } catch (Exception e) {
            return false;
        }
    }

    private static Long allocatedBytes(Path path) {
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            ProcessBuilder builder;
            if (os.contains("mac")) {
                builder = new ProcessBuilder("stat", "-f", "%b", path.toString());
            } else if (os.contains("linux") || os.contains("nix") || os.contains("nux")) {
                builder = new ProcessBuilder("stat", "-c", "%b", path.toString());
            } else {
                return null;
            }
            builder.redirectErrorStream(true);
            Process process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).trim();
            if (process.waitFor() != 0 || output.isBlank()) {
                return null;
            }
            return Long.parseLong(output) * 512L;
        } catch (Exception e) {
            return null;
        }
    }
}
