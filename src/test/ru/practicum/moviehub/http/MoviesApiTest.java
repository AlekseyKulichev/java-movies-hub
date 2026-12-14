package ru.practicum.moviehub.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practicum.moviehub.store.MoviesStore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MoviesApiTest {
    private static final String BASE = "http://localhost:8080";
    private static final String JSON_CONTENT_TYPE = "application/json; charset=UTF-8";
    private static final int VALID_YEAR = 2000;

    private static MoviesServer server;
    private static MoviesStore store;
    private static HttpClient client;

    @BeforeAll
    static void beforeAll() {
        store = new MoviesStore();
        server = new MoviesServer(store, 8080);
        server.start();
        client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    @BeforeEach
    void beforeEach() {
        store.clear();
    }

    @AfterAll
    static void afterAll() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    void getMovies_whenEmpty_returnsEmptyArray() throws Exception {
        HttpResponse<String> response = send("GET", "/movies", null, null);

        assertEquals(200, response.statusCode());
        assertJsonContentType(response);
        assertEquals(0, jsonArray(response).size());
    }

    @Test
    void postMovie_whenValid_createsMovie() throws Exception {
        HttpResponse<String> response = send("POST", "/movies", movieJson("Arrival", VALID_YEAR), JSON_CONTENT_TYPE);

        assertEquals(201, response.statusCode());
        assertJsonContentType(response);
        JsonObject movie = jsonObject(response);
        assertEquals(1, movie.get("id").getAsInt());
        assertEquals("Arrival", movie.get("title").getAsString());
        assertEquals(VALID_YEAR, movie.get("year").getAsInt());

        HttpResponse<String> listResponse = send("GET", "/movies", null, null);
        assertEquals(1, jsonArray(listResponse).size());
    }

    @Test
    void postMovie_whenTitleIsEmpty_returnsValidationError() throws Exception {
        assertValidationFailure(movieJson("  ", VALID_YEAR), "название не должно быть пустым");
    }

    @Test
    void postMovie_whenTitleIsTooLong_returnsValidationError() throws Exception {
        assertValidationFailure(movieJson("a".repeat(101), VALID_YEAR), "100 символов");
    }

    @Test
    void postMovie_whenYearIsOutOfRange_returnsValidationError() throws Exception {
        assertValidationFailure(movieJson("Film", 1887), "год должен быть между");
        assertValidationFailure(movieJson("Film", LocalDate.now().getYear() + 2), "год должен быть между");
    }

    @Test
    void postMovie_whenContentTypeIsUnsupported_returns415() throws Exception {
        HttpResponse<String> response = send("POST", "/movies", movieJson("Film", VALID_YEAR), "text/plain");

        assertEquals(415, response.statusCode());
        assertTrue(jsonObject(response).has("error"));
    }

    @Test
    void postMovie_whenJsonIsMalformed_returns400() throws Exception {
        HttpResponse<String> response = send("POST", "/movies", "{invalid", JSON_CONTENT_TYPE);

        assertEquals(400, response.statusCode());
        assertTrue(jsonObject(response).has("error"));
    }

    @Test
    void getMovie_whenIdExists_returnsMovie() throws Exception {
        store.add("Arrival", VALID_YEAR);

        HttpResponse<String> response = send("GET", "/movies/1", null, null);

        assertEquals(200, response.statusCode());
        assertJsonContentType(response);
        assertEquals("Arrival", jsonObject(response).get("title").getAsString());
    }

    @Test
    void getMovie_whenIdDoesNotExist_returns404() throws Exception {
        HttpResponse<String> response = send("GET", "/movies/99", null, null);

        assertEquals(404, response.statusCode());
        assertTrue(jsonObject(response).has("error"));
    }

    @Test
    void getMovie_whenIdIsNotNumeric_returns400() throws Exception {
        HttpResponse<String> response = send("GET", "/movies/nope", null, null);

        assertEquals(400, response.statusCode());
        assertTrue(jsonObject(response).has("error"));
    }

    @Test
    void deleteMovie_whenIdExists_returns204AndRemovesMovie() throws Exception {
        store.add("Arrival", VALID_YEAR);

        HttpResponse<String> response = send("DELETE", "/movies/1", null, null);

        assertEquals(204, response.statusCode());
        assertJsonContentType(response);
        assertEquals(0, store.findAll().size());
    }

    @Test
    void deleteMovie_whenIdDoesNotExist_returns404() throws Exception {
        HttpResponse<String> response = send("DELETE", "/movies/99", null, null);

        assertEquals(404, response.statusCode());
        assertTrue(jsonObject(response).has("error"));
    }

    @Test
    void deleteMovie_whenIdIsNotNumeric_returns400() throws Exception {
        HttpResponse<String> response = send("DELETE", "/movies/nope", null, null);

        assertEquals(400, response.statusCode());
        assertTrue(jsonObject(response).has("error"));
    }

    @Test
    void getMovies_whenYearIsProvided_filtersMovies() throws Exception {
        store.add("First", 2000);
        store.add("Second", 2001);

        HttpResponse<String> response = send("GET", "/movies?year=2000", null, null);

        assertEquals(200, response.statusCode());
        assertJsonContentType(response);
        JsonArray movies = jsonArray(response);
        assertEquals(1, movies.size());
        assertEquals("First", movies.get(0).getAsJsonObject().get("title").getAsString());
    }

    @Test
    void getMovies_whenYearHasNoMatches_returnsEmptyArray() throws Exception {
        HttpResponse<String> response = send("GET", "/movies?year=2000", null, null);

        assertEquals(200, response.statusCode());
        assertEquals(0, jsonArray(response).size());
    }

    @Test
    void getMovies_whenYearIsNotNumeric_returns400() throws Exception {
        HttpResponse<String> response = send("GET", "/movies?year=unknown", null, null);

        assertEquals(400, response.statusCode());
        assertTrue(jsonObject(response).has("error"));
    }

    @Test
    void unsupportedMethod_returns405() throws Exception {
        HttpResponse<String> response = send("PUT", "/movies", "{}", JSON_CONTENT_TYPE);

        assertEquals(405, response.statusCode());
        assertTrue(jsonObject(response).has("error"));
    }

    private void assertValidationFailure(String json, String expectedDetail) throws Exception {
        HttpResponse<String> response = send("POST", "/movies", json, JSON_CONTENT_TYPE);

        assertEquals(422, response.statusCode());
        JsonObject error = jsonObject(response);
        assertTrue(error.has("error"));
        assertTrue(error.getAsJsonArray("details").toString().contains(expectedDetail));
    }

    private HttpResponse<String> send(String method, String path, String body, String contentType) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder()
                .uri(URI.create(BASE + path))
                .timeout(Duration.ofSeconds(2));
        if (contentType != null) {
            request.header("Content-Type", contentType);
        }
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private String movieJson(String title, int year) {
        return "{\"title\":" + new com.google.gson.Gson().toJson(title) + ",\"year\":" + year + "}";
    }

    private JsonObject jsonObject(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private JsonArray jsonArray(HttpResponse<String> response) {
        return JsonParser.parseString(response.body()).getAsJsonArray();
    }

    private void assertJsonContentType(HttpResponse<String> response) {
        assertEquals(JSON_CONTENT_TYPE, response.headers().firstValue("Content-Type").orElse(""));
    }
}
