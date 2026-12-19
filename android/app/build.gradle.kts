import javax.inject.Inject


plugins {
    id("com.android.application")
}

// The web app is built by sbt (`sbt web/buildSite` → ../site) and shipped inside the APK
// as generated assets under site/, registered through the Variant API below.
abstract class CopyWebApp : DefaultTask() {
    @get:InputDirectory
    abstract val siteDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val fs: FileSystemOperations

    @TaskAction
    fun copy() {
        check(siteDir.file("index.html").get().asFile.exists()) { "Build the web app first: sbt web/buildSite" }
        fs.sync {
            from(siteDir)
            into(outputDir.dir("site"))
        }
    }
}

val copyWebApp = tasks.register<CopyWebApp>("copyWebApp") {
    siteDir.set(rootProject.layout.projectDirectory.dir("../site"))
}

// Release signing comes from environment variables (set from repository secrets in CI).
val keystoreFile = System.getenv("ANDROID_KEYSTORE_FILE")

android {
    namespace = "flashcards.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.udogg.flashvault"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "2.2.0"
    }

    signingConfigs {
        create("release") {
            if (keystoreFile != null) {
                storeFile = file(keystoreFile)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (keystoreFile != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets["main"].apply {
        // reuse the Java envelope reader so the app accepts exactly what desktop and CLI accept
        java.srcDir("../../crypto/src/main/java")
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyWebApp, CopyWebApp::outputDir)
    }
}

dependencies {
    // keep kotlin-stdlib, -jdk7 and -jdk8 (pulled in by AndroidX) on one version
    implementation(platform("org.jetbrains.kotlin:kotlin-bom:2.5.0"))
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.core:core:1.13.1")
}
