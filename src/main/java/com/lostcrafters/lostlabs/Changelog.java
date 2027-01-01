// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds what a changelog says about one version. */
final class Changelog {
  private static final Pattern HEADING = Pattern.compile("(#{1,6})\\s+(.*)");
  private static final Pattern VERSION = Pattern.compile("\\d+\\.\\d+");
  private static final Pattern UNRELEASED = Pattern.compile("\\[?unreleased\\b.*", Pattern.CASE_INSENSITIVE);

  private Changelog() {}

  /**
   * The part under the version's heading, or else the one under "Unreleased". A file whose headings name no version at all is about this one, so all of it
   * counts. Empty when the file is about other versions.
   */
  static String about(String version, String text) {
    List<String> lines = text.lines().toList();
    String shorter = version.split("\\+", 2)[0];
    for (String wanted : List.of(version, shorter)) {
      String part = under(lines, heading -> names(heading, wanted));
      if (part != null) return part;
    }
    String unreleased = under(lines, heading -> UNRELEASED.matcher(heading).matches());
    if (unreleased != null) return unreleased;
    return under(lines, heading -> VERSION.matcher(heading).find()) == null ? text.strip() : "";
  }

  /** Whether a heading names exactly that version, so that 1.2 isn't found in 1.2.1 or 11.2. */
  private static boolean names(String heading, String version) {
    return Pattern.compile("(?<![0-9A-Za-z.+-])v?" + Pattern.quote(version) + "(?![0-9A-Za-z+-]|\\.[0-9A-Za-z])").matcher(heading).find();
  }

  private static String under(List<String> lines, Predicate<String> wanted) {
    StringBuilder part = null;
    int level = 0;
    boolean code = false;
    for (String line : lines) {
      if (line.strip().startsWith("```")) code = !code;
      Matcher heading = HEADING.matcher(line);
      if (!code && heading.matches()) {
        if (part != null && heading.group(1).length() <= level) break;
        if (part == null && wanted.test(heading.group(2).strip())) {
          part = new StringBuilder();
          level = heading.group(1).length();
          continue;
        }
      }
      if (part != null) part.append(line).append('\n');
    }
    return part == null ? null : part.toString().strip();
  }
}
