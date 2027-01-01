// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import groovy.json.JsonSlurper;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Takes posts the way Discord's webhooks do, on this computer only. */
final class FakeDiscord implements AutoCloseable {
  static final String TOKEN = "s3cret-Token_of-the-webhook";

  /** One post that came in. The file is null for one without. */
  record Received(String path, Map<?, ?> message, String fileName, byte[] file) {}

  private record Answer(int status, String body) {}

  private final HttpServer server;
  private final Deque<Answer> answers = new ArrayDeque<>();
  final List<Received> received = Collections.synchronizedList(new ArrayList<>());

  FakeDiscord() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
    server.createContext("/", this::handle);
    server.start();
  }

  String webhook(int number) {
    return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/webhooks/" + number + "/" + TOKEN;
  }

  /** What it says to the next post, in place of a yes. */
  void answer(int status, String body) {
    answers.add(new Answer(status, body));
  }

  private void handle(HttpExchange exchange) throws IOException {
    byte[] body = exchange.getRequestBody().readAllBytes();
    Answer answer = new Answer(200, "{\"guild_id\":\"1\"}");
    if (exchange.getRequestMethod().equals("POST")) {
      received.add(read(exchange, body));
      answer = answers.isEmpty() ? new Answer(200, "{\"id\":\"3\",\"channel_id\":\"2\"}") : answers.poll();
    }
    byte[] text = answer.body.getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(answer.status, text.length == 0 ? -1 : text.length);
    exchange.getResponseBody().write(text);
    exchange.close();
  }

  private static Received read(HttpExchange exchange, byte[] body) {
    String path = exchange.getRequestURI().toString();
    String type = exchange.getRequestHeaders().getFirst("Content-Type");
    // One byte is one character in Latin-1, so a file in there survives.
    String text = new String(body, StandardCharsets.ISO_8859_1);
    if (!type.startsWith("multipart/form-data; boundary=")) return new Received(path, json(text), null, null);
    String boundary = "--" + type.substring(type.indexOf('=') + 1);
    String[] parts = text.split(Pattern.quote(boundary), -1);
    if (parts.length != 4 || !parts[3].equals("--\r\n")) throw new IllegalStateException("Not a form with two parts");
    Matcher name = Pattern.compile("name=\"files\\[0]\"; filename=\"([^\"]+)\"").matcher(parts[2]);
    if (!name.find()) throw new IllegalStateException("No file in the form");
    return new Received(path, json(content(parts[1])), name.group(1), content(parts[2]).getBytes(StandardCharsets.ISO_8859_1));
  }

  private static String content(String part) {
    return part.substring(part.indexOf("\r\n\r\n") + 4, part.length() - 2);
  }

  private static Map<?, ?> json(String latin) {
    return (Map<?, ?>) new JsonSlurper().parseText(new String(latin.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8));
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
