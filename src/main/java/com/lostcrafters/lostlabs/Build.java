// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** What the website needs to post a build. How the post looks is up to the website. */
record Build(String name, String version, String minecraft, String changes, Path jar) {
  /** The words it sends, under the names that the website has for them. */
  Map<String, String> fields() {
    Map<String, String> fields = new LinkedHashMap<>();
    fields.put("name", name);
    fields.put("version", version);
    if (minecraft != null && !minecraft.isBlank()) fields.put("minecraft", minecraft);
    if (!changes.isEmpty()) fields.put("changelog", changes);
    return fields;
  }

  String describe() {
    StringBuilder text = new StringBuilder(name).append(' ').append(version);
    if (minecraft != null && !minecraft.isBlank()) text.append("\nMinecraft: ").append(minecraft);
    text.append("\nFile: ").append(jar.getFileName());
    return text.append("\n\n").append(changes.isEmpty() ? "(no changelog)" : changes).toString();
  }
}
