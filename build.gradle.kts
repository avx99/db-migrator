import com.github.gradle.node.npm.task.NpmTask

plugins {
    java
    `java-library`
    `maven-publish`
    id("org.springframework.boot") version "3.4.1"
    id("io.spring.dependency-management") version "1.1.7"
    id("com.github.node-gradle.node") version "7.1.0"
}

group = "com.avx99"
version = "2.0.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
    withSourcesJar()
}

repositories {
    mavenCentral()
}

dependencies {
    // Public API types (JdbcTemplate, TransactionTemplate, DataSource) are exposed by DataSourceRegistry
    api("org.springframework.boot:spring-boot-starter-jdbc")
    api("jakarta.persistence:jakarta.persistence-api")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.apache.commons:commons-lang3")

    // Optional: JPA support per data source is enabled only when Hibernate is on the consumer classpath
    compileOnly("org.springframework.boot:spring-boot-starter-data-jpa")
    // Optional: OpenAPI annotations are ignored at runtime when springdoc is absent
    compileOnly("io.swagger.core.v3:swagger-annotations-jakarta:2.2.27")

    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa")
    testImplementation("com.h2database:h2")
    testCompileOnly("org.projectlombok:lombok")
    testAnnotationProcessor("org.projectlombok:lombok")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// ---------------------------------------------------------------------------
// React UI: built with Vite from ./ui and packaged into META-INF/db-migrator-ui
// Skip with -PskipUi (e.g. when iterating on the backend only).
// ---------------------------------------------------------------------------
val skipUi = project.hasProperty("skipUi")

node {
    download.set(project.hasProperty("downloadNode"))
    version.set("22.12.0")
    nodeProjectDir.set(file("ui"))
}

val buildUi by tasks.registering(NpmTask::class) {
    group = "build"
    description = "Builds the React UI with Vite"
    dependsOn(tasks.named("npmInstall"))
    args.set(listOf("run", "build"))
    inputs.dir("ui/src")
    inputs.files("ui/package.json", "ui/vite.config.ts", "ui/index.html", "ui/tsconfig.json")
    outputs.dir("ui/dist")
    onlyIf { !skipUi }
}

tasks.processResources {
    if (!skipUi) {
        dependsOn(buildUi)
        from("ui/dist") {
            into("META-INF/db-migrator-ui")
        }
    }
}

tasks.named<Jar>("sourcesJar") {
    if (!skipUi) dependsOn(buildUi)
}

tasks.test {
    useJUnitPlatform()
}

tasks.getByName<Jar>("jar") {
    archiveClassifier.set("")
}

tasks.bootJar {
    enabled = false
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            artifactId = "db-migrator"
            from(components["java"])
            versionMapping {
                usage("java-api") { fromResolutionOf("runtimeClasspath") }
                usage("java-runtime") { fromResolutionResult() }
            }
        }
    }
    repositories {
        mavenLocal()
    }
}

tasks.register("printVersion") {
    doLast { println(project.version) }
}
