plugins {
    java
    jacoco   // coverage: every rule tested outside the game (Marek 11-18: "I would like to test only UX and UI in game")
}

group = "cz.lollywood"
version = "0.370.0"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    compileOnly("io.github.toxicity188:bettermodel-api:2.2.0")          // the creature models (Creatures, BmModels), optional; 3.x needs Java 25
    compileOnly("io.github.toxicity188:bettermodel-bukkit-api:2.2.0")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("com.google.code.gson:gson:2.11.0")   // Paper ships Gson at run time
    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")   // the text layout tests build Adventure components
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v1.21:4.116.3")   // a mock server: Battle, Items, Menus tested without a client
}

tasks.test {
    useJUnitPlatform()
    maxHeapSize = "4g"   // the battle maps are 128 x 128 (09d round 5): the mock world keeps every block it builds
    // six JVMs side by side (Marek 11-24 and 12-08 (5): the builds took the time; a full run ~2 min, 4 GB each of the PC's 64);
    // the coverage report only when asked:
    // ./gradlew test jacocoTestReport
    maxParallelForks = 6
}

tasks.jacocoTestReport {
    reports { csv.required.set(true); html.required.set(true); xml.required.set(true) }
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
    // the pack's small models, for the menus' own picture of a figure (FigureView): the same files, never a second copy in the repo
    from("pack/assets/falloutak") {
        include("models/item/gene/**", "models/item/look/**", "textures/item/gene/**", "textures/item/look/**", "textures/entity/equipment/humanoid/gene_*")
        into("pack")
    }
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}
