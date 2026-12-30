plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.neutts.studio"
    compileSdk = 35
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.neutts.studio"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildFeatures {
        prefab = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

val lameAar by configurations.creating {
    isTransitive = false
}

dependencies {
    implementation(files("libs/neutts.aar"))
    add(lameAar.name, "net.qiujuer.lame:lame:1.0.0")
    implementation("com.github.k2-fsa:sherpa-onnx:v2.0.4")
    implementation("org.apache.commons:commons-compress:1.27.1")

    testImplementation("junit:junit:4.13.2")
}

val extractLameNative by tasks.registering(Sync::class) {
    val aar = lameAar.singleFile
    from(zipTree(aar)) {
        include("jni/arm64-v8a/libmp3lame-lib.so")
        eachFile {
            path = name
        }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("generated/lameJniLibs/arm64-v8a"))
}

android.sourceSets.getByName("main").jniLibs.srcDir(
    layout.buildDirectory.dir("generated/lameJniLibs")
)

tasks.named("preBuild").configure {
    dependsOn(extractLameNative)
}
