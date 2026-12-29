pluginManagement {
    repositories {
        maven {
            name = "Fabric"
            url = uri("https://maven.fabricmc.net")
        }

		maven {
			name = "LegacyFabric"
			url = uri("https://maven.legacyfabric.net")
		}

        mavenCentral()
        gradlePluginPortal()
    }

    // matcha-gradle-plugin is consumed here as a genuine included build (not a plain subproject), so
    // matcha-client/matcha-server's `plugins { id("matchaclient.gradle-plugin") }` resolves directly
    // against its locally-built classes -- no publishing to mavenLocal (and no republish-plugin.sh
    // unpublish/publish/reinclude dance) required before this settings file can even be evaluated.
    // matcha-piston-api moved inside matcha-gradle-plugin as its own nested subproject, since an
    // included build is isolated and cannot depend on a project of the OUTER build.
    includeBuild("matcha-gradle-plugin")
}

rootProject.name = "matcha"

include("matcha-client")
include("matcha-server")
