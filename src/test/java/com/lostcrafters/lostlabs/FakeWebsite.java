// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Takes builds the way the website does, on this computer only. */
final class FakeWebsite implements AutoCloseable {
  static final String TOKEN = "12|s3cretTokenOfAMember";
  static final String LINK = "https://discord.com/channels/1/2/3";

  /** One build that came in. */
  record Received(String request, String authorization, Map<String, String> fields, String fileName, byte[] file) {}

  private record Answer(int status, String body, String retryAfter) {}

  private static final Pattern NAME = Pattern.compile("name=\"([^\"]+)\"(?:; filename=\"([^\"]+)\")?");

  private final HttpServer server;
  private final Deque<Answer> answers = new ArrayDeque<>();
  final List<Received> received = Collections.synchronizedList(new ArrayList<>());

  FakeWebsite() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
    server.createContext("/", this::handle);
    server.start();
  }

  String address() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  /** What it says to the next build, in place of a yes. */
  void answer(int status, String body) {
    answers.add(new Answer(status, body, null));
  }

  void busy(int seconds) {
    answers.add(new Answer(429, "{\"message\":\"Too Many Attempts.\",\"code\":\"too_many_requests\"}", String.valueOf(seconds)));
  }

  static String posted(boolean already) {
    return "{\"data\":{\"url\":\"" + LINK + "\",\"file_name\":\"some-mod.jar\",\"already_posted\":" + already + "}}";
  }

  private void handle(HttpExchange exchange) throws IOException {
    received.add(read(exchange, exchange.getRequestBody().readAllBytes()));
    Answer answer = answers.isEmpty() ? new Answer(200, posted(false), null) : answers.poll();
    byte[] text = answer.body.getBytes(StandardCharsets.UTF_8);
    if (answer.retryAfter != null) exchange.getResponseHeaders().set("Retry-After", answer.retryAfter);
    exchange.sendResponseHeaders(answer.status, text.length == 0 ? -1 : text.length);
    exchange.getResponseBody().write(text);
    exchange.close();
  }

  private static Received read(HttpExchange exchange, byte[] body) {
    String type = exchange.getRequestHeaders().getFirst("Content-Type");
    if (!type.startsWith("multipart/form-data; boundary=")) throw new IllegalStateException("Not a form");
    // One byte is one character in Latin-1, so a file in there survives.
    String[] parts = new String(body, StandardCharsets.ISO_8859_1).split(Pattern.quote("--" + type.substring(type.indexOf('=') + 1)), -1);
    if (!parts[parts.length - 1].equals("--\r\n")) throw new IllegalStateException("The form doesn't end");
    Map<String, String> fields = new HashMap<>();
    String fileName = null;
    byte[] file = null;
    for (int i = 1; i < parts.length - 1; i++) {
      Matcher name = NAME.matcher(parts[i]);
      if (!name.find()) throw new IllegalStateException("A part without a name");
      byte[] content = parts[i].substring(parts[i].indexOf("\r\n\r\n") + 4, parts[i].length() - 2).getBytes(StandardCharsets.ISO_8859_1);
      if (name.group(1).equals("jar")) {
        fileName = name.group(2);
        file = content;
      } else {
        fields.put(name.group(1), new String(content, StandardCharsets.UTF_8));
      }
    }
    return new Received(exchange.getRequestMethod() + " " + exchange.getRequestURI(), exchange.getRequestHeaders().getFirst("Authorization"), fields, fileName, file);
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
