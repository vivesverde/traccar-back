package org.traccar.web;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class WebServerCompressionTest {

    private static final byte[] CONTENT = "{\"name\":\"geofence\"},".repeat(1000).getBytes(StandardCharsets.UTF_8);

    private static Server server;
    private static int port;

    @BeforeAll
    public static void before() throws Exception {
        ServletContextHandler servletHandler = new ServletContextHandler();
        servletHandler.addServlet(new ServletHolder(new HttpServlet() {
            @Override
            protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
                String path = request.getRequestURI();
                if (path.endsWith(".js")) {
                    response.setContentType("text/javascript");
                } else if (path.endsWith(".mp3")) {
                    response.setContentType("audio/mpeg");
                } else {
                    response.setContentType("application/json");
                }
                response.getOutputStream().write(CONTENT);
            }
        }), "/*");
        server = new Server(0);
        server.setHandler(WebServer.createCompressionHandler(servletHandler));
        server.start();
        port = ((ServerConnector) server.getConnectors()[0]).getLocalPort();
    }

    @AfterAll
    public static void after() throws Exception {
        server.stop();
    }

    private HttpResponse<byte[]> get(String path, boolean acceptGzip) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (acceptGzip) {
            builder.header("Accept-Encoding", "gzip");
        }
        HttpClient client = HttpClient.newHttpClient();
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private void assertCompressed(String path) throws Exception {
        HttpResponse<byte[]> response = get(path, true);
        assertEquals("gzip", response.headers().firstValue("Content-Encoding").orElse(null), path);
        assertTrue(response.body().length < CONTENT.length, path);
        try (GZIPInputStream stream = new GZIPInputStream(new ByteArrayInputStream(response.body()))) {
            assertArrayEquals(CONTENT, stream.readAllBytes(), path);
        }
    }

    private void assertNotCompressed(String path, boolean acceptGzip) throws Exception {
        HttpResponse<byte[]> response = get(path, acceptGzip);
        assertTrue(response.headers().firstValue("Content-Encoding").isEmpty(), path);
        assertArrayEquals(CONTENT, response.body(), path);
    }

    @Test
    public void testCompressesGeofencesAndAssets() throws Exception {
        assertCompressed("/api/geofences");
        assertCompressed("/api/geofences?groupId=1");
        assertCompressed("/assets/index.js");
    }

    @Test
    public void testLeavesOtherResponsesUntouched() throws Exception {
        assertNotCompressed("/api/geofences/1", true);
        assertNotCompressed("/api/devices", true);
        assertNotCompressed("/assets/alarm.mp3", true);
        assertNotCompressed("/index.html", true);
    }

    @Test
    public void testRespectsClientsWithoutGzip() throws Exception {
        assertNotCompressed("/api/geofences", false);
        assertNotCompressed("/assets/index.js", false);
    }

}
