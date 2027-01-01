# Lost Labs Gradle plugin

Posts a build of your mod to the Lost Labs mods channel on Discord, with the jar attached and what changed. An operator can then right-click the post and pick **Add to dev pack**.

One webhook works for all your mods.

## Set up

1. Ask a Lost Labs operator for your webhook. It posts under your name, so treat it like a password: never put it in a build file or in git.
2. Put it in an environment variable named `LOST_LABS_WEBHOOK`.
   - macOS and Linux: add `export LOST_LABS_WEBHOOK="<your webhook>"` to `~/.zshenv` or `~/.bashrc`, and open a new terminal.
   - Windows: run `setx LOST_LABS_WEBHOOK "<your webhook>"`, and open a new terminal.
3. Add the plugin to your mod's `build.gradle` or `build.gradle.kts`:

   ```kotlin
   plugins {
     id("com.lostcrafters.lostlabs") version "0.0.0-dev"
   }
   ```

The plugin isn't hosted anywhere yet. Until it is, run `./gradlew publishToMavenLocal` in this repository and add `mavenLocal()` to the `pluginManagement` repositories in your mod's `settings.gradle`.

It needs Gradle 8.10 or newer and works with ModDevGradle, Loom and plain Java builds.

## Post a build

```sh
./gradlew publishToLostLabs --preview   # shows the post and sends nothing
./gradlew publishToLostLabs             # builds the jar and posts it
```

If your mod has a project per Minecraft version, name the one you want. Without that, every version gets a post of its own.

```sh
./gradlew :26.3-neoforge:publishToLostLabs
```

The name, version and Minecraft version come from the jar's `neoforge.mods.toml`, `mods.toml` or `fabric.mod.json`.

## What changed

The post takes the part of `CHANGELOG.md` under the version's heading, or under `Unreleased` if that version has none. You can also write it for one post:

```sh
./gradlew publishToLostLabs --changelog="- Fixed the crash when a chunk loads"
```

Markdown works, and nothing in it pings anybody.

## Settings

All of these are optional.

```kotlin
lostLabs {
  jar = tasks.named<Jar>("shadowJar").flatMap { it.archiveFile } // remapJar, shadowJar or jar, whichever the build has first
  modName = "My Mod"
  modVersion = "1.2.0"
  minecraft = "26.3"
  changelog = "- Fixed a crash"
  changelogFile = file("release-notes/1.2.0.md")
  downloadUrl = "https://example.com/my-mod-1.2.0.jar" // for a jar that is too large for Discord
}
```

With `downloadUrl` the post has the link in place of the file. The link has to end in the jar's name, because that's how the dev pack finds it.

Discord removes a `+` from file names, so `my-mod-1.2.0+26.3.jar` is posted as `my-mod-1.2.0-26.3.jar`.

## For AI agents

- Only post when the mod's owner says this build is ready for Lost Labs. A finished build or a passing test isn't a go-ahead.
- Run it with `--preview` first and check the name, the version, the Minecraft version and the changelog.
- Post one Minecraft version, the one that Lost Labs runs.
- Write the changelog for players and operators: what they will notice, not which classes changed.
- Never print the webhook or write it to a file. If `LOST_LABS_WEBHOOK` isn't set, ask the owner.
- If sending fails and it isn't clear whether the post arrived, ask the owner to look in the channel before you run it again.
- Give the owner the link that the task prints.

## For operators

Make each webhook in Discord under **Server Settings > Integrations > Webhooks**. Point it at the mods channel and name it after the member, because posts show that name. To take it away, delete it there. Discord allows 15 webhooks in a channel.

## Working on the plugin

`./gradlew build` compiles it and runs the tests. They post to a stand-in for Discord on your own computer, never to the real one.
