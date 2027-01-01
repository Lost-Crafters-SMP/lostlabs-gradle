# Lost Labs Gradle plugin

Posts a build of your mod to the Lost Labs mods channel on Discord, with the jar attached and what changed. The plugin sends it to the Lost Crafters website, and the website's bot posts it in your name. An operator can then right-click the post and pick **Add to dev pack**.

One token works for all your mods.

## Set up

1. Sign in at [lostcrafterssmp.com/app/api-tokens](https://lostcrafterssmp.com/app/api-tokens) and make a token with **Post mod builds** ticked. It posts in your name, so treat it like a password: never put it in a build file or in git.
2. Put it in an environment variable named `LOST_LABS_TOKEN`.
   - macOS and Linux: add `export LOST_LABS_TOKEN='<your token>'` to `~/.zshenv` or `~/.bashrc`, and open a new terminal. Keep the single quotes, because a token has a `|` in it.
   - Windows: run `setx LOST_LABS_TOKEN "<your token>"`, and open a new terminal.
3. Tell Gradle where the plugin is, in your mod's `settings.gradle` or `settings.gradle.kts`. If there's a `pluginManagement` block already, add the `maven` part to its repositories.

   ```kotlin
   pluginManagement {
     repositories {
       gradlePluginPortal()
       maven {
         url = uri("https://maven.lostcrafters.com/releases")
         content { includeGroupAndSubgroups("com.lostcrafters") }
       }
     }
   }
   ```

4. Add the plugin to your mod's `build.gradle` or `build.gradle.kts`:

   ```kotlin
   plugins {
     id("com.lostcrafters.lostlabs") version "27.1.0"
   }
   ```

It needs Gradle 8.10 or newer and works with ModDevGradle, Loom and plain Java builds.

## Post a build

```sh
./gradlew publishToLostLabs --preview   # shows what it would send and sends nothing
./gradlew publishToLostLabs             # builds the jar and posts it
```

If your mod has a project per Minecraft version, name the one you want. Without that, every version gets a post of its own.

```sh
./gradlew :26.3-neoforge:publishToLostLabs
```

The name, version and Minecraft version come from the jar's `neoforge.mods.toml`, `mods.toml` or `fabric.mod.json`. The jar can have 30 MiB at most.

Sending the same build again within ten minutes posts nothing new and gives you the link to the post that's there.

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
}
```

Discord removes a `+` from file names, so `my-mod-1.2.0+26.3.jar` is posted as `my-mod-1.2.0-26.3.jar`.

To try it on the website's development site, set `LOST_LABS_WEBSITE` to its address and use a token from there.

## For AI agents

- Only post when the mod's owner says this build is ready for Lost Labs. A finished build or a passing test isn't a go-ahead.
- Run it with `--preview` first and check the name, the version, the Minecraft version and the changelog.
- Post one Minecraft version, the one that Lost Labs runs.
- Write the changelog for players and operators: what they will notice, not which classes changed.
- Never print the token or write it to a file. If `LOST_LABS_TOKEN` isn't set, ask the owner.
- If sending fails and it isn't clear whether the post arrived, ask the owner to look in the channel before you run it again.
- Give the owner the link that the task prints.

### Prompt for your project

Paste this into your mod's `AGENTS.md` or `CLAUDE.md`, or give it to your agent in a chat. Change the Minecraft version project name if your mod uses a different one.

```markdown
This mod posts builds to the Lost Labs mods channel on Discord with the `com.lostcrafters.lostlabs` Gradle plugin. The plugin's source and README are at https://github.com/Lost-Crafters-SMP/lostlabs-gradle, and they're the reference for setup and options.

- Run `publishToLostLabs` only when the owner says this build is ready for Lost Labs. A passing build or a merged PR isn't a go-ahead.
- `LOST_LABS_TOKEN` is set in the environment. Never print it, never write it to a file, never commit it. If it isn't set, stop and ask the owner.
- Post only the Minecraft version Lost Labs runs: `./gradlew :26.3-neoforge:publishToLostLabs`.
- Run the same command with `--preview` first, and check the mod name, version, Minecraft version and changelog.
- Write the changelog for players and operators: what they will notice, not which classes changed. It comes from the part of `CHANGELOG.md` under the version's heading, or from `--changelog="..."`.
- If the plugin isn't set up, add the `maven.lostcrafters.com/releases` repository to `pluginManagement` in `settings.gradle.kts`, then `id("com.lostcrafters.lostlabs") version "27.1.0"` to `plugins` in `build.gradle.kts`. Follow the plugin's README for the details.
- Give the owner the link the task prints.
- If sending fails and it isn't clear whether the post arrived, ask the owner to check the channel before you run it again.
```

## Working on the plugin

`./gradlew build` compiles it and runs the tests. They send to a stand-in for the website on your own computer, never to the real one.

To try a change in a mod before it's released, run `./gradlew publishToMavenLocal`, add `mavenLocal()` to the repositories in step 3 and use the version `0.0.0-dev`.

## Releasing

Versions are the year, the month and a number that goes up with each release in that month: `27.1.0`, then `27.1.1`. Push a tag on `main` with a `v` in front, such as `v27.1.0` or `v27.1.0-rc.1`. The release workflow tests it, publishes it to `maven.lostcrafters.com` and makes the GitHub release. A version can't be replaced once it's there, so a fix needs a new one.

The workflow signs in to the Maven server with the repository variable `MAVEN_USERNAME` (or a secret of the same name) and the secret `MAVEN_PASSWORD`. The Maven server's admin issues both.
