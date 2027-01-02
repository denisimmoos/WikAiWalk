import java.io.StringReader
import java.util.Properties
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/** The imprint and the place for reports. The file isn't in the repository, which is public. See docs/ARCHITECTURE.md. */
val legal = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("legal.properties")).asText.orNull?.let { load(StringReader(it)) }
}

android {
    namespace = "app.wikaiwalk"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "app.wikaiwalk"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 179
        versionName = "0.98.2"

        // The reader for names on the map and the translator take 11 MB for each kind of processor. Other phones do without it.
        //noinspection ChromeOsAbiSupport
        ndk.abiFilters += "arm64-v8a"

        for (name in listOf("providerName", "providerAddress", "providerEmail", "providerNumber", "reportAddress", "reportFields", "reportReceipt", "reportReceiver")) {
            val text = legal.getProperty(name).orEmpty().replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            buildConfigField("String", name.replace(Regex("[A-Z]"), "_$0").uppercase(), "\"$text\"")
        }
    }

    // The app is in English. The libraries bring their own texts in about 80 languages.
    androidResources.localeFilters += "en"

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }

    lint {
        // A rule that comes with the logger of MapLibre. The app doesn't use that logger.
        disable += "LogNotTimber"
    }

    buildTypes {
        // For everyday use: without the parts of the libraries that the app never uses.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "shrink.pro")
            // The test key of this computer. A new version with the same key keeps profiles and keys. Issue 22 brings a
            // key that lasts.
            signingConfig = signingConfigs.getByName("debug")
        }
        // "WikAiWalk-test", the same small app under another name. It installs next to the normal one, with its own data.
        create("trial") {
            initWith(getByName("release"))
            applicationIdSuffix = ".test"
            matchingFallbacks += "release"
        }
    }

    packaging {
        // Compresses the code in the APK, also that of the reader, because a file of 40 MB was too large to open from the chat.
        dex.useLegacyPackaging = true
        jniLibs.useLegacyPackaging = true
        // Nothing reads these while the app runs: lists for Kotlin's reflection and for debuggers, licences that the page "Sources and licences" has
        // anyway, and a list of web domains for cookies, which the app never takes.
        resources.excludes += listOf("kotlin/**", "DebugProbesKt.bin", "META-INF/androidx/**/LICENSE.txt", "META-INF/*.version")
    }
    androidResources.ignoreAssetsPatterns += "!PublicSuffixDatabase.list"

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            // Two simulated versions of Android stay in the memory together. Gradle's 512 MB were not enough for a postcard at the end.
            test.maxHeapSize = "1536m"
            test.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            // Robolectric downloads the simulated Android versions by itself, past Gradle's repositories.
            test.systemProperty("robolectric.dependency.repo.url", providers.gradleProperty("mavenCentralMirror").get())
            // Only on request: the pictures of the README. See the skill readme-pictures.
            val pictures = providers.gradleProperty("readmePictures").orNull
            if (pictures == null) test.exclude("**/ReadmePictures*") else test.systemProperty("readmePictures", rootDir.resolve(pictures).path)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(libs.versions.jvmTarget.get())
    }
}

/** For the page "Sources and licences": the texts of the licences, and which libraries are really in the app. */
abstract class CollectLicences : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val texts: ConfigurableFileCollection

    @get:Input
    abstract val libraries: SetProperty<String>

    @get:OutputDirectory
    abstract val folder: DirectoryProperty

    @TaskAction
    fun collect() {
        val target = folder.get().asFile.resolve("licences").apply {
            deleteRecursively()
            mkdirs()
        }
        texts.forEach { it.copyTo(target.resolve(it.name)) }
        target.resolve("libraries.txt").writeText(libraries.get().sorted().joinToString("\n"))
    }
}

androidComponents.onVariants { variant ->
    val task = tasks.register<CollectLicences>("collect${variant.name.replaceFirstChar { it.uppercase() }}Licences") {
        texts.from(rootProject.file("LICENSE"), rootProject.file("docs/brand/font/OFL.txt"), file("licences/maplibre.txt"))
        libraries.set(
            variant.runtimeConfiguration.incoming.artifacts.resolvedArtifacts.map { all ->
                all.mapNotNull { (it.id.componentIdentifier as? ModuleComponentIdentifier)?.run { "$group:$module" } }.toSet()
            },
        )
    }
    variant.sources.assets?.addGeneratedSourceDirectory(task, CollectLicences::folder)
}

dependencies {
    implementation(project(":core"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    // Makes a video of a photo and its sound. Android alone can only do that with much code for each kind of phone.
    implementation(libs.androidx.media3.transformer)
    // Draws the map whose names can be in many languages. The one with OpenGL, because it runs on every phone.
    implementation(libs.maplibre)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.translate)
    implementation(libs.okhttp)
    // The translator and the player bring an old version along, with known security holes.
    constraints {
        implementation(libs.guava)
    }

    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(testFixtures(project(":core")))
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.robolectric)
}
