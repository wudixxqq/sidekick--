plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.lqb9.sidekicktool"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.lqb9.sidekicktool"
        minSdk = 26
        targetSdk = 36
        versionCode = 24
        versionName = "1.0.4"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
     release {
    signingConfig = signingConfigs.getByName("debug")
    isMinifyEnabled = true
    isShrinkResources = true
    proguardFiles("proguard-rules.pro")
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
            excludes += "**"
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}

androidComponents {
    onVariants(selector().all()) { variant ->
        variant.outputs.forEach { output ->
            output.outputFileName.set("sidekick-tool.apk")
        }
    }
}

dependencies {
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)
    implementation(libs.dexkit)
    testImplementation(libs.junit)
    // Apache-2.0 repackaging of the platform org.json implementation. The unit-test
    // runtime resolves org.json from the mockable android.jar, whose bodies throw
    // "Stub!", which makes the cache and descriptor serialisation untestable.
    // Test-only: never packaged into the APK.
    testImplementation(libs.android.json)
}
