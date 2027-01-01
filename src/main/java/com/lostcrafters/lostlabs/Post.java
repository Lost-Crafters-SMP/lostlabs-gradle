// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import groovy.json.JsonOutput;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.gradle.api.GradleException;

/**
 * One message in the mods channel. The website's "Add to dev pack" command reads the attached files and the text of a message, but not its embed. So the jar
 * is a file or a link in the text, and the changelog is in the embed, where a link to another mod doesn't add that mod to the pack too.
 *
 * @param file the jar to attach, or null when there is a link to it
 */
record Post(String title, Kind kind, String minecraft, String changes, String link, Path file, String fileName) {
  /** Discord takes 4096 characters there. */
  private static final int MOST_CHANGES = 4000;
  private static final int MOST_TITLE = 256;
  private static final int MOST_FIELD = 1024;

  /** What the website and the pack take as a jar's name. */
  private static final Pattern JAR_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+-]{0,200}\\.jar");

  /** How finished a build is, going by its version. */
  enum Kind {
    ALPHA("Alpha", 0xF1C40F),
    BETA("Beta", 0xE67E22),
    STABLE("Stable", 0x2ECC71);

    private static final Pattern EARLY = word("alpha");
    private static final Pattern TEST = word("beta|rc|pre|snapshot|nightly|dev");

    private final String label;
    private final int colour;

    Kind(String label, int colour) {
      this.label = label;
      this.colour = colour;
    }

    private static Pattern word(String words) {
      return Pattern.compile("(?<![a-z])(?:" + words + ")(?![a-z])", Pattern.CASE_INSENSITIVE);
    }

    static Kind of(String version) {
      if (EARLY.matcher(version).find()) return ALPHA;
      return TEST.matcher(version).find() ? BETA : STABLE;
    }
  }

  static Post of(String name, String version, String minecraft, String changes, Path jar, String link) {
    String fileName = fileName(jar.getFileName().toString());
    if (link != null) checkLink(link);
    return new Post(cut(name + " " + version, MOST_TITLE), Kind.of(version), minecraft == null ? null : cut(minecraft, MOST_FIELD), shorten(changes), link, link == null ? jar : null, fileName);
  }

  /** Discord drops a plus sign from a file's name, which makes 1.0+26.3 read 1.026.3, so it becomes a dash before that. */
  static String fileName(String name) {
    String clean = name.replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("^[^A-Za-z0-9]+", "");
    if (!JAR_NAME.matcher(clean).matches()) throw new GradleException("Lost Labs can't take a file named '" + name + "'. It has to be a .jar with a shorter or simpler name.");
    return clean;
  }

  private static void checkLink(String link) {
    String path = null;
    try {
      URI uri = URI.create(link);
      if ("https".equals(uri.getScheme()) && uri.getHost() != null && uri.getPath() != null) path = uri.getPath();
    } catch (IllegalArgumentException e) {
      // Falls through to the message below.
    }
    if (path == null || !JAR_NAME.matcher(path.substring(path.lastIndexOf('/') + 1)).matches()) {
      throw new GradleException("lostLabs.downloadUrl has to be an https link that ends in the jar's file name, like https://example.com/my-mod-1.0.jar");
    }
  }

  private static String cut(String text, int most) {
    return text.length() <= most ? text : text.substring(0, most);
  }

  static String shorten(String changes) {
    if (changes.length() <= MOST_CHANGES) return changes;
    int end = changes.lastIndexOf('\n', MOST_CHANGES);
    String start = changes.substring(0, end > 0 ? end : MOST_CHANGES).stripTrailing();
    boolean inCode = start.lines().filter(line -> line.strip().startsWith("```")).count() % 2 == 1;
    return start + (inCode ? "\n```" : "") + "\n\nand more";
  }

  String json() {
    Map<String, Object> embed = new LinkedHashMap<>();
    embed.put("title", title);
    if (!changes.isEmpty()) embed.put("description", changes);
    embed.put("color", kind.colour);
    List<Map<String, Object>> fields = new ArrayList<>();
    fields.add(field("Release type", kind.label));
    if (minecraft != null && !minecraft.isBlank()) fields.add(field("Minecraft", minecraft));
    embed.put("fields", fields);

    Map<String, Object> message = new LinkedHashMap<>();
    if (link != null) message.put("content", "<" + link + ">");
    message.put("embeds", List.of(embed));
    // Nothing in a changelog may ping anybody.
    message.put("allowed_mentions", Map.of("parse", List.of()));
    if (file != null) message.put("attachments", List.of(Map.of("id", 0, "filename", fileName)));
    return JsonOutput.toJson(message);
  }

  private static Map<String, Object> field(String name, String value) {
    return Map.of("name", name, "value", value, "inline", true);
  }

  String describe() {
    StringBuilder text = new StringBuilder(title).append("\nRelease type: ").append(kind.label);
    if (minecraft != null && !minecraft.isBlank()) text.append("\nMinecraft: ").append(minecraft);
    text.append(link == null ? "\nFile: " + fileName : "\nLink: " + link);
    return text.append("\n\n").append(changes.isEmpty() ? "(no changelog)" : changes).toString();
  }
}
