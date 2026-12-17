plugins { id("com.android.application") }
android {
    namespace = "com.jchuang1977.wallgo"
    compileSdk = 36
    defaultConfig { applicationId = "com.jchuang1977.wallgo"; minSdk = 23; targetSdk = 36; versionCode = 1; versionName = "1.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies { implementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5") }
