// This mod's own build logic, applied to every target after its build.<toolchain>.gradle.kts. The other build files
// (build.*.gradle.kts, buildSrc/, settings.gradle.kts, stonecutter.gradle.kts) belong to the template and are replaced
// by a template sync (dev/template.json), so anything only this mod needs goes here or in the gradle.properties files.
//
// Most dependencies on other mods need no code: list maven coordinates in versions/<target>/gradle.properties as
// deps.compile_mods (compile against), deps.dev_mods (present in runClient / runServer and the playtests) and
// deps.dev_mods_client (runClient only: client-only mods such as Sodium).
//
// Loader plugins have no typed accessors in this file, so name configurations as strings; `t` knows the right ones.

val t = extra["target"] as ModTarget

// Examples:
//
// repositories {
//     maven("https://maven.sample.org/releases") { name = "Sample" }
// }
//
// dependencies {
//     // a library shipped inside the jar (jar-in-jar) on every target
//     "implementation"("org.sample:library:1.0")
//     t.includeConfiguration("org.sample:library:1.0")
//
//     // only some targets: t.loader ("fabric", "neoforge", "forge"), t.mc, t.matches(">=1.21 <26.1"), t.optional("deps.x")
//     // Fabric API (the template does everything with mixins): add deps.fabric_api to every Fabric target's
//     // versions/<target>/gradle.properties and "fabric-api": "*" to fabric.mod.json "depends"
//     if (t.loader == "fabric") {
//         t.modConfiguration("implementation")("net.fabricmc.fabric-api:fabric-api:${t.prop("deps.fabric_api")}")
//     }
// }

// The lowest Fabric API each Fabric target accepts (deps.fabric_api_min in its gradle.properties); "*" without one
t.optional("deps.fabric_api_min")?.let { min ->
    tasks.named<ProcessResources>("processResources") {
        inputs.property("fabric_api_min", min)
        filesMatching("fabric.mod.json") {
            filter { line -> line.replace("\"fabric-api\": \"*\"", "\"fabric-api\": \">=$min\"") }
        }
    }
}

// Shaders are written for 26.4 (`#include`); older versions import with `#moj_import`. The relief and tree shaders use
// 26.4's push constants and are only used there.
if (t.matches("<26.4")) {
    tasks.named<ProcessResources>("processResources") {
        filesMatching(listOf("assets/*/shaders/**/*.vsh", "assets/*/shaders/**/*.fsh", "assets/*/shaders/**/*.glsl")) {
            filter { line -> line.replace("#include <", "#moj_import <") }
        }
        exclude("assets/*/shaders/core/map_relief.vsh", "assets/*/shaders/core/map_trees.vsh")
    }
}

// Before 1.21.6 the map draws with the older shader instances: its shaders are rewritten for them here (plain uniforms
// instead of uniform blocks, GLSL 150, names matched by name instead of location) under the minecraft namespace, where
// those versions look for core shaders, with the json each one needs.
if (t.matches("<1.21.6")) {
    dependencies { "compileOnly"("org.jspecify:jspecify:1.0.0") }
    val legacyShaders = layout.buildDirectory.dir("generated/legacyShaders")
    val makeLegacyShaders = tasks.register("legacyShaders") {
        val src = rootProject.file("src/main/resources/assets/landsyn/shaders")
        inputs.dir(src)
        outputs.dir(legacyShaders)
        doLast {
            val out = legacyShaders.get().asFile.resolve("assets/minecraft/shaders")
            out.deleteRecursively()
            fun convert(text: String): String = text.lines().mapNotNull { line ->
                when {
                    line.startsWith("#version") -> "#version 150"
                    line.startsWith("#extension GL_ARB_separate_shader_objects") -> null
                    line == "#include <minecraft:dynamictransforms.glsl>" -> "uniform mat4 ModelViewMat;\nuniform vec4 ColorModulator;"
                    line == "#include <minecraft:projection.glsl>" -> "uniform mat4 ProjMat;"
                    line == "#include <minecraft:globals.glsl>" -> "uniform vec2 ScreenSize;\nuniform float GameTime;"
                    line.startsWith("#include <landsyn:") -> "#moj_import <landsyn_" + line.substringAfter("#include <landsyn:")
                    else -> line.replace(Regex("""layout\(location = \d+\) """), "")
                }
            }.joinToString("\n")
            src.resolve("include").listFiles()!!.forEach { f ->
                out.resolve("include/landsyn_${f.name}").apply { parentFile.mkdirs() }.writeText(convert(f.readText()))
            }
            out.resolve("core").mkdirs()
            out.resolve("core/landsyn_map.vsh").writeText(convert(src.resolve("core/map.vsh").readText()))
            for (name in listOf("paper", "terrain", "marks", "veil")) {
                out.resolve("core/landsyn_map_$name.fsh").writeText(convert(src.resolve("core/map_$name.fsh").readText()))
                val samplers = (if (name == "terrain") listOf("Sampler0", "Sampler1", "Sampler2") else listOf("Sampler2"))
                    .joinToString(", ") { "{ \"name\": \"$it\" }" }
                out.resolve("core/landsyn_map_$name.json").writeText("""
                    {
                      "vertex": "landsyn_map",
                      "fragment": "landsyn_map_$name",
                      "blend": { "func": "add", "srcrgb": "srcalpha", "dstrgb": "1-srcalpha", "srcalpha": "1", "dstalpha": "1-srcalpha" },
                      "attributes": [ "Position", "Color", "UV0", "UV1", "UV2", "Normal" ],
                      "samplers": [ $samplers ],
                      "uniforms": [
                        { "name": "ModelViewMat", "type": "matrix4x4", "count": 16, "values": [ 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0 ] },
                        { "name": "ProjMat", "type": "matrix4x4", "count": 16, "values": [ 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0 ] },
                        { "name": "ColorModulator", "type": "float", "count": 4, "values": [ 1.0, 1.0, 1.0, 1.0 ] },
                        { "name": "ScreenSize", "type": "float", "count": 2, "values": [ 1.0, 1.0 ] },
                        { "name": "GameTime", "type": "float", "count": 1, "values": [ 0.0 ] }
                      ]
                    }
                """.trimIndent())
            }
        }
    }
    tasks.named<ProcessResources>("processResources") {
        dependsOn(makeLegacyShaders)
        from(legacyShaders)
        exclude("assets/landsyn/shaders/**")
    }
}

// Shader playtests (dev/playtest/shaders.py) on Forge 1.20.1 run with Embeddium and Oculus: -Pshader.mods=true. The other
// loaders get Sodium and Iris as jars in run/mods.
if (t.loader == "forge" && providers.gradleProperty("shader.mods").orNull == "true") {
    dependencies {
        "modRuntimeOnly"("maven.modrinth:embeddium:0.3.31+mc1.20.1")
        "modRuntimeOnly"("maven.modrinth:oculus:1.20.1-1.8.0")
    }
}

// gradle.properties is read as Latin-1: a name with letters outside ASCII must be written there as \u escapes
// (mod.name=Lands\u00fdn), or the metadata gets it twice encoded ("LandsÃ½n"). This stops such a build.
tasks.named("processResources") {
    doLast {
        val bad = outputs.files.asFileTree.matching {
            include("fabric.mod.json", "META-INF/mods.toml", "META-INF/neoforge.mods.toml", "pack.mcmeta")
        }.filter { it.readText(Charsets.UTF_8).contains(Regex("[\u00C2\u00C3][\u0080-\u00BF]")) }
        if (!bad.isEmpty) throw GradleException("twice-encoded text in ${bad.files.map { it.name }}: write non-ASCII letters in gradle.properties as \\u escapes")
    }
}

// the GPL text the LGPL in LICENSE builds on goes in every jar beside it
tasks.named("jar", Jar::class.java).configure { from(rootProject.file("COPYING")) }
