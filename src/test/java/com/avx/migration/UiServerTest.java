package com.avx.migration;

import com.avx.migration.testapp.TestApp;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = TestApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "migration.mode=NON_INTERACTIVE",
        "migration.enabled=false",
        "migration.ui.enabled=true",
        "migration.ui.port=33339",
        "migration.ui.username=admin",
        "migration.ui.password=secret"
})
class UiServerTest {

    @LocalServerPort int mainPort;
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(int port, String path, boolean auth) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (auth) {
            builder.header("Authorization", "Basic " + Base64.getEncoder().encodeToString("admin:secret".getBytes()));
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void uiPortServesTheConsoleAndTheApi() throws Exception {
        assertThat(get(33339, "/", false).statusCode()).isEqualTo(401);

        var index = get(33339, "/", true);
        assertThat(index.statusCode()).isEqualTo(200);
        assertThat(index.body()).contains("DB Migrator");
        assertThat(get(33339, "/history", true).statusCode()).as("SPA fallback").isEqualTo(200);

        var api = get(33339, "/api/migrations", true);
        assertThat(api.statusCode()).isEqualTo(200);
        assertThat(api.body()).contains("copy-customers").contains("TABLE_COPY");

        assertThat(get(33339, "/api/migrations/datasources", true).body()).contains("\"status\":\"UP\"");
    }

    @Test
    void mainPortDoesNotExposeTheApiOutsideInteractiveMode() throws Exception {
        assertThat(get(mainPort, "/api/migrations", true).statusCode()).isEqualTo(404);
    }
}
