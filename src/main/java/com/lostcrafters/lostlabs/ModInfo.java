// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import groovy.json.JsonException;
import groovy.json.JsonSlurper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;

/** What a mod's jar says about itself. Each part is null when the jar doesn't say. */
record ModInfo(String name, String version, String minecraft) {
  private static final ModInfo UNKNOWN = new ModInfo(null, null, null);

  private static final Pattern TABLE = Pattern.compile("\\s*\\[{1,2}\\s*([^\\[\\]]+?)\\s*]{1,2}\\s*(?:#.*)?");
  private static final Pattern VALUE = Pattern.compile("\\s*([A-Za-z0-9_-]+)\\s*=\\s*(.*)");
  private static final Pattern RANGE = Pattern.compile("\\[\\s*([^,\\[\\]()\\s]+)\\s*,\\s*([^,\\[\\]()\\s]*)\\s*([])])");
  private static final Pattern EXACTLY = Pattern.compile("\\[\\s*([^,\\[\\]()\\s]+)\\s*]");

  private record Table(String name, Map<String, String> values) {}

  static ModInfo read(Path jar) throws IOException {
    try (JarFile file = new JarFile(jar.toFile())) {
      for (String toml : List.of("META-INF/neoforge.mods.toml", "META-INF/mods.toml")) {
        String text = text(file, toml);
        if (text != null) return fromToml(text, manifestVersion(file));
      }
      String fabric = text(file, "fabric.mod.json");
      return fabric == null ? UNKNOWN : fromFabric(fabric);
    }
  }

  static ModInfo fromToml(String toml, String manifestVersion) {
    String name = null;
    String version = null;
    String minecraft = null;
    boolean found = false;
    for (Table table : tables(toml)) {
      if (table.name.equals("mods") && !found) {
        found = true;
        name = table.values.getOrDefault("displayName", table.values.get("modId"));
        version = table.values.get("version");
      } else if (table.name.startsWith("dependencies") && "minecraft".equals(table.values.get("modId")) && minecraft == null) {
        minecraft = range(table.values.get("versionRange"));
      }
    }
    // ${file.jarVersion} is for the loader to fill in from the manifest.
    if (version == null || version.contains("${")) version = manifestVersion;
    return new ModInfo(name, version, minecraft);
  }

  private static ModInfo fromFabric(String json) {
    try {
      if (!(new JsonSlurper().parseText(json) instanceof Map<?, ?> mod)) return UNKNOWN;
      Object minecraft = mod.get("depends") instanceof Map<?, ?> depends ? depends.get("minecraft") : null;
      if (minecraft instanceof List<?> several) minecraft = String.join(" or ", several.stream().map(String::valueOf).toList());
      Object name = mod.get("name") == null ? mod.get("id") : mod.get("name");
      return new ModInfo(string(name), string(mod.get("version")), string(minecraft));
    } catch (JsonException e) {
      return UNKNOWN;
    }
  }

  /** {@code [26.3,26.4)} as somebody would say it, and anything less common as it is. */
  static String range(String range) {
    if (range == null) return null;
    Matcher exactly = EXACTLY.matcher(range.strip());
    if (exactly.matches()) return exactly.group(1);
    Matcher two = RANGE.matcher(range.strip());
    if (!two.matches()) return range.strip();
    if (two.group(2).isEmpty()) return two.group(1) + " or newer";
    return two.group(3).equals("]") ? two.group(1) + " to " + two.group(2) : two.group(1) + " (below " + two.group(2) + ")";
  }

  /** As much of TOML as a mods.toml needs: its tables in order, each with its simple values. */
  private static List<Table> tables(String toml) {
    List<Table> tables = new ArrayList<>();
    Table now = new Table("", new HashMap<>());
    String closing = null;
    for (String line : toml.lines().toList()) {
      if (closing != null) {
        if (line.contains(closing)) closing = null;
        continue;
      }
      Matcher table = TABLE.matcher(line);
      Matcher value = VALUE.matcher(line);
      if (table.matches()) {
        now = new Table(table.group(1), new HashMap<>());
        tables.add(now);
      } else if (value.matches()) {
        String text = value.group(2);
        String quotes = text.startsWith("'''") ? "'''" : text.startsWith("\"\"\"") ? "\"\"\"" : null;
        if (quotes == null) now.values.put(value.group(1), unquoted(text));
        else if (!text.substring(3).contains(quotes)) closing = quotes;
      }
    }
    return tables;
  }

  private static String unquoted(String value) {
    if (!value.isEmpty() && (value.charAt(0) == '"' || value.charAt(0) == '\'')) {
      int end = value.indexOf(value.charAt(0), 1);
      return end < 0 ? value.substring(1) : value.substring(1, end);
    }
    int comment = value.indexOf('#');
    return (comment < 0 ? value : value.substring(0, comment)).strip();
  }

  private static String string(Object value) {
    return value == null ? null : value.toString();
  }

  private static String manifestVersion(JarFile file) throws IOException {
    Manifest manifest = file.getManifest();
    return manifest == null ? null : manifest.getMainAttributes().getValue(Attributes.Name.IMPLEMENTATION_VERSION);
  }

  private static String text(JarFile file, String path) throws IOException {
    ZipEntry entry = file.getEntry(path);
    if (entry == null) return null;
    try (InputStream in = file.getInputStream(entry)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
