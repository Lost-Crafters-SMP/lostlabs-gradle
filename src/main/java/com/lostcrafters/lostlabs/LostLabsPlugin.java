// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import java.util.List;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.TaskContainer;
import org.gradle.api.tasks.bundling.AbstractArchiveTask;

/** Adds {@code publishToLostLabs}, which posts a build of the mod to the mods channel. */
public final class LostLabsPlugin implements Plugin<Project> {
  static final String TOKEN = "LOST_LABS_TOKEN";
  static final String WEBSITE = "LOST_LABS_WEBSITE";
  static final String TASK = "publishToLostLabs";

  /** The tasks that make the jar players get. Loom's comes first, because with Loom the other two make a jar that only runs in development. */
  private static final List<String> JAR_TASKS = List.of("remapJar", "shadowJar", "jar");

  @Override
  public void apply(Project project) {
    LostLabsExtension lostLabs = project.getExtensions().create("lostLabs", LostLabsExtension.class);
    lostLabs.getJar().convention(builtJar(project));
    lostLabs.getChangelogFile().convention(project.provider(() -> changelog(project)));
    lostLabs.getToken().convention(project.getProviders().environmentVariable(TOKEN));
    lostLabs.getWebsite().convention(project.getProviders().environmentVariable(WEBSITE).orElse(Website.ADDRESS));

    project.getTasks().register(TASK, PublishToLostLabs.class, task -> {
      task.setGroup("publishing");
      task.setDescription("Posts a build of this mod to the Lost Labs mods channel on Discord.");
      task.getJar().set(lostLabs.getJar());
      task.getModName().set(lostLabs.getModName());
      task.getModVersion().set(lostLabs.getModVersion());
      task.getMinecraft().set(lostLabs.getMinecraft());
      task.getChangelog().convention(lostLabs.getChangelog());
      task.getChangelogFile().set(lostLabs.getChangelogFile());
      task.getToken().set(lostLabs.getToken());
      task.getWebsite().set(lostLabs.getWebsite());
      task.getPreview().convention(false);
      task.getProjectName().set(project.getName());
      task.getProjectVersion().set(project.provider(() -> project.getVersion().toString()));
      task.getProjectPath().set(project.getPath());
    });
  }

  private static Provider<RegularFile> builtJar(Project project) {
    TaskContainer tasks = project.getTasks();
    return project
        .provider(() -> JAR_TASKS.stream().filter(tasks.getNames()::contains).findFirst().orElse(null))
        .flatMap(name -> tasks.named(name, AbstractArchiveTask.class).flatMap(AbstractArchiveTask::getArchiveFile));
  }

  /** The project's own changelog, or the one beside the whole build for a mod with a project per Minecraft version. */
  private static RegularFile changelog(Project project) {
    for (Project place : List.of(project, project.getRootProject())) {
      RegularFile file = place.getLayout().getProjectDirectory().file("CHANGELOG.md");
      if (file.getAsFile().isFile()) return file;
    }
    return null;
  }
}
