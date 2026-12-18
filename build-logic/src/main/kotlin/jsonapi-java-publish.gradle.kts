plugins {
    `java-library`
    `maven-publish`
    signing
}

java {
    withSourcesJar()
}

val cyclonedxDirectBom = tasks.named("cyclonedxDirectBom")

val snapshotCommit = providers.gradleProperty("snapshotCommit").orNull
if (snapshotCommit != null) {
    require(snapshotCommit.matches(Regex("[0-9a-f]{40}"))) { "Expected a full snapshot commit SHA" }
    version = "0.0.0-$snapshotCommit-SNAPSHOT"
} else {
    require(!version.toString().endsWith("-SNAPSHOT")) { "Use -PsnapshotCommit for snapshots" }
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            artifact(cyclonedxDirectBom.map { it.outputs.files.singleFile }) {
                classifier = "cyclonedx"
                extension = "json"
                builtBy(cyclonedxDirectBom)
            }
            pom {
                name.set(project.name)
                description.set(
                    when (project.name) {
                        "jsonapi-java-core" -> {
                            "Dependency-free JSON:API document model and validation."
                        }

                        "jsonapi-java-annotations" -> {
                            "Dependency-free domain-mapping role annotations."
                        }

                        "jsonapi-java-api" -> {
                            "Backend-neutral application and capability contracts."
                        }

                        "jsonapi-java-query" -> {
                            "Neutral query-parameter parsing."
                        }

                        "jsonapi-java-jackson3" -> {
                            "Jackson 3 runtime, codec, mapping, and PATCH binding."
                        }

                        else -> {
                            "JSON:API document, mapping, and validation library."
                        }
                    },
                )
                url.set("https://github.com/kazforge/jsonapi-java")
                licenses {
                    license {
                        name.set("Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    }
                }
                developers {
                    developer {
                        id.set("kazforge")
                        name.set("kazforge")
                        url.set("https://github.com/kazforge")
                    }
                }
                scm {
                    snapshotCommit?.let { tag.set(it) }
                    connection.set("scm:git:git://github.com/kazforge/jsonapi-java.git")
                    developerConnection.set("scm:git:ssh://github.com/kazforge/jsonapi-java.git")
                    url.set("https://github.com/kazforge/jsonapi-java")
                }
            }
        }
    }
    repositories {
        maven {
            if (snapshotCommit == null) {
                name = "centralStaging"
                url = uri(rootProject.layout.buildDirectory.dir("staging-deploy"))
            } else {
                name = "centralSnapshots"
                if (providers.gradleProperty("uploadSnapshots").orNull == "true") {
                    url = uri("https://central.sonatype.com/repository/maven-snapshots/")
                    credentials(PasswordCredentials::class)
                } else {
                    url = uri(rootProject.layout.buildDirectory.dir("snapshots"))
                }
            }
        }
    }
}

signing {
    val signingKey = providers.gradleProperty("signingKey")
    val signingPassword = providers.gradleProperty("signingPassword")
    isRequired = signingKey.isPresent
    if (signingKey.isPresent) {
        useInMemoryPgpKeys(signingKey.get(), signingPassword.orElse("").get())
    }
    sign(publishing.publications["mavenJava"])
}

if (snapshotCommit == null) {
    tasks.withType<PublishToMavenRepository>().configureEach {
        doFirst {
            val metadata = layout.buildDirectory.dir("publications/mavenJava").get()
            for (file in listOf("pom-default.xml", "module.json")) {
                check("-SNAPSHOT" !in metadata.file(file).asFile.readText()) {
                    "Stable publications cannot include snapshots ($file)"
                }
            }
        }
    }
}
