package com.tyrianplugins.tyracombat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/** Writes the log file and talks to Discord on its own thread, so the server never waits for either. */
final class Background {

    private final Logger log;
    private final Path file;
    private final ExecutorService thread = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().name("TyraCombat").daemon().factory());
    private HttpClient client;

    Background(Logger log, Path file) {
        this.log = log;
        this.file = file;
    }

    void write(String line) {
        this.thread.execute(() -> {
            try {
                Files.writeString(this.file, line + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                this.log.warning("Couldn't write " + this.file.getFileName() + ": " + e.getMessage());
            }
        });
    }

    void discord(String webhook, String text) {
        this.thread.execute(() -> {
            try {
                if (this.client == null) {
                    this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
                }
                HttpRequest request = HttpRequest.newBuilder(URI.create(webhook)).timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json(text))).build();
                int status = this.client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                if (status >= 300) {
                    this.log.warning("Discord refused the combat log message (code " + status + "). Check logout.discord-webhook in config.yml.");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                // Without the address: whoever has it can post to the channel
                this.log.warning("Couldn't reach Discord: " + e.getClass().getSimpleName());
            }
        });
    }

    /** Never pings anyone, whatever a player is called. */
    static String json(String text) {
        JsonObject mentions = new JsonObject();
        mentions.add("parse", new JsonArray());
        JsonObject message = new JsonObject();
        message.addProperty("content", text);
        message.add("allowed_mentions", mentions);
        return message.toString();
    }

    void close() {
        this.thread.shutdown();
        try {
            this.thread.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
