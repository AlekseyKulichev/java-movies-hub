package ru.practicum.moviehub.http;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.sun.net.httpserver.HttpExchange;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class MoviesHandler extends BaseHttpHandler {
    private static final int EARLIEST_MOVIE_YEAR = 1888;
    private final MoviesStore store;

    public MoviesHandler(MoviesStore store) {
        this.store = store;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();

        if ("/movies".equals(path)) {
            handleCollection(exchange, method);
            return;
        }

        if (path.startsWith("/movies/")) {
            handleMovie(exchange, method, path.substring("/movies/".length()));
            return;
        }

        sendError(exchange, 404, "Эндпоинт не найден");
    }

    private void handleCollection(HttpExchange exchange, String method) throws IOException {
        switch (method) {
            case "GET" -> handleList(exchange);
            case "POST" -> handleCreate(exchange);
            default -> sendMethodNotAllowed(exchange, "GET, POST");
        }
    }

    private void handleList(HttpExchange exchange) throws IOException {
        Integer year = readYearQuery(exchange);
        if (year == null && hasYearQuery(exchange)) {
            sendError(exchange, 400, "Некорректный параметр запроса — 'year'");
            return;
        }

        List<Movie> movies = year == null ? store.findAll() : store.findByYear(year);
        sendJson(exchange, 200, GSON.toJson(movies));
    }

    private void handleCreate(HttpExchange exchange) throws IOException {
        if (!isJsonContentType(exchange.getRequestHeaders().getFirst("Content-Type"))) {
            sendError(exchange, 415, "Поддерживается только Content-Type application/json");
            return;
        }

        JsonObject request;
        try {
            JsonElement parsed = JsonParser.parseString(
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                sendError(exchange, 400, "Некорректный JSON");
                return;
            }
            request = parsed.getAsJsonObject();
        } catch (JsonParseException e) {
            sendError(exchange, 400, "Некорректный JSON");
            return;
        }

        List<String> details = new ArrayList<>();
        String title = readTitle(request.get("title"), details);
        Integer year = readMovieYear(request.get("year"), details);

        if (!details.isEmpty() || title == null || year == null) {
            sendJson(exchange, 422, GSON.toJson(new ErrorResponse("Ошибка валидации", details)));
            return;
        }

        Movie movie = store.add(title, year);
        sendJson(exchange, 201, GSON.toJson(movie));
    }

    private String readTitle(JsonElement element, List<String> details) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            details.add("название должно быть строкой");
            return null;
        }

        String title = element.getAsString();
        if (title.isBlank()) {
            details.add("название не должно быть пустым");
        } else if (title.length() > 100) {
            details.add("название не должно превышать 100 символов");
        }
        return title;
    }

    private Integer readMovieYear(JsonElement element, List<String> details) {
        Integer year = parseInteger(element);
        int latestYear = LocalDate.now().getYear() + 1;
        if (year == null || year < EARLIEST_MOVIE_YEAR || year > latestYear) {
            details.add("год должен быть между " + EARLIEST_MOVIE_YEAR + " и " + latestYear);
            return null;
        }
        return year;
    }

    private void handleMovie(HttpExchange exchange, String method, String idValue) throws IOException {
        if (idValue.isEmpty() || idValue.contains("/")) {
            sendError(exchange, 400, "Некорректный ID");
            return;
        }

        final int id;
        try {
            id = Integer.parseInt(idValue);
        } catch (NumberFormatException e) {
            sendError(exchange, 400, "Некорректный ID");
            return;
        }

        switch (method) {
            case "GET" -> {
                Movie movie = store.findById(id).orElse(null);
                if (movie == null) {
                    sendError(exchange, 404, "Фильм не найден");
                } else {
                    sendJson(exchange, 200, GSON.toJson(movie));
                }
            }
            case "DELETE" -> {
                if (store.delete(id)) {
                    sendNoContent(exchange);
                } else {
                    sendError(exchange, 404, "Фильм не найден");
                }
            }
            default -> sendMethodNotAllowed(exchange, "GET, DELETE");
        }
    }

    private Integer readYearQuery(HttpExchange exchange) {
        String rawQuery = exchange.getRequestURI().getRawQuery();
        if (rawQuery == null) {
            return null;
        }

        String found = null;
        for (String part : rawQuery.split("&", -1)) {
            String[] pair = part.split("=", 2);
            if ("year".equals(pair[0])) {
                if (found != null || pair.length != 2) {
                    return null;
                }
                found = pair[1];
            }
        }
        if (found == null) {
            return null;
        }
        try {
            return Integer.valueOf(found);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean hasYearQuery(HttpExchange exchange) {
        String rawQuery = exchange.getRequestURI().getRawQuery();
        if (rawQuery == null) {
            return false;
        }
        for (String part : rawQuery.split("&", -1)) {
            if ("year".equals(part.split("=", 2)[0])) {
                return true;
            }
        }
        return false;
    }

    private Integer parseInteger(JsonElement element) {
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (!primitive.isNumber()) {
            return null;
        }
        try {
            return new BigDecimal(primitive.getAsString()).intValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
    }

    private boolean isJsonContentType(String contentType) {
        if (contentType == null) {
            return false;
        }
        String[] parts = contentType.split(";");
        if (!"application/json".equalsIgnoreCase(parts[0].trim())) {
            return false;
        }
        for (int i = 1; i < parts.length; i++) {
            String[] parameter = parts[i].trim().split("=", 2);
            if (parameter.length == 2 && "charset".equalsIgnoreCase(parameter[0].trim())
                    && !"UTF-8".equalsIgnoreCase(parameter[1].trim())) {
                return false;
            }
        }
        return true;
    }

    private void sendMethodNotAllowed(HttpExchange exchange, String allowedMethods) throws IOException {
        exchange.getResponseHeaders().set("Allow", allowedMethods);
        sendError(exchange, 405, "Метод не поддерживается");
    }

    private void sendError(HttpExchange exchange, int status, String message) throws IOException {
        sendJson(exchange, status, GSON.toJson(new ErrorResponse(message)));
    }
}
