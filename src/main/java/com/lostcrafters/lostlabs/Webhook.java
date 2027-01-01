// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import groovy.json.JsonException;
import groovy.json.JsonSlurper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;
import org.gradle.api.logging.Logger;

/** A member's webhook. Whoever has its address can post as them, so nothing in here ever puts that address in a message or a log. */
final class Webhook {
  /** Discord's own addresses, and this computer's for the tests. */
  private static final Pattern ADDRESS = Pattern.compile(
      "(?:https://(?:(?:ptb|canary)\\.)?discord(?:app)?\\.com|http://127\\.0\\.0\\.1:\\d+)/api(?:/v\\d+)?/webhooks/\\d+/[A-Za-z0-9_-]+");

  private static final int TRIES = 5;
  private static final double LONGEST_WAIT = 60;
  private static final int TOO_LARGE = 413;
  private static final int TOO_MANY = 429;
  /** Discord's own numbers for a file, and a whole message, that is too large. */
  private static final int FILE_TOO_LARGE = 50045;
  private static final int MESSAGE_TOO_LARGE = 40005;

  private final URI address;

  private Webhook(URI address) {
    this.address = address;
  }

  static Webhook parse(String text) {
    String address = text.strip();
    if (!ADDRESS.matcher(address).matches()) {
      throw new GradleException("The webhook isn't a Discord webhook address. It looks like https://discord.com/api/webhooks/<number>/<letters>, without anything after it.");
    }
    return new Webhook(URI.create(address + "?wait=true"));
  }

  /** Posts it once, and gives a link to it, or null when Discord didn't say where it is. */
  String send(Post post, Logger logger) throws IOException {
    HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    HttpRequest request = request(post);
    for (int attempt = 1; ; attempt++) {
      HttpResponse<String> response = send(client, request);
      int status = response.statusCode();
      Map<?, ?> answer = json(response.body());
      if (status / 100 == 2) return link(client, answer);
      double wait = answer.get("retry_after") instanceof Number seconds ? seconds.doubleValue() : 1;
      if (status != TOO_MANY || attempt == TRIES || wait > LONGEST_WAIT) throw new GradleException(problem(status, answer, post));
      logger.lifecycle("Discord is busy, trying again in {} s.", (long) Math.ceil(wait));
      pause(wait);
    }
  }

  private HttpRequest request(Post post) throws IOException {
    HttpRequest.Builder request = HttpRequest.newBuilder(address).timeout(Duration.ofMinutes(5)).header("User-Agent", "lostlabs-gradle/" + version());
    if (post.file() == null) return request.header("Content-Type", "application/json").POST(BodyPublishers.ofString(post.json())).build();

    String boundary = "lostlabs-" + UUID.randomUUID();
    String before = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"payload_json\"\r\nContent-Type: application/json\r\n\r\n" + post.json()
        + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"files[0]\"; filename=\"" + post.fileName() + "\"\r\nContent-Type: application/java-archive\r\n\r\n";
    BodyPublisher body = BodyPublishers.concat(
        BodyPublishers.ofString(before),
        BodyPublishers.ofFile(post.file()),
        BodyPublishers.ofString("\r\n--" + boundary + "--\r\n", StandardCharsets.UTF_8));
    return request.header("Content-Type", "multipart/form-data; boundary=" + boundary).POST(body).build();
  }

  /** The answer to a post leaves out the server it is on, which the webhook itself knows. */
  private String link(HttpClient client, Map<?, ?> message) {
    try {
      HttpRequest request = HttpRequest.newBuilder(address).timeout(Duration.ofSeconds(20)).header("User-Agent", "lostlabs-gradle/" + version()).build();
      Object server = json(client.send(request, BodyHandlers.ofString()).body()).get("guild_id");
      Object channel = message.get("channel_id");
      Object id = message.get("id");
      return server == null || channel == null || id == null ? null : "https://discord.com/channels/" + server + "/" + channel + "/" + id;
    } catch (IOException e) {
      return null;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    }
  }

  private static HttpResponse<String> send(HttpClient client, HttpRequest request) {
    try {
      return client.send(request, BodyHandlers.ofString());
    } catch (IOException e) {
      // Without the cause, which could quote the address. A lost answer doesn't mean that nothing arrived, so this is never sent again by itself.
      throw new GradleException("Couldn't finish sending to Discord (" + e.getClass().getSimpleName() + "). Look in the channel before you try again, because the post may be there.");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new GradleException("Stopped while sending to Discord.");
    }
  }

  private static String problem(int status, Map<?, ?> answer, Post post) throws IOException {
    int code = answer.get("code") instanceof Number number ? number.intValue() : 0;
    if (status == TOO_LARGE || code == FILE_TOO_LARGE || code == MESSAGE_TOO_LARGE) {
      String size = post.file() == null ? "" : String.format(" (%.1f MiB)", Files.size(post.file()) / 1048576.0);
      return "The jar is too large for Discord" + size + ". Put it somewhere on the web and set lostLabs.downloadUrl to its link, then the post has the link in place of the file.";
    }
    if (status == 401 || status == 404) return "Discord doesn't know this webhook any more. Ask a Lost Labs operator for a new one.";
    Object message = answer.get("message");
    return "Discord didn't take the post: " + (message == null ? "it answered " + status : message + " (" + status + ")") + ".";
  }

  private static Map<?, ?> json(String body) {
    try {
      return body != null && !body.isBlank() && new JsonSlurper().parseText(body) instanceof Map<?, ?> map ? map : Map.of();
    } catch (JsonException e) {
      return Map.of();
    }
  }

  private static void pause(double seconds) {
    try {
      Thread.sleep((long) Math.ceil(seconds * 1000));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new GradleException("Stopped while waiting for Discord.");
    }
  }

  private static String version() {
    String version = Webhook.class.getPackage().getImplementationVersion();
    return version == null ? "0.0.0-dev" : version;
  }
}
