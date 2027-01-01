// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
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

/** Real builds that send to a stand-in for the website. */
final class PublishTest {
  @TempDir
  Path project;

  private FakeWebsite website;

  @BeforeEach
  void start() throws IOException {
    website = new FakeWebsite();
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
        - Fixed a crash in the café, see https://modrinth.com/mod/other
        ## 1.0.0
        - The first one
        """);
  }

  @AfterEach
  void stop() {
    website.close();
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

  private GradleRunner gradle(String token, String... arguments) {
    Map<String, String> environment = new HashMap<>(System.getenv());
    environment.remove(LostLabsPlugin.TOKEN);
    if (token != null) environment.put(LostLabsPlugin.TOKEN, token);
    environment.put(LostLabsPlugin.WEBSITE, website.address());
    List<String> all = new ArrayList<>(List.of("publishToLostLabs", "--stacktrace"));
    all.addAll(List.of(arguments));
    return GradleRunner.create().withProjectDir(project.toFile()).withPluginClasspath().withEnvironment(environment).withArguments(all);
  }

  private static void keepsTheSecret(BuildResult result) {
    assertFalse(result.getOutput().contains("s3cretToken"), "the token is in the output");
  }

  @ParameterizedTest
  @ValueSource(strings = {"8.10", "9.8.0", "9.9.3"})
  void sendsTheJarWithWhatChanged(String version) throws IOException {
    BuildResult first = gradle(FakeWebsite.TOKEN, "--configuration-cache").withGradleVersion(version).build();
    BuildResult second = gradle("34|s3cretTokenOfAnother", "--configuration-cache").withGradleVersion(version).build();

    assertEquals(2, website.received.size());
    FakeWebsite.Received build = website.received.get(0);
    assertEquals("POST /api/v1/me/mod-builds", build.request());
    assertEquals("Bearer " + FakeWebsite.TOKEN, build.authorization());
    assertEquals("some-mod-2.0.0-rc.1+26.3.jar", build.fileName());
    assertArrayEquals(Files.readAllBytes(project.resolve("build/libs/some-mod-2.0.0-rc.1+26.3.jar")), build.file());
    assertEquals(Map.of("name", "Some Mod", "version", "2.0.0-rc.1", "minecraft", "26.3", "changelog", "- Fixed a crash in the café, see https://modrinth.com/mod/other"), build.fields());
    assertTrue(first.getOutput().contains("Posted Some Mod 2.0.0-rc.1 to Lost Labs: " + FakeWebsite.LINK), first.getOutput());

    // A build kept from an earlier run has to take the token that is set now.
    assertTrue(second.getOutput().contains("Reusing configuration cache"), second.getOutput());
    assertEquals("Bearer 34|s3cretTokenOfAnother", website.received.get(1).authorization());
    keepsTheSecret(first);
    keepsTheSecret(second);
  }

  @Test
  void previewSendsNothing() {
    String output = gradle(null, "--preview", "--changelog=Only a **test**", "--quiet").build().getOutput();
    assertTrue(output.contains("Nothing was sent") && output.contains("Some Mod 2.0.0-rc.1") && output.contains("Only a **test**"), output);
    assertTrue(output.contains("File: some-mod-2.0.0-rc.1+26.3.jar"), output);
    assertEquals(0, website.received.size());
  }

  @Test
  void saysWhatIsMissing() throws IOException {
    assertTrue(gradle(null).buildAndFail().getOutput().contains("LOST_LABS_TOKEN isn't set"));
    assertTrue(gradle(" ").buildAndFail().getOutput().contains("LOST_LABS_TOKEN isn't set"));
    BuildResult wrong = gradle("s3cretToken with a space").buildAndFail();
    assertTrue(wrong.getOutput().contains("The token isn't one from the website"));
    keepsTheSecret(wrong);

    build("lostLabs.website = 'http://example.com'");
    assertTrue(gradle(FakeWebsite.TOKEN).buildAndFail().getOutput().contains("The website's address has to look like"));

    write("build.gradle", "plugins { id 'com.lostcrafters.lostlabs' }");
    assertTrue(gradle(FakeWebsite.TOKEN).buildAndFail().getOutput().contains("Project ':' doesn't build a jar"));
    assertEquals(0, website.received.size());
  }

  @Test
  void saysWhyTheWebsiteDidNotTakeIt() {
    Map<String, Runnable> answers = new LinkedHashMap<>();
    answers.put("It may have expired or been deleted", () -> website.answer(401, "{\"message\":\"Unauthenticated.\",\"code\":\"unauthenticated\"}"));
    answers.put("with \"Post mod builds\" ticked at " + website.address() + "/app/api-tokens", () -> website.answer(403, "{\"message\":\"Invalid ability provided.\",\"code\":\"missing_permission\"}"));
    answers.put("doesn't take builds from this plugin", () -> website.answer(404, "{\"message\":\"Not found\",\"code\":\"route_not_found\"}"));
    answers.put("The jar is larger than 30 MiB. The name is too long.", () -> website.answer(422, "{\"message\":\"The jar is larger than 30 MiB. (and 1 more error)\",\"errors\":{\"jar\":[\"The jar is larger than 30 MiB.\"],\"name\":[\"The name is too long.\"]}}"));
    answers.put("The jar is too large for Discord.", () -> website.answer(413, "{\"message\":\"The jar is too large for Discord.\",\"code\":\"jar_too_large\"}"));
    answers.put("The website didn't take the build. The jar is too large.", () -> website.answer(413, "{\"message\":\"\",\"code\":\"bad_request\"}"));
    answers.put("Try again in 12 minutes", () -> website.busy(700));
    answers.put("it answered 502", () -> website.answer(502, "<html>Bad gateway</html>"));
    answers.forEach((reason, answer) -> {
      answer.run();
      BuildResult result = gradle(FakeWebsite.TOKEN).buildAndFail();
      assertTrue(result.getOutput().contains(reason), result.getOutput());
      keepsTheSecret(result);
    });
    assertEquals(answers.size(), website.received.size(), "nothing is sent twice");
  }

  @Test
  void saysThatItWasPostedAlready() {
    website.answer(200, FakeWebsite.posted(true));
    String output = gradle(FakeWebsite.TOKEN).build().getOutput();
    assertTrue(output.contains("Some Mod 2.0.0-rc.1 was already posted a moment ago: " + FakeWebsite.LINK), output);
  }

  @Test
  void takesTheJarThatPlayersGet() throws IOException {
    build("""
        tasks.register('shadowJar', Jar) { archiveClassifier = 'all' }
        """);
    gradle(FakeWebsite.TOKEN).build();
    build("""
        tasks.register('shadowJar', Jar) { archiveClassifier = 'all' }
        tasks.register('remapJar', Jar) { archiveClassifier = 'remapped' }
        """);
    gradle(FakeWebsite.TOKEN).build();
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
    gradle(FakeWebsite.TOKEN).build();
    assertEquals(List.of("some-mod-2.0.0-rc.1+26.3-all.jar", "some-mod-2.0.0-rc.1+26.3-remapped.jar", "some-mod-2.0.0-rc.1+26.3-own.jar"),
        website.received.stream().map(FakeWebsite.Received::fileName).toList());
    assertEquals(Map.of("name", "Another Name", "version", "3.0", "minecraft", "26.4", "changelog", "By hand"), website.received.get(2).fields());
  }
}
