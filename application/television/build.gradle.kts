plugins {
    id("vlc.android.library")
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    id("kotlin-parcelize")
    alias(libs.plugins.kotlin.serialization)
}

fun updateBuildConfigLiteral(property: String): String {
    val value = providers.gradleProperty(property).orElse("").get()
    require(value.length <= 2048 && value.none { it.isISOControl() }) { "Invalid $property" }
    return "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
}

android {
    namespace = "org.videolan.television"

    packaging {
        jniLibs {
            pickFirsts += listOf("**/*.so")
        }
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
        dataBinding = true
    }

    testOptions.unitTests.isIncludeAndroidResources = true

    defaultConfig {
        buildConfigField("String", "APP_UPDATE_MIRROR_BASE", updateBuildConfigLiteral("appUpdateMirrorBase"))
        buildConfigField("String", "APP_UPDATE_TEST_BASE", "\"\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        getByName("debug") {
            buildConfigField("String", "APP_UPDATE_TEST_BASE", updateBuildConfigLiteral("appUpdateTestBase"))
        }
        getByName("release") {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        getByName("dev") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
        }
        getByName("vlcBundle")
    }
}

dependencies {
    implementation("com.github.JessYanCoding:AndroidAutoSize:v1.2.1")
    implementation(project(":application:vlc-android"))
    api(project(":application:moviepedia"))
    implementation(libs.tv.lifecycle.runtime.ktx)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    implementation(libs.colorpicker)
    implementation(libs.androidx.leanback)
    implementation(libs.androidx.recyclerview)

    implementation(libs.androidx.activity.ktx)

    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.serialization.json)
    implementation("com.squareup.okhttp3:okhttp:${libs.versions.okhttp.get()}")
    implementation(libs.androidx.palette.ktx)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
}
