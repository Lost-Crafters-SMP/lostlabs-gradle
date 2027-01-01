// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Real builds that post to a stand-in for Discord. */
final class PublishTest {
  @TempDir
  Path project;

  private FakeDiscord discord;

  @BeforeEach
  void start() throws IOException {
    discord = new FakeDiscord();
    write("settings.gradle", "rootProject.name = 'some-mod'");
    build("");
    write("src/main/resources/META-INF/neoforge.mods.toml", """
        modLoader="javafml"
        [[mods]]
        modId="some_mod"
        version="${file.jarVersion}"
        displayName="Some Mod"
        [[dependencies.some_mod]]
        modId="minecraft"
        versionRange="[26.3]"
        """);
    write("CHANGELOG.md", """
        # Changelog
        ## 2.0.0-rc.1
        - Fixed a crash, see https://modrinth.com/mod/other
        ## 1.0.0
        - The first one
        """);
  }

  @AfterEach
  void stop() {
    discord.close();
  }

  private void write(String file, String text) throws IOException {
    Path path = project.resolve(file);
    Files.createDirectories(path.getParent());
    Files.writeString(path, text);
  }

  private void build(String more) throws IOException {
    write("build.gradle", """
        plugins {
          id 'java'
          id 'com.lostcrafters.lostlabs'
        }
        version = '2.0.0-rc.1+26.3'
        jar.manifest.attributes('Implementation-Version': '2.0.0-rc.1')
        """ + more);
  }

  private GradleRunner gradle(String webhook, String... arguments) {
    Map<String, String> environment = new HashMap<>(System.getenv());
    environment.remove(LostLabsPlugin.WEBHOOK);
    if (webhook != null) environment.put(LostLabsPlugin.WEBHOOK, webhook);
    List<String> all = new ArrayList<>(List.of("publishToLostLabs", "--stacktrace"));
    all.addAll(List.of(arguments));
    return GradleRunner.create().withProjectDir(project.toFile()).withPluginClasspath().withEnvironment(environment).withArguments(all);
  }

  private static Map<?, ?> embed(FakeDiscord.Received post) {
    return (Map<?, ?>) ((List<?>) post.message().get("embeds")).get(0);
  }

  private static void keepsTheSecret(BuildResult result) {
    assertFalse(result.getOutput().contains(FakeDiscord.TOKEN), "the webhook is in the output");
  }

  @ParameterizedTest
  @ValueSource(strings = {"8.10", "9.8.0", "9.9.3"})
  void postsTheJarWithWhatChanged(String version) throws IOException {
    BuildResult first = gradle(discord.webhook(1), "--configuration-cache").withGradleVersion(version).build();
    BuildResult second = gradle(discord.webhook(2), "--configuration-cache").withGradleVersion(version).build();

    assertEquals(2, discord.received.size());
    FakeDiscord.Received post = discord.received.get(0);
    assertEquals("/api/webhooks/1/" + FakeDiscord.TOKEN + "?wait=true", post.path());
    assertEquals("some-mod-2.0.0-rc.1-26.3.jar", post.fileName());
    assertArrayEquals(Files.readAllBytes(project.resolve("build/libs/some-mod-2.0.0-rc.1+26.3.jar")), post.file());
    assertEquals("Some Mod 2.0.0-rc.1", embed(post).get("title"));
    assertEquals("- Fixed a crash, see https://modrinth.com/mod/other", embed(post).get("description"));
    assertEquals(List.of(Map.of("name", "Release type", "value", "Beta", "inline", true), Map.of("name", "Minecraft", "value", "26.3", "inline", true)), embed(post).get("fields"));
    assertEquals(Map.of("parse", List.of()), post.message().get("allowed_mentions"));
    assertNull(post.message().get("content"), "the website would read mods out of the text");
    assertTrue(first.getOutput().contains("Posted Some Mod 2.0.0-rc.1 to Lost Labs: https://discord.com/channels/1/2/3"), first.getOutput());

    // A build kept from an earlier run has to take the webhook that is set now.
    assertTrue(second.getOutput().contains("Reusing configuration cache"), second.getOutput());
    assertTrue(discord.received.get(1).path().startsWith("/api/webhooks/2/"));
    keepsTheSecret(first);
    keepsTheSecret(second);
  }

  @Test
  void previewSendsNothing() {
    String output = gradle(null, "--preview", "--changelog=Only a **test**", "--quiet").build().getOutput();
    assertTrue(output.contains("Nothing was sent") && output.contains("Some Mod 2.0.0-rc.1") && output.contains("Only a **test**"), output);
    assertTrue(output.contains("File: some-mod-2.0.0-rc.1-26.3.jar"), output);
    assertEquals(0, discord.received.size());
  }

  @Test
  void saysWhatIsMissing() throws IOException {
    assertTrue(gradle(null).buildAndFail().getOutput().contains("LOST_LABS_WEBHOOK isn't set"));
    assertTrue(gradle(" ").buildAndFail().getOutput().contains("LOST_LABS_WEBHOOK isn't set"));
    BuildResult wrong = gradle("https://example.com/api/webhooks/1/" + FakeDiscord.TOKEN).buildAndFail();
    assertTrue(wrong.getOutput().contains("isn't a Discord webhook address"));
    keepsTheSecret(wrong);

    write("build.gradle", "plugins { id 'com.lostcrafters.lostlabs' }");
    assertTrue(gradle(discord.webhook(1)).buildAndFail().getOutput().contains("Project ':' doesn't build a jar"));
    assertEquals(0, discord.received.size());
  }

  @Test
  void waitsWhenDiscordIsBusy() {
    discord.answer(429, "{\"message\":\"You are being rate limited.\",\"retry_after\":0.2,\"global\":false}");
    assertTrue(gradle(discord.webhook(1)).build().getOutput().contains("Posted Some Mod"));
    assertEquals(2, discord.received.size());
  }

  @Test
  void doesNotTryAnythingElseTwice() {
    discord.answer(500, "");
    discord.answer(404, "{\"message\":\"Unknown Webhook\",\"code\":10015}");
    discord.answer(400, "{\"message\":\"Invalid Form Body\",\"code\":50035}");
    BuildResult broken = gradle(discord.webhook(1)).buildAndFail();
    assertTrue(broken.getOutput().contains("it answered 500"), broken.getOutput());
    assertTrue(gradle(discord.webhook(1)).buildAndFail().getOutput().contains("Ask a Lost Labs operator for a new one"));
    assertTrue(gradle(discord.webhook(1)).buildAndFail().getOutput().contains("Invalid Form Body (400)"));
    assertEquals(3, discord.received.size());
    keepsTheSecret(broken);
  }

  @Test
  void aJarThatIsTooLargeCanBeALink() throws IOException {
    discord.answer(413, "{\"message\":\"Request entity too large\",\"code\":40005}");
    discord.answer(400, "{\"message\":\"File uploaded exceeds the maximum size\",\"code\":50045}");
    for (int i = 0; i < 2; i++) assertTrue(gradle(discord.webhook(1)).buildAndFail().getOutput().contains("set lostLabs.downloadUrl"));

    build("lostLabs.downloadUrl = 'https://example.com/files/some-mod-2.0.0.jar'");
    gradle(discord.webhook(1)).build();
    FakeDiscord.Received post = discord.received.get(2);
    assertEquals("<https://example.com/files/some-mod-2.0.0.jar>", post.message().get("content"));
    assertNull(post.file());

    build("lostLabs.downloadUrl = 'https://example.com/files/'");
    assertTrue(gradle(discord.webhook(1)).buildAndFail().getOutput().contains("lostLabs.downloadUrl has to be an https link"));
  }

  @Test
  void takesTheJarThatPlayersGet() throws IOException {
    build("""
        tasks.register('shadowJar', Jar) { archiveClassifier = 'all' }
        """);
    gradle(discord.webhook(1)).build();
    build("""
        tasks.register('shadowJar', Jar) { archiveClassifier = 'all' }
        tasks.register('remapJar', Jar) { archiveClassifier = 'remapped' }
        """);
    gradle(discord.webhook(1)).build();
    build("""
        def own = tasks.register('own', Jar) { archiveClassifier = 'own' }
        lostLabs {
          jar = own.flatMap { it.archiveFile }
          modName = 'Another Name'
          modVersion = '3.0'
          minecraft = '26.4'
          changelog = 'By hand'
        }
        """);
    gradle(discord.webhook(1)).build();
    assertEquals(List.of("some-mod-2.0.0-rc.1-26.3-all.jar", "some-mod-2.0.0-rc.1-26.3-remapped.jar", "some-mod-2.0.0-rc.1-26.3-own.jar"),
        discord.received.stream().map(FakeDiscord.Received::fileName).toList());
    Map<?, ?> embed = embed(discord.received.get(2));
    assertEquals("Another Name 3.0", embed.get("title"));
    assertEquals("By hand", embed.get("description"));
    assertEquals(0x2ECC71, embed.get("color"));
  }
}
