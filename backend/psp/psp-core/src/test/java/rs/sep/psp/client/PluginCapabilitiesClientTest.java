package rs.sep.psp.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import rs.sep.psp.exception.ValidationException;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PluginCapabilitiesClientTest {

    private final PluginCapabilitiesClient client = new PluginCapabilitiesClient();
    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void readsTheCapabilities() throws IOException {
        String baseUrl = serve(200, """
                {"methods":["PAYONEER"],"currencies":["EUR","USD"],"version":"1.0.0"}""");

        assertThat(client.fetch(baseUrl)).isEqualTo(
                new PluginCapabilities(List.of("PAYONEER"), List.of("EUR", "USD"), "1.0.0"));
        assertThat(client.fetch(baseUrl + "/").version()).isEqualTo("1.0.0");
    }

    @Test
    void errorStatusMeansUnreachable() throws IOException {
        String baseUrl = serve(503, "down");

        assertRejected(baseUrl, "plugin.unreachable");
    }

    @Test
    void closedPortMeansUnreachable() throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }

        assertRejected("http://localhost:" + port, "plugin.unreachable");
    }

    @Test
    void nonJsonAnswerIsAnInvalidContract() throws IOException {
        String baseUrl = serve(200, "<html>hello</html>");

        assertRejected(baseUrl, "plugin.invalidContract");
    }

    private void assertRejected(String baseUrl, String code) {
        assertThatThrownBy(() -> client.fetch(baseUrl))
                .isInstanceOf(ValidationException.class)
                .hasFieldOrPropertyWithValue("code", code);
    }

    private String serve(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/capabilities", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        return "http://localhost:" + server.getAddress().getPort();
    }
}
