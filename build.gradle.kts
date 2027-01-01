// Copyright (C) 2027 Lost Crafters SMP. All rights reserved.
plugins {
  `java-gradle-plugin`
  `maven-publish`
}

group = "com.lostcrafters"
// A build on somebody's computer isn't a release. CI passes the number: -PreleaseVersion=27.1.0
version = providers.gradleProperty("releaseVersion").getOrElse("0.0.0-dev")

java {
  withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
  // The oldest Java that Gradle 9 runs on, so the plugin works wherever a mod builds.
  options.release = 17
  options.compilerArgs.addAll(listOf("-Xlint:all,-serial,-processing", "-Werror"))
}

tasks.jar {
  manifest.attributes("Implementation-Version" to project.version)
}

gradlePlugin {
  plugins.create("lostLabs") {
    id = "com.lostcrafters.lostlabs"
    implementationClass = "com.lostcrafters.lostlabs.LostLabsPlugin"
    displayName = "Lost Labs"
    description = "Posts a build of your mod to the Lost Labs mods channel on Discord."
  }
}

publishing {
  repositories {
    maven {
      name = "lostCrafters"
      url = uri("https://maven.lostcrafters.com/releases")
      // Only the release workflow has these: lostCraftersUsername and lostCraftersPassword.
      credentials(PasswordCredentials::class)
    }
  }
}

dependencies {
  testImplementation(platform("org.junit:junit-bom:5.14.1"))
  testImplementation("org.junit.jupiter:junit-jupiter")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
  useJUnitPlatform()
  // Real builds run in these tests, each in a folder of its own.
  maxParallelForks = 1
  testLogging.events("failed")
}
