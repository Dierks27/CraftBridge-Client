plugins {
    // `net.fabricmc.fabric-loom`, not the older `fabric-loom` id: this one is the marker that
    // turns obfuscation handling off entirely, which is what an unobfuscated Minecraft needs.
    // With the plain id, Loom still insists on a `mappings` dependency there are no mappings
    // for. 1.17 is the line that knows about Minecraft 26.x at all.
    id("net.fabricmc.fabric-loom") version "1.17.20"
}

// Per-target versions, set by the root build from versions/<mcTarget>.properties.
val mc = extra["minecraftVersion"] as String
val jei = extra["jeiVersion"] as String
val fabricLoader = extra["fabricLoaderVersion"] as String
val fabricApi = extra["fabricApiVersion"] as String

base { archivesName.set("craftbridge-client-$mc-fabric") }

sourceSets {
    main {
        // The shared half of the mod, compiled here against Fabric's Minecraft.
        java.srcDir("../common/src/main/java")
        resources.srcDir("../common/src/main/resources")
    }
    test {
        // The shared half's tests. They need no loader: the wire protocol and the item identity
        // rules are plain Java, and the rest runs against the game's own classes, which Loom
        // puts on the test classpath. They live here rather than in the NeoForge module only
        // because one copy of them is enough; both targets run them (-PmcTarget).
        java.srcDir("../common/src/test/java")
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$mc")
    // No `mappings(...)` line, deliberately. Minecraft has shipped unobfuscated since the
    // 1.21.11 snapshots: there is no client_mappings download to fetch any more. The game
    // already has real names, which is also why the shared sources compile unchanged against
    // NeoForge's copy of it.
    // Plain configurations, not modImplementation/modCompileOnly: those exist only to remap a
    // dependency into the development mappings, and Loom does not create them at all when there
    // is no obfuscation to undo. Mod jars are now ordinary jars.
    implementation("net.fabricmc:fabric-loader:$fabricLoader")
    implementation("net.fabricmc.fabric-api:fabric-api:$fabricApi")

    // Compile against JEI's loader-agnostic API; run against the full Fabric jar.
    compileOnly("mezz.jei:jei-$mc-common-api:$jei")
    compileOnly("mezz.jei:jei-$mc-fabric-api:$jei")
    runtimeOnly("mezz.jei:jei-$mc-fabric:$jei")

    // The tests also run the few places that lean on the pinned JEI build against that build's
    // own classes (its subtype registration, its crafting category): compile against the full
    // jar, which is already on the test runtime classpath through runtimeOnly above.
    testCompileOnly("mezz.jei:jei-$mc-common-api:$jei")
    testCompileOnly("mezz.jei:jei-$mc-fabric:$jei")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

// The default client and server run configurations are left as Loom generates them: this is a
// client mod, but a dev server run costs nothing and one less bit of build DSL can break.
