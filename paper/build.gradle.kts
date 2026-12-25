plugins { id("com.android.library"); id("org.jetbrains.kotlin.plugin.serialization") }
val emulator = project.hasProperty("emu")
android {
    namespace = "ly.emad.matn.paper"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    ndkVersion = "27.3.13750724"
    defaultConfig {
        minSdk = 29
        consumerProguardFiles("consumer.pro")
        ndk { abiFilters += if (emulator) "x86_64" else "arm64-v8a" }
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_static", "-DCMAKE_BUILD_TYPE=Release") } }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    api(project(":model"))
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
