plugins {
    alias(libs.plugins.animalsniffer)
}

group = "crimera"

val smaliRevision = libs.versions.smali.get()
configurations.configureEach {
    // Piko and morphe-bytecode still request the old coordinates. Use only the Maven Central copies.
    exclude(group = "app.morphe", module = "morphe-patcher")
    exclude(group = "app.morphe", module = "morphe-patches-library")

    // Gradle orders smali's commit hashes as versions, so older transitive revisions can win.
    resolutionStrategy.eachDependency {
        if (requested.group == "com.github.MorpheApp.smali") useVersion(smaliRevision)
    }
}

patches {
    about {
        name = "spookd"
        description = "Morphe patches for Instagram, forked from Piko"
        source = "git@github.com:hawkff/spookd.git"
        author = "hawkff, based on Piko by crimera"
        contact = "na"
        website = "https://github.com/hawkff/spookd"
        license = "GNU General Public License v3.0"
    }
}

dependencies {
    // Patch code runs inside Morphe Manager. The Gummy Bears signature describes that
    // runtime: Android 29 plus D8 backports.
    add("signature", "com.toasttab.android:gummy-bears-api-29:0.17.0@signature")

    // Compile the theme encoder against the revision provided by Morphe Patcher.
    compileOnly("com.github.MorpheApp:ARSCLib:07bc67108b")

    // Used by JsonGenerator.
    implementation(libs.gson)

    implementation(libs.morphe.patches.library)

    // Typed Dalvik emission (https://github.com/piko-org/morphe-bytecode).
    implementation("crimera:morphe-bytecode:0.1.5")

    // Settings DSL and registry injection shared with the other piko patch sets.
    implementation(libs.piko.patches.library)
}

tasks {
    processResources {
        dependsOn(":extensions:instagram:generateRecommendedFlags")
        from(rootProject.file("docs/mappings/recommended_flags")) {
            include("*.json")
            into("instagram/recommended_flags")
        }
        from(rootProject.file("NOTICE"))
        from(rootProject.files("LICENSE", "NOTICE")) {
            into("instagram/browser")
        }
        from(rootProject.file("extensions/instagram/src/main/java/app/morphe/extension/instagram/theme/mcu/LICENSE")) {
            into("licenses/material-color-utilities")
        }
    }

    matching { it.name == "check" || it.name == "buildAndroid" || it.name == "jar" }.configureEach {
        dependsOn("animalsnifferMain")
    }

    register<JavaExec>("checkStringResources") {
        description = "Checks resource strings for invalid formatting"

        dependsOn(compileKotlin)

        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("app.morphe.util.resource.CheckStringKt")
    }

    register<JavaExec>("generatePatchesList") {
        description = "Build patch with patch list"

        dependsOn(build)

        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("app.morphe.util.PatchListGeneratorKt")
    }
}
