plugins { id("com.android.application") }
android {
    namespace = "io.fixture"
    compileSdk = 36
    defaultConfig { minSdk = 31; targetSdk = 36 }
    flavorDimensions += "handler"
    productFlavors {
        create("first") { dimension = "handler"; applicationIdSuffix = ".first" }
        create("second") { dimension = "handler"; applicationIdSuffix = ".second" }
    }
}
