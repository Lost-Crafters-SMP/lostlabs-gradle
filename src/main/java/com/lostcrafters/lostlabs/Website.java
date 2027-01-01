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
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;

/** The Lost Crafters website, which posts the builds. Whoever has the token can post as its member, so nothing in here ever puts it in a message or a log. */
final class Website {
  static final String ADDRESS = "https://lostcrafterssmp.com";

  /** A token goes over https only, or to this computer for the tests. */
  private static final Pattern SAFE = Pattern.compile("https://[A-Za-z0-9.-]+(?::\\d+)?|http://127\\.0\\.0\\.1:\\d+");
  /** The signs in a token, none of which can end a header. */
  private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9|_.-]+");

  /** The most that the website takes, in MiB. It hangs up on a larger upload, which would look like a lost connection. */
  private static final int LARGEST_JAR = 30;

  /** What became of a build: where its post is, and whether that was there already. */
  record Posted(String link, boolean already) {}

  private final String address;
  private final String token;

  private Website(String address, String token) {
    this.address = address;
    this.token = token;
  }

  static Website at(String address, String token) {
    String site = address.strip().replaceAll("/+$", "");
    if (!SAFE.matcher(site).matches()) throw new GradleException("The website's address has to look like " + ADDRESS + ", with https and nothing after it.");
    if (!TOKEN.matcher(token.strip()).matches()) throw new GradleException("The token isn't one from the website. Copy it again, or make a new one at " + site + "/app/api-tokens");
    return new Website(site, token.strip());
  }

  /** Sends it once. */
  Posted post(Build build) throws IOException {
    double size = Files.size(build.jar()) / 1048576.0;
    if (size > LARGEST_JAR) throw new GradleException(String.format(Locale.ROOT, "The jar is too large: it has %.1f MiB, and the website takes %d at most.", size, LARGEST_JAR));
    HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    HttpResponse<String> response;
    try {
      response = client.send(request(build), BodyHandlers.ofString());
    } catch (IOException e) {
      // Without the cause, which could quote what was sent. A lost answer doesn't mean that nothing arrived.
      throw new GradleException("Couldn't finish sending to " + address + " (" + e.getClass().getSimpleName() + "). Look in the mods channel before you try again, because the post may be there.");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new GradleException("Stopped while sending to " + address + ".");
    }
    Map<?, ?> answer = json(response.body());
    if (response.statusCode() == 200 && answer.get("data") instanceof Map<?, ?> data && data.get("url") instanceof String link) {
      return new Posted(link, Boolean.TRUE.equals(data.get("already_posted")));
    }
    throw new GradleException(problem(response, answer));
  }

  private HttpRequest request(Build build) throws IOException {
    String boundary = "lostlabs-" + UUID.randomUUID();
    StringBuilder before = new StringBuilder();
    build.fields().forEach((name, value) -> before
        .append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n").append(value).append("\r\n"));
    // What a browser does with a quote in a file's name.
    String file = build.jar().getFileName().toString().replace("\"", "%22");
    before.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"jar\"; filename=\"").append(file)
        .append("\"\r\nContent-Type: application/java-archive\r\n\r\n");
    BodyPublisher body = BodyPublishers.concat(
        BodyPublishers.ofString(before.toString()),
        BodyPublishers.ofFile(build.jar()),
        BodyPublishers.ofString("\r\n--" + boundary + "--\r\n"));
    return HttpRequest.newBuilder(URI.create(address + "/api/v1/me/mod-builds"))
        .timeout(Duration.ofMinutes(5))
        .header("User-Agent", "lostlabs-gradle/" + version())
        .header("Accept", "application/json")
        .header("Authorization", "Bearer " + token)
        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
        .POST(body)
        .build();
  }

  private String problem(HttpResponse<String> response, Map<?, ?> answer) {
    int status = response.statusCode();
    String tokens = address + "/app/api-tokens";
    return switch (status) {
      case 401 -> "The website doesn't know this token. It may have expired or been deleted. Make a new one at " + tokens;
      case 403 -> "This token may not post builds. Make one with \"Post mod builds\" ticked at " + tokens;
      case 404 -> address + " doesn't take builds from this plugin.";
      case 429 -> "That's too many builds for now. Try again in " + minutes(response) + ".";
      default -> {
        List<String> reasons = new ArrayList<>();
        // The fields that are wrong say more than the message over them.
        if (answer.get("errors") instanceof Map<?, ?> fields) {
          for (Object messages : fields.values()) if (messages instanceof List<?> list) list.forEach(message -> reasons.add(String.valueOf(message)));
        }
        if (reasons.isEmpty() && answer.get("message") instanceof String message && !message.isBlank()) reasons.add(message);
        // A server in front of the website refuses a large upload without a reason.
        if (reasons.isEmpty() && status == 413) reasons.add("The jar is too large.");
        yield reasons.isEmpty() ? "The website didn't take the build: it answered " + status + "." : "The website didn't take the build. " + String.join(" ", reasons);
      }
    };
  }

  private static String minutes(HttpResponse<String> response) {
    long seconds = response.headers().firstValue("Retry-After").filter(text -> text.matches("\\d{1,6}")).map(Long::parseLong).orElse(60L);
    long minutes = Math.max(1, (seconds + 59) / 60);
    return minutes == 1 ? "a minute" : minutes + " minutes";
  }

  private static Map<?, ?> json(String body) {
    try {
      return body != null && !body.isBlank() && new JsonSlurper().parseText(body) instanceof Map<?, ?> map ? map : Map.of();
    } catch (JsonException e) {
      return Map.of();
    }
  }

  private static String version() {
    String version = Website.class.getPackage().getImplementationVersion();
    return version == null ? "0.0.0-dev" : version;
  }
}
