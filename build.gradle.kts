plugins {
    java
}

group = "com.unknownofc"
version = "1.0.0"

repositories {
    // also mirrors Maven Central, which often answers CI servers with "429 Too Many Requests"
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.codemc.io/repository/maven-releases/") {
        content {
            includeGroup("com.github.retrooper")
        }
    }
    mavenCentral()
}

dependencies {
    // the oldest supported version, newer ones only add to it
    compileOnly("io.papermc.paper:paper-api:26.1.2.build.74-stable")
    compileOnly("com.github.retrooper:packetevents-spigot:2.15.1")
    compileOnly("org.jetbrains:annotations:26.0.2")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    compileJava {
        options.encoding = "UTF-8"
        options.release = 25
    }

    processResources {
        val version = project.version.toString()
        inputs.property("version", version)
        filesMatching("plugin.yml") {
            expand(mapOf("version" to version))
        }
    }

    jar {
        from("LICENSE")
        manifest.attributes(
            "Implementation-Title" to "TimeHalt",
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to "Unknown (https://unknownofc.com/)",
        )
    }
}
