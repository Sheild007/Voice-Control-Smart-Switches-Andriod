plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.smartswicthes"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.smartswicthes"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {

    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    
    // MQTT dependencies - Use a simpler approach without Android service
    implementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5")
    
    // Remove the Android service dependency that causes issues
    // We'll implement MQTT without the service layer
    
    // AndroidX support libraries
    implementation("androidx.legacy:legacy-support-v4:1.0.0")
    implementation("androidx.localbroadcastmanager:localbroadcastmanager:1.1.0")
    
    // Additional UI dependencies
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    
    // Google Live API - WebSocket client
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    
    // JSON parsing for Live API
    implementation("com.google.code.gson:gson:2.10.1")
    
    // Protobuf support for decoding Google Live API messages
    implementation("com.google.protobuf:protobuf-java:3.25.1")
    
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}