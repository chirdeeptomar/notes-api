plugins {
    java
    id("io.quarkus")
    id("io.freefair.lombok") version "8.10"
}

repositories {
    mavenCentral()
    mavenLocal()
}

val quarkusPlatformGroupId: String by project
val quarkusPlatformArtifactId: String by project
val quarkusPlatformVersion: String by project
val elideVersion = "7.2.0"
var dataFakerVersion = "2.7.0"

dependencies {
    implementation(enforcedPlatform("${quarkusPlatformGroupId}:${quarkusPlatformArtifactId}:${quarkusPlatformVersion}"))
    implementation("io.quarkus:quarkus-arc")
    implementation("io.quarkus:quarkus-hibernate-orm")
    implementation("io.quarkus:quarkus-hibernate-validator")
    implementation("io.quarkus:quarkus-jdbc-h2")
    implementation("io.quarkus:quarkus-jdbc-postgresql")
    implementation("io.smallrye:jandex:3.2.2")
    implementation("com.yahoo.elide:elide-datastore-multiplex:$elideVersion")
    implementation("com.yahoo.elide:elide-datastore-search:$elideVersion")
    implementation("com.yahoo.elide:elide-quarkus-extension:$elideVersion")
    implementation("com.yahoo.elide:elide-swagger:$elideVersion")
    implementation("io.quarkus:quarkus-rest-jackson")
    implementation("io.quarkus:quarkus-smallrye-openapi")
    implementation("io.quarkus:quarkus-micrometer-registry-prometheus")
    implementation("net.datafaker:datafaker:$dataFakerVersion")
    testImplementation("io.quarkus:quarkus-junit5")
    testImplementation("io.rest-assured:rest-assured")
    testImplementation("com.yahoo.elide:elide-test-helpers:$elideVersion")
}

group = "com.empyrean"
version = "1.0.0-SNAPSHOT"

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters")
}

tasks.test {
    // The analytics data store's MetaDataStore does a full classpath scan (ClassGraph, via
    // DefaultClassScanner) at startup to find @Subselect-annotated classes, which needs more
    // heap than Gradle's default test worker allocation.
    maxHeapSize = "1536m"
}
