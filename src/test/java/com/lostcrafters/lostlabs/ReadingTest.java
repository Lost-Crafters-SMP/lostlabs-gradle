// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.gradle.api.GradleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What is read from jars, changelogs and names, without a build. */
final class ReadingTest {
  @TempDir
  Path folder;

  private ModInfo jar(String file, String text) throws IOException {
    Path jar = folder.resolve("mod.jar");
    try (OutputStream out = Files.newOutputStream(jar); JarOutputStream zip = new JarOutputStream(out)) {
      zip.putNextEntry(new JarEntry(file));
      zip.write(text.getBytes(StandardCharsets.UTF_8));
    }
    return ModInfo.read(jar);
  }

  @Test
  void readsAModsToml() {
    ModInfo mod = ModInfo.fromToml("""
        modLoader = "javafml" # the loader
        license = 'All rights reserved'
        [[mods]] # ours
        modId = "first"
        version = "1.2.3" # hash # again
        displayName = "First's #1"
        description = '''
        version = "9.9.9"
        [[mods]]
        '''
        [[mods]]
        modId = "second"
        version = "4"
        [[dependencies.first]]
        modId = "neoforge"
        versionRange = "[26,)"
        [[dependencies."first"]]
        modId = "minecraft"
        versionRange = "[26.3, 26.4)"
        """, null);
    assertEquals(new ModInfo("First's #1", "1.2.3", "26.3 (below 26.4)"), mod);
  }

  @Test
  void readsAFabricMod() throws IOException {
    String json = "{\"id\":\"some\",\"name\":\"Some\",\"version\":\"1.0\",\"depends\":{\"minecraft\":[\"1.21\",\"1.21.1\"]}}";
    assertEquals(new ModInfo("Some", "1.0", "1.21 or 1.21.1"), jar("fabric.mod.json", json));
    assertEquals(new ModInfo(null, null, null), jar("fabric.mod.json", "not json"));
    assertEquals(new ModInfo(null, null, null), jar("plugin.yml", "name: Something"));
  }

  @Test
  void saysAVersionRange() {
    assertEquals("26.3", ModInfo.range("[26.3]"));
    assertEquals("26.3 or newer", ModInfo.range("[26.3,)"));
    assertEquals("1.21 to 1.21.1", ModInfo.range("[1.21,1.21.1]"));
    assertEquals("(,26.3]", ModInfo.range("(,26.3]"));
  }

  @Test
  void findsTheVersionInAChangelog() {
    String text = """
        # Changelog
        ## [Unreleased]
        - Soon
        ## [1.2.1] - 2027-01-01
        - Point one
        ### Fixed
        - A crash
        ```
        ## 1.2
        ```
        ## v1.2
        - Two
        """;
    assertEquals("- Two", Changelog.about("1.2", text));
    assertEquals("- Two", Changelog.about("1.2+26.3", text));
    assertEquals("- Point one\n### Fixed\n- A crash\n```\n## 1.2\n```", Changelog.about("1.2.1", text));
    assertEquals("- Soon", Changelog.about("1.3", text));
    assertEquals("", Changelog.about("2.1", "## 1.2.1\n- Old"));
    assertEquals("", Changelog.about("1.2.1", "## 1.2.1-rc.1\n- Old"));
    assertEquals("## New\n- All of it", Changelog.about("1.0", "## New\n- All of it\n"));
  }

  @Test
  void onlySendsATokenWhereNobodyCanReadIt() {
    Website.at("https://lostcrafterssmp.com", " 12|abcDEF\n");
    Website.at("https://dev.lostcrafterssmp.com/", "12|abcDEF");
    for (String wrong : new String[] {"http://lostcrafterssmp.com", "http://127.0.0.1.example.com:80", "https://user@example.com", "https://example.com/path", "lostcrafterssmp.com", ""}) {
      assertThrows(GradleException.class, () -> Website.at(wrong, "12|abcDEF"), wrong);
    }
    for (String wrong : new String[] {"12|abc DEF", "12|abc\r\nHost: example.com", ""}) {
      assertThrows(GradleException.class, () -> Website.at("https://lostcrafterssmp.com", wrong), wrong);
    }
  }

  @Test
  void doesNotSendAJarThatIsTooLarge() throws IOException {
    Path jar = folder.resolve("large.jar");
    try (RandomAccessFile file = new RandomAccessFile(jar.toFile(), "rw")) {
      file.setLength(31 * 1048576 + 1);
    }
    // Nothing listens on port 1, so an attempt to send would fail with another message.
    GradleException problem = assertThrows(GradleException.class, () -> Website.at("http://127.0.0.1:1", "12|abcDEF").post(new Build("Some", "1.0", null, "", jar)));
    assertEquals("The jar is too large: it has 31.0 MiB, and the website takes 30 at most.", problem.getMessage());
  }
}
