plugins {
    id("net.fabricmc.fabric-loom-remap") version ("1.19.+")
    id("ploceus") version ("1.19.+")
}

group = "blcosmetics"
version = "mod_version"()
base.archivesName = "badlion-oneclient"

ploceus {
    setIntermediaryGeneration(2)
}

java.toolchain.languageVersion = JavaLanguageVersion.of(25)
// Release 22: the AVIF decoders call native code through the FFM API, final since Java 22 (preview in 21).
// OneClient runs Java 25, and OneConfig's Java 21 artifacts compile fine against it.
tasks.withType<JavaCompile>().configureEach { options.release = 22 }

configurations.configureEach {
    exclude(group = "org.lwjgl.lwjgl")
}

repositories {
    maven("https://repo.polyfrost.org/releases")
    maven("https://maven.cloverclient.com/releases")
    google()
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:${"minecraft_version"()}")
    // Ornithe's Feather names, the same build OneConfig uses.
    mappings(ploceus.featherMappings("feather_build"()))

    modImplementation("net.fabricmc:fabric-loader:${"fabric_version"()}")
    ploceus.dependOsl("osl_version"())
    modImplementation("org.polyfrost.oneconfig:${"minecraft_version"()}-ornithe:${"oneconfig_version"()}")
    // OneClient runs LWJGL 3 through Pylon, which keeps LWJGL 2's input/GL11 API; compile against it.
    modCompileOnly("pl.tomgirl:pylon:0.3.0")
    // The master switch on the mod's OneConfig card (ModSwitch): OneConfig ships this API, so it is compile-only.
    compileOnly("org.polyfrost.oneconfig:mod-toggles:1.0.0")
    testImplementation("org.polyfrost.oneconfig:mod-toggles:1.0.0")
}

tasks.jar {
    from("licenses") { into("META-INF/licenses") }
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("fabric.mod.json") { expand(props) }
}

operator fun String.invoke(): String = rootProject.providers.gradleProperty(this).orNull
    ?: error("Property $this not found")

// Tests: each src/test/java/**/`*Test.java` is a main() that throws on failure, run in its own JVM on the
// Feather-named Minecraft classpath from the project directory (fixtures in tests/fixtures). The fully-qualified
// class name is derived from the file's path, so tests may live in subpackages (e.g. blcosmetics.net).
val testRoot = file("src/test/java")
val blTest = tasks.register("blTest")
fileTree(testRoot) { include("**/*Test.java") }.files.sortedBy { it.path }.forEach { file ->
    val fqcn = testRoot.toPath().relativize(file.toPath()).toString().removeSuffix(".java").replace(File.separatorChar, '.')
    val run = tasks.register<JavaExec>("blTest${file.nameWithoutExtension}") {
        description = "Runs $fqcn"
        classpath = sourceSets.test.get().runtimeClasspath
        mainClass = fqcn
        workingDir = projectDir
        jvmArgs("-Djava.awt.headless=true", "--enable-native-access=ALL-UNNAMED")
        javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    }
    blTest.configure { dependsOn(run) }
}
tasks.test { enabled = false } // no JUnit tests; blTest runs them
tasks.check { dependsOn(blTest) }

// Test-only parity probe (src/probe): a separate mod jar the side-by-side harness adds next to the release jar to
// drive a singleplayer scene (open the world, camera, HUD) through ctl's `call`. Build with `probeJar`; never ship it.
val probe = sourceSets.create("probe") {
    compileClasspath += sourceSets.main.get().compileClasspath + sourceSets.main.get().output
}
tasks.named<ProcessResources>("processProbeResources") {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") { expand("version" to project.version) }
}
val probeDevJar = tasks.register<Jar>("probeDevJar") {
    from(probe.output)
    archiveClassifier = "probe-dev"
    destinationDirectory = layout.buildDirectory.dir("devlibs")
}
tasks.register<net.fabricmc.loom.task.RemapJarTask>("probeJar") {
    inputFile = probeDevJar.flatMap { it.archiveFile }
    archiveClassifier = "parity-probe"
    addNestedDependencies = false
    destinationDirectory = layout.buildDirectory.dir("probe")
}

// Differential harness (src/badlionDiff): runs installed Badlion Client's own cosmetic, emote and menu code (decrypted at
// test time from BLClient.dat into build/badlionDiff by tools/badlion-decode.py; never committed or bundled) beside the
// mod's, over Badlion's whole catalog, and fails on any difference. `./gradlew badlionDiff` skips (exit 0, with a note)
// when Badlion isn't installed. Options: -PbadlionDiff.args="only=<comparison> asset=<substring>", -PbadlionDiff.dump=true.
val badlionDiffSet = sourceSets.create("badlionDiff") {
    // the test classes too: the GLSL interpreter (blcosmetics.render.Glsl) checks the GPU path's shader in both
    compileClasspath += sourceSets.test.get().compileClasspath + sourceSets.main.get().output + sourceSets.test.get().output
    runtimeClasspath += sourceSets.test.get().runtimeClasspath + sourceSets.main.get().output
}
// The harness's Java agent (blcosmetics.diff.Agent): the mod's accessor mixins, its GlStateManager HEAD injections, and its
// clock and unseeded randomness on the harness's shared hooks.
val badlionDiffAgent = tasks.register<Jar>("badlionDiffAgent") {
    from(badlionDiffSet.output) { include("blcosmetics/diff/Agent*") }
    archiveFileName = "badlionDiff-agent.jar"
    destinationDirectory = layout.buildDirectory.dir("badlionDiff")
    manifest { attributes("Premain-Class" to "blcosmetics.diff.Agent") }
}
tasks.register<JavaExec>("badlionDiff") {
    dependsOn(badlionDiffAgent)
    description = "Compares the mod's cosmetic, emote and menu code with installed Badlion Client's, over Badlion's catalog"
    // The fake LWJGL 2 GL classes come first, so the mod and Minecraft draw into the harness's recorder.
    classpath = badlionDiffSet.output + badlionDiffSet.runtimeClasspath
    mainClass = "blcosmetics.diff.BadlionDiff"
    workingDir = projectDir
    jvmArgs("-javaagent:" + badlionDiffAgent.get().archiveFile.get().asFile.path, "-Djava.awt.headless=true", "-Xss16m", "-Xmx4g", "--enable-native-access=ALL-UNNAMED",
        "--add-opens=java.base/java.lang=ALL-UNNAMED", "--add-opens=java.base/jdk.internal.misc=ALL-UNNAMED")
    providers.gradleProperty("badlionDiff.dump").orNull?.let { systemProperty("badlionDiff.dump", it) }
    providers.gradleProperty("badlionDiff.trace").orNull?.let { systemProperty("badlionDiff.trace", it) }
    providers.gradleProperty("badlionDiff.args").orNull?.let { args(it.split(" ")) }
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
}
