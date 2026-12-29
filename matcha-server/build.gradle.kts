import matchaclient.gradle.dsl.Mappings

plugins {
    id("matchaclient.gradle-plugin") version "1.0-SNAPSHOT"
}

minecraft {
    version("1.8.9")
    mappings(Mappings.mcp("22-1.8.9"))

    server {
        id("Matcha Server - MC 1.8.9")
    }
}
