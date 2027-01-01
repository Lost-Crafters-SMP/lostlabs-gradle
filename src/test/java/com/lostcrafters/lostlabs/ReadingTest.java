// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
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
  void namesTheKindOfBuild() {
    assertEquals(Post.Kind.BETA, Post.Kind.of("26.12.0-rc.6"));
    assertEquals(Post.Kind.BETA, Post.Kind.of("1.0-SNAPSHOT"));
    assertEquals(Post.Kind.ALPHA, Post.Kind.of("0.1-alpha2"));
    assertEquals(Post.Kind.STABLE, Post.Kind.of("26.3-neoforge-1.0"));
  }

  @Test
  void cleansAFileName() {
    assertEquals("mod-1.0-26.3.jar", Post.fileName("mod-1.0+26.3.jar"));
    assertEquals("My-Mod-1.0.jar", Post.fileName("My Mod (1.0.jar"));
    assertThrows(GradleException.class, () -> Post.fileName("mod.zip"));
  }

  @Test
  void shortensALongChangelogAtALine() {
    String shorter = Post.shorten("```\n" + "one more line of it\n".repeat(400));
    assertTrue(shorter.length() < 4096 && shorter.endsWith("one more line of it\n```\n\nand more"), shorter.substring(shorter.length() - 60));
  }

  @Test
  void onlyTakesDiscordsAddresses() {
    Webhook.parse(" https://discord.com/api/webhooks/123/abc_DEF-1\n");
    Webhook.parse("https://canary.discord.com/api/v10/webhooks/123/abc");
    for (String wrong : new String[] {"http://discord.com/api/webhooks/1/a", "https://discord.com.example.com/api/webhooks/1/a", "https://discord.com/api/webhooks/1/a/slack", "https://example.com/?https://discord.com/api/webhooks/1/a"}) {
      assertThrows(GradleException.class, () -> Webhook.parse(wrong), wrong);
    }
  }
}
