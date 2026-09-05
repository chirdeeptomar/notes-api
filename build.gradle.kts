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
    implementation("com.yahoo.elide:elide-datastore-search:7.1.17")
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

configurations.all {
    resolutionStrategy {
        // Quarkus's BOM (via the enforcedPlatform above) forces every org.hibernate.search
        // module to 7.2.4.Final, but elide-datastore-search:7.1.17's compiled bytecode calls
        // Hibernate Search 6.2.x APIs (e.g. SimpleQueryStringPredicateFieldStep.field(String))
        // whose signature changed in Hibernate Search 7, causing a NoSuchMethodError at runtime
        // on every search query. Force the whole group back to the 6.2.4.Final line
        // elide-datastore-search actually targets; its "-orm6" mapper variant is compatible with
        // this project's Hibernate ORM 6.6.x. Revisit this if elide-datastore-search is ever
        // upgraded past 7.1.17 to a release built against a newer Hibernate Search.
        eachDependency {
            if (requested.group == "org.hibernate.search") {
                useVersion("6.2.4.Final")
                because("elide-datastore-search:7.1.17 targets Hibernate Search 6.2.x's API")
            }
        }
    }
}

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
