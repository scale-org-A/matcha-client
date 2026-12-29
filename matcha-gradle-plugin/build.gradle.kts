plugins {
    id("java-gradle-plugin")
}

group = "matchaclient"
version = "1.0-SNAPSHOT"

// Duplicated from the outer (matcha) build's root build.gradle.kts allprojects/subprojects blocks: this
// build is now a separate included build (see the outer settings.gradle.kts's
// pluginManagement.includeBuild), so none of the outer root's conventions apply here anymore -- this
// project and its matcha-piston-api subproject each need their own repositories and the same Java
// target/encoding settings, applied via allprojects here instead.
allprojects {
    repositories {
        mavenCentral()

        maven {
            name = "Fabric"
            url = uri("https://maven.fabricmc.net")
        }

        maven {
            name = "LegacyFabric"
            url = uri("https://maven.legacyfabric.net")
        }

        maven {
            name = "Forge"
            url = uri("https://maven.minecraftforge.net")
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"

        if (JavaVersion.current().isJava9Compatible) {
            options.release.set(8)
        }
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

subprojects {
    plugins.withId("java") {
        configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_1_8
            targetCompatibility = JavaVersion.VERSION_1_8
        }
    }
}

dependencies {
    implementation(project(":matcha-piston-api"))

    implementation("org.ow2.asm:asm:9.7")
    implementation("org.ow2.asm:asm-commons:9.7")
    implementation("org.ow2.asm:asm-tree:9.7")

    implementation("org.benf:cfr:0.152")

    testImplementation(platform("org.junit:junit-bom:5.10.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")

	compileOnly("org.projectlombok:lombok:1.18.34")
	annotationProcessor("org.projectlombok:lombok:1.18.34")

	compileOnly("org.jetbrains:annotations:26.0.2")
}

gradlePlugin {
    plugins {
        create("matcha") {
            id = "matchaclient.gradle-plugin"
            implementationClass = "matchaclient.gradle.MatchaGradlePlugin"
        }
    }
}

tasks.test {
    useJUnitPlatform()
}
