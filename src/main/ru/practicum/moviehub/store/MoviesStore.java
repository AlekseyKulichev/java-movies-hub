package ru.practicum.moviehub.store;

import ru.practicum.moviehub.model.Movie;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

public class MoviesStore {
    private final Map<Integer, Movie> movies = new LinkedHashMap<>();
    private final AtomicInteger nextId = new AtomicInteger(1);

    public synchronized List<Movie> findAll() {
        return new ArrayList<>(movies.values());
    }

    public synchronized List<Movie> findByYear(int year) {
        return movies.values().stream()
                .filter(movie -> movie.getYear() == year)
                .toList();
    }

    public synchronized Movie add(String title, int year) {
        Movie movie = new Movie(nextId.getAndIncrement(), title, year);
        movies.put(movie.getId(), movie);
        return movie;
    }

    public synchronized Optional<Movie> findById(int id) {
        return Optional.ofNullable(movies.get(id));
    }

    public synchronized boolean delete(int id) {
        return movies.remove(id) != null;
    }

    public synchronized void clear() {
        movies.clear();
        nextId.set(1);
    }
}