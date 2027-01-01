// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
package com.lostcrafters.lostlabs;

import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;

/** The {@code lostLabs} block of a build. All of it is optional: what isn't set is read from the built jar. */
public abstract class LostLabsExtension {
  /** The jar to post. The one that the build's {@code remapJar}, {@code shadowJar} or {@code jar} task makes, whichever it has first. */
  public abstract RegularFileProperty getJar();

  /** The mod's name, instead of the one in the jar. */
  public abstract Property<String> getModName();

  /** The mod's version, instead of the one in the jar. */
  public abstract Property<String> getModVersion();

  /** The Minecraft version it is for, instead of what the jar asks for. */
  public abstract Property<String> getMinecraft();

  /** What changed, as text. Goes before {@link #getChangelogFile()}. */
  public abstract Property<String> getChangelog();

  /** A file with what changed, {@code CHANGELOG.md} if nothing else is set. Only the part about this version is posted. */
  public abstract RegularFileProperty getChangelogFile();

  /** An https link to the jar, for one that is too large for Discord. The post then has the link in place of the file. */
  public abstract Property<String> getDownloadUrl();

  /** The webhook, {@code LOST_LABS_WEBHOOK} from the environment if nothing else is set. Never write it into a build file. */
  public abstract Property<String> getWebhook();
}
