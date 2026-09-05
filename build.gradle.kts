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

dependencies {
    implementation(enforcedPlatform("${quarkusPlatformGroupId}:${quarkusPlatformArtifactId}:${quarkusPlatformVersion}"))
    implementation("io.quarkus:quarkus-arc")
    implementation("io.quarkus:quarkus-hibernate-orm")
    implementation("io.quarkus:quarkus-hibernate-validator")
    implementation("io.quarkus:quarkus-jdbc-h2")
    implementation("io.quarkus:quarkus-jdbc-postgresql")
    implementation("com.yahoo.elide:elide-datastore-aggregation:7.1.17")
    implementation("com.yahoo.elide:elide-datastore-multiplex:7.1.11")
    implementation("com.yahoo.elide:elide-datastore-search:7.1.17") {
        // elide-datastore-search still depends on the pre-Hibernate-Search-7 "orm6"-suffixed
        // mapper artifact (last released at 6.2.5.Final), which is binary-incompatible with the
        // 7.2.4.Final hibernate-search-engine/util-common Quarkus's BOM forces everything else
        // on this classpath to. Hibernate Search 7 renamed that module to plain
        // hibernate-search-mapper-orm, which IS covered by Quarkus's BOM constraints below.
        exclude(group = "org.hibernate.search", module = "hibernate-search-mapper-orm-orm6")
    }
    implementation("org.hibernate.search:hibernate-search-mapper-orm")
    implementation("com.yahoo.elide:elide-quarkus-extension:7.1.17")
    implementation("com.yahoo.elide:elide-swagger:7.1.17")
    implementation("io.quarkus:quarkus-rest-jackson")
    implementation("io.quarkus:quarkus-micrometer-registry-prometheus")
    implementation("net.datafaker:datafaker:2.7.0")
    testImplementation("io.quarkus:quarkus-junit5")
    testImplementation("io.rest-assured:rest-assured")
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
