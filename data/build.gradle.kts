plugins { id("com.android.library"); id("com.google.devtools.ksp") }
android {
    namespace = "ly.emad.matn.data"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
// المخطط يُكتب بأمر منفصل: ./gradlew :data:kspReleaseKotlin -Pschema
if (hasProperty("schema")) ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    api(project(":model"))
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("androidx.room3:room3-runtime:3.0.3"); ksp("androidx.room3:room3-compiler:3.0.3")
    implementation("androidx.sqlite:sqlite-bundled:2.7.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
