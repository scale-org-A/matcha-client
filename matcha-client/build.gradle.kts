import matchaclient.gradle.dsl.Mappings

plugins {
    id("matchaclient.gradle-plugin") version "1.0-SNAPSHOT"
}

repositories {
    maven {
        name = "LegacyFabric"
        url = uri("https://maven.legacyfabric.net")
    }

	maven {
		name = "SpongePowered"
		url = uri("https://repo.spongepowered.org/repository/maven-public")
	}
}

val matchaClientLibrary: String = (findProperty("matchaClientLibrary") as String?) ?: "matchaclient:client:dev"

dependencies {
	implementation("org.spongepowered:mixin:0.7.11-SNAPSHOT")
	implementation("net.minecraft:launchwrapper:1.12")
	implementation(files("OptiFine_1.8.9_HD_U_M5.jar"))
	implementation("org.java-websocket:Java-WebSocket:1.5.7")

    compileOnly("org.projectlombok:lombok:1.18.34")
    annotationProcessor("org.projectlombok:lombok:1.18.34")
	compileOnly("org.jetbrains:annotations:26.1.0")
}

tasks.jar {
    manifest {
        attributes["Main-Class"] = "matchaclient.client.Main"
    }
}

minecraft {
    version("1.8.9")
    mappings(Mappings.mcp("22-1.8.9"))

    client {
        id("Matcha Client")
        mainClass("matchaclient.client.Main")
		extraProgramArgs("--tweakClass", "optifine.OptiFineTweaker", "--tweakClass", "matchaclient.client.launch.MatchaTweaker")

		// Added to the manifest's libraries as a name-only entry (no url/downloads), so the launcher puts
		// it on the classpath and expects the jar to already be in its libraries directory.
		extraLibrary(matchaClientLibrary)
		extraLibrary("optifine:OptiFine:1.8.9_HD_U_M5")

		// Only this project's own jar gets copied in; the OptiFine jar above is expected to already be in
		// the launcher's libraries directory.
		installedLibraries(matchaClientLibrary)

		// Defaults to the OS-standard .minecraft; override with -PmatchaLauncherDir=/some/dir
		(findProperty("matchaLauncherDir") as String?)?.let { launcherDirectory(it) }

		// Every dev launch otherwise shares the same hardcoded "Player" username (and the offline
		// UUID derived from it, both here and on any offline-mode server), so two simultaneous
		// dev clients are indistinguishable to any offline-mode identity system -- world server
		// and realtime server alike. Override with -PmatchaUsername=SomeOtherName to run a second,
		// distinguishable instance for testing.
		(findProperty("matchaUsername") as String?)?.let { username(it) }

		// A launcher icon name, an image file path (base64-encoded at install time), or a data: URI
		(findProperty("matchaProfileIcon") as String?)?.let { profileIcon(it) }
    }

    mixin {
        enable()
    }
}
