allprojects {
    group = "matchaclient"
    version = "1.0-SNAPSHOT"

    repositories {
        mavenCentral()

        maven {
            name = "Mojang"
            url = uri("https://libraries.minecraft.net")
        }

        maven {
            name = "Sponge"
            url = uri("https://repo.spongepowered.org/repository/maven-public")
        }
    }
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "maven-publish")

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"

        if (JavaVersion.current().isJava9Compatible) {
            options.release.set(8)
        }
    }

    configure<JavaPluginExtension> {
        withSourcesJar()

        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    afterEvaluate {
        if (!plugins.hasPlugin("java-gradle-plugin")) {
            configure<PublishingExtension> {
                publications {
                    create<MavenPublication>("maven") {
                        from(components["java"])
                    }
                }
            }
        }
    }
}
