// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.UntrackedTask;
import org.gradle.api.tasks.options.Option;

/** Sends a jar with its name, version and changes to the website, which posts it in the mods channel. */
@UntrackedTask(because = "Every run is a new post")
public abstract class PublishToLostLabs extends DefaultTask {
  @Optional
  @InputFile
  @PathSensitive(PathSensitivity.NONE)
  public abstract RegularFileProperty getJar();

  @Optional
  @Input
  public abstract Property<String> getModName();

  @Optional
  @Input
  public abstract Property<String> getModVersion();

  @Optional
  @Input
  public abstract Property<String> getMinecraft();

  @Optional
  @Input
  @Option(option = "changelog", description = "What changed, in place of the changelog file.")
  public abstract Property<String> getChangelog();

  @Optional
  @InputFile
  @PathSensitive(PathSensitivity.NONE)
  public abstract RegularFileProperty getChangelogFile();

  /** Internal, so Gradle never writes it down with the task's other inputs. */
  @Internal
  public abstract Property<String> getToken();

  @Input
  public abstract Property<String> getWebsite();

  @Input
  @Option(option = "preview", description = "Shows the post without sending it.")
  public abstract Property<Boolean> getPreview();

  @Input
  public abstract Property<String> getProjectName();

  @Input
  public abstract Property<String> getProjectVersion();

  @Input
  public abstract Property<String> getProjectPath();

  @TaskAction
  public void publish() throws IOException {
    if (!getJar().isPresent()) {
      throw new GradleException("Project '" + getProjectPath().get() + "' doesn't build a jar. Apply the plugin in the project that builds your mod, or set lostLabs.jar.");
    }
    Path jar = getJar().get().getAsFile().toPath();
    ModInfo inJar = ModInfo.read(jar);
    String name = getModName().orElse(or(inJar.name(), getProjectName().get())).get();
    String version = getModVersion().orElse(or(inJar.version(), getProjectVersion().get())).get();
    String minecraft = getMinecraft().isPresent() ? getMinecraft().get() : inJar.minecraft();
    Build build = new Build(name, version, minecraft, changes(version), jar);

    if (getPreview().get()) {
      getLogger().quiet("Nothing was sent. This is the build:\n\n{}", build.describe());
      return;
    }
    String token = getToken().getOrElse("");
    if (token.isBlank()) {
      throw new GradleException(LostLabsPlugin.TOKEN + " isn't set. Make a token with \"Post mod builds\" ticked at " + Website.ADDRESS + "/app/api-tokens, and put it in an environment variable with that name.");
    }
    Website.Posted posted = Website.at(getWebsite().get(), token).post(build);
    getLogger().quiet(posted.already() ? "{} {} was already posted a moment ago: {}" : "Posted {} {} to Lost Labs: {}", name, version, posted.link());
  }

  private String changes(String version) throws IOException {
    if (getChangelog().isPresent()) return getChangelog().get().strip();
    if (!getChangelogFile().isPresent()) return "";
    Path file = getChangelogFile().get().getAsFile().toPath();
    String changes = Changelog.about(version, Files.readString(file));
    if (changes.isEmpty()) getLogger().warn("{} says nothing about {}, so the post has no changelog.", file.getFileName(), version);
    return changes;
  }

  private static String or(String first, String second) {
    return first == null ? second : first;
  }
}
