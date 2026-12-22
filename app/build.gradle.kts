import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

plugins {
    id("com.android.application")
}

abstract class GenerateZhDictTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val dictFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val inputFile = dictFile.get().asFile
        @Suppress("UNCHECKED_CAST")
        val root = JsonSlurper().parse(inputFile, "UTF-8") as Map<String, Any>
        @Suppress("UNCHECKED_CAST")
        val meta = root["meta"] as Map<String, Any>
        @Suppress("UNCHECKED_CAST")
        val strings = root["strings"] as Map<String, Map<String, String>>
        @Suppress("UNCHECKED_CAST")
        val plurals = root["plurals"] as Map<String, Map<String, Any>>

        // Preferred canonical fallback choices for genuine multi-context ties
        val canonicalOverrides = mapOf(
            "Back" to "返回",
            "Connect" to "连接",
            "Done" to "完成",
            "Preview" to "预览"
        )

        val enFreq = linkedMapOf<String, MutableMap<String, Int>>()
        for ((_, entry) in strings.toSortedMap()) {
            val en = entry["en"] ?: continue
            val zh = entry["zh"] ?: continue
            val counts = enFreq.getOrPut(en) { linkedMapOf() }
            counts[zh] = (counts[zh] ?: 0) + 1
        }
        val enFallbackStrings = linkedMapOf<String, String>()
        for ((en, counts) in enFreq) {
            val preferred = canonicalOverrides[en]
            val best = if (preferred != null && counts.containsKey(preferred)) {
                preferred
            } else {
                counts.entries
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                    .firstOrNull()?.key ?: continue
            }
            enFallbackStrings[en] = best
        }

        val pluralEnFallback = linkedMapOf<String, String>()
        for ((_, entry) in plurals.toSortedMap()) {
            @Suppress("UNCHECKED_CAST")
            val enForms = entry["en"] as? List<String> ?: emptyList()
            val zh = entry["zh"] as? String ?: continue
            for (form in enForms) {
                pluralEnFallback.putIfAbsent(form, zh)
            }
        }

        val pkgDir = File(outputDir.get().asFile, "com/antigravity/zh")
        pkgDir.mkdirs()
        val outFile = File(pkgDir, "GeneratedZhDict.java")

        val stringList = strings.toSortedMap().entries.toList()
        val enFallbackList = enFallbackStrings.entries.toList()
        val pluralList = plurals.toSortedMap().entries.toList()
        val pluralEnList = pluralEnFallback.entries.toList()

        val chunkSize = 150
        val stringChunks = stringList.chunked(chunkSize)
        val enChunks = enFallbackList.chunked(chunkSize)

        val sb = StringBuilder(256 * 1024)
        sb.appendLine("package com.antigravity.zh;")
        sb.appendLine()
        sb.appendLine("import java.util.HashMap;")
        sb.appendLine("import java.util.Map;")
        sb.appendLine()
        sb.appendLine("/** Auto-generated from dict/zh_cn_dict.json by GenerateZhDictTask. */")
        sb.appendLine("public final class GeneratedZhDict {")
        sb.appendLine("    public static final String TARGET_PACKAGE = \"${escapeJava(meta["targetPackage"].toString())}\";")
        sb.appendLine("    public static final String SOURCE_VERSION = \"${escapeJava(meta["sourceVersion"].toString())}\";")
        sb.appendLine("    public static final int STRINGS_COUNT = ${stringList.size};")
        sb.appendLine("    public static final int PLURALS_COUNT = ${pluralList.size};")
        sb.appendLine("    public static final int EN_FALLBACK_COUNT = ${enFallbackList.size};")
        sb.appendLine()
        sb.appendLine("    private GeneratedZhDict() {}")
        sb.appendLine()
        sb.appendLine("    public static Map<String, String> buildStringsByKey() {")
        sb.appendLine("        HashMap<String, String> m = new HashMap<>(${(stringList.size * 4) / 3 + 16});")
        for (idx in stringChunks.indices) {
            sb.appendLine("        fillStringsKey$idx(m);")
        }
        sb.appendLine("        return m;")
        sb.appendLine("    }")
        sb.appendLine()
        sb.appendLine("    public static Map<String, String> buildStringsByEn() {")
        sb.appendLine("        HashMap<String, String> m = new HashMap<>(${(enFallbackList.size * 4) / 3 + 16});")
        for (idx in enChunks.indices) {
            sb.appendLine("        fillStringsEn$idx(m);")
        }
        sb.appendLine("        return m;")
        sb.appendLine("    }")
        sb.appendLine()
        sb.appendLine("    public static Map<String, String> buildPluralsByKey() {")
        sb.appendLine("        HashMap<String, String> m = new HashMap<>(${(pluralList.size * 4) / 3 + 8});")
        for ((k, entry) in pluralList) {
            val zh = entry["zh"] as String
            sb.appendLine("        m.put(\"${escapeJava(k)}\", \"${escapeJava(zh)}\");")
        }
        sb.appendLine("        return m;")
        sb.appendLine("    }")
        sb.appendLine()
        sb.appendLine("    public static Map<String, String> buildPluralsByEn() {")
        sb.appendLine("        HashMap<String, String> m = new HashMap<>(${(pluralEnList.size * 4) / 3 + 8});")
        for ((en, zh) in pluralEnList) {
            sb.appendLine("        m.put(\"${escapeJava(en)}\", \"${escapeJava(zh)}\");")
        }
        sb.appendLine("        return m;")
        sb.appendLine("    }")

        for ((idx, chunk) in stringChunks.withIndex()) {
            sb.appendLine()
            sb.appendLine("    private static void fillStringsKey$idx(HashMap<String, String> m) {")
            for ((k, entry) in chunk) {
                val zh = entry["zh"] ?: continue
                sb.appendLine("        m.put(\"${escapeJava(k)}\", \"${escapeJava(zh)}\");")
            }
            sb.appendLine("    }")
        }

        for ((idx, chunk) in enChunks.withIndex()) {
            sb.appendLine()
            sb.appendLine("    private static void fillStringsEn$idx(HashMap<String, String> m) {")
            for ((en, zh) in chunk) {
                sb.appendLine("        m.put(\"${escapeJava(en)}\", \"${escapeJava(zh)}\");")
            }
            sb.appendLine("    }")
        }

        sb.appendLine("}")
        outFile.writeText(sb.toString(), Charsets.UTF_8)
    }

    private fun escapeJava(input: String): String {
        val sb = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }
}

val runNumber = System.getenv("GITHUB_RUN_NUMBER")
    ?.takeIf { it.isNotBlank() }
    ?.toIntOrNull() ?: 1
val appVersionName = System.getenv("APP_VERSION")?.takeIf { it.isNotBlank() }
    ?: project.property("appVersion").toString()

val releaseKeystoreFile = System.getenv("RELEASE_KEYSTORE_PATH")
    ?.takeIf { it.isNotBlank() }
    ?.let { file(it) }
    ?.takeIf { it.exists() }
    ?: rootProject.file("app/release.p12").takeIf { it.exists() }

val hasReleaseSigning = releaseKeystoreFile != null &&
    !System.getenv("RELEASE_STORE_PASSWORD").isNullOrBlank() &&
    !System.getenv("RELEASE_KEY_ALIAS").isNullOrBlank() &&
    !System.getenv("RELEASE_KEY_PASSWORD").isNullOrBlank()

android {
    namespace = "com.antigravity.zh"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.antigravity.zh"
        minSdk = 26
        targetSdk = 35
        versionCode = runNumber
        versionName = appVersionName
    }

    flavorDimensions += "api"
    productFlavors {
        create("modern") {
            dimension = "api"
            buildConfigField("boolean", "IS_MODERN_API", "true")
            proguardFile("src/modern/proguard-rules.pro")
        }
        create("legacy") {
            dimension = "api"
            versionNameSuffix = "-legacy"
            buildConfigField("boolean", "IS_MODERN_API", "false")
            proguardFile("src/legacy/proguard-rules.pro")
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storeType = "PKCS12"
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            merges += "META-INF/xposed/*"
            excludes += setOf(
                "META-INF/*.kotlin_module",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "kotlin/**/*.kotlin_builtins"
            )
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

androidComponents {
    onVariants { variant ->
        val taskName = "generate${variant.name.replaceFirstChar { it.uppercase() }}ZhDict"
        val taskProvider = tasks.register<GenerateZhDictTask>(taskName) {
            dictFile.set(rootProject.layout.projectDirectory.file("dict/zh_cn_dict.json"))
        }
        variant.sources.java?.addGeneratedSourceDirectory(
            taskProvider,
            GenerateZhDictTask::outputDir
        )
    }
}

dependencies {
    "modernCompileOnly"("io.github.libxposed:api:102.0.0")
    "modernImplementation"("io.github.libxposed:service:102.0.0")

    "legacyCompileOnly"("de.robv.android.xposed:api:82")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
