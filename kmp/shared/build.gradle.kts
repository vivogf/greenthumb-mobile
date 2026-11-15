plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKmpLibrary)
    // KSP после android-таргета: конфигурации kspAndroid / kspJvm (Room 2.8.5).
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    android {
        namespace = "site.xmpp.greenthumb.shared"
        // CMP 1.12.0 (androidx-маппировка compose-артефактов) требует compileSdk 37;
        // пины из architecture.md §4 не трогаем — подстраивается только compileSdk.
        compileSdk = 37
        minSdk = 24
        // Обработка android-ресурсов/ассетов ВЫКЛЮЧЕНА по умолчанию в новом
        // KMP-library-плагине (AGP 9). Без неё у вариантов нет assets-пайплайна:
        // compose-плагин не может привязать copyAndroidMainComposeResourcesToAndroidAssets
        // к variant.sources.assets → .cvr-блоб не попадает в APK → краш
        // MissingResourceException при первом обращении к строкам (CMP-9547).
        androidResources {
            enable = true
        }
    }

    jvm()

    // iOS (architecture §2): статический фреймворк Shared — Xcode-проект kmp/iosApp
    // встраивает его через embedAndSignAppleFrameworkForXcode; Swift: `import Shared`.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            binaryOption("bundleId", "site.xmpp.greenthumb.shared")
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.composeRuntime)
            api(libs.composeFoundation)
            api(libs.composeUi)
            api(libs.composeMaterial3)
            api(libs.kotlinxSerializationJson)
            implementation(libs.kotlinxCoroutinesCore)
            implementation(libs.ktorClientCore)
            implementation(libs.ktorClientContentNegotiation)
            implementation(libs.ktorClientLogging)
            implementation(libs.ktorSerializationKotlinxJson)
            // DataStore: SecureStore (шифротекст) + AppSettings (Stage 3, architecture.md §6).
            implementation(libs.datastorePreferencesCore)
            // Room 2.8.5 + sqlite-bundled 2.7.1 (architecture.md §4, §7). Не room3.
            implementation(libs.roomRuntime)
            implementation(libs.sqliteBundled)
            // Даты полива и баннер «обновлено в HH:mm» (локальный день, не UTC).
            implementation(libs.kotlinxDatetime)
            // Навигация Stage 6 (architecture.md §9): org.jetbrains.androidx.navigation 2.9.2.
            implementation(libs.navigationCompose)
            // Compose Resources (Stage 6 п.4): строки strings.xml en + values-ru,
            // генерация Res-класса. Без явной зависимости generateResClass=auto
            // не генерирует Res вовсе.
            implementation(compose.components.resources)
            // Coil 3 (запинен миссией): data-URI фото на экране деталей
            // (Stage 7 п.6, шапка). Keyer кэша — m8-coil-keyer.
            implementation(libs.coilCompose)
            // https photos (R2) through the ApiClient Ktor client — core/network/Images.kt.
            implementation(libs.coilNetworkKtor3)
        }
        androidMain.dependencies {
            implementation(libs.ktorClientOkhttp)
            // ActivityResultRegistry + runtime-разрешения пикера фото
            // (Stage 8 п.1: PickVisualMedia/TakePicture/RequestPermission).
            // Версия = существующий пин activityCompose 1.13.0, новых пинов нет.
            implementation(libs.androidxActivity)
            // Firebase Messaging (M9 push-android): токен + сервис перехвата
            // форграунд-пушей. Версию задаёт BoM (пин «актуальный BoM»,
            // architecture.md §4); сам actual — PushTokens.android.kt.
            // project.dependencies.platform: шорткат platform() в KMP-скоупе
            // зависимостей не резолвится.
            implementation(project.dependencies.platform(libs.firebaseBom))
            implementation(libs.firebaseMessaging)
            // Recovery key in Google Password Manager (architecture §5.3):
            // play-services-auth is the provider bridge for API 33 and lower.
            implementation(libs.androidxCredentials)
            implementation(libs.androidxCredentialsPlayServicesAuth)
            // ZXing is JVM-only, so the QR encoder is an androidMain/jvmMain actual.
            implementation(libs.zxingCore)
            // Firebase Remote Config (M12 kill-switch, Stage 12 п.1): параметр
            // min_supported_build. Версию задаёт та же BoM (architecture.md §4);
            // сам actual — RemoteKillSwitch.android.kt.
            implementation(libs.firebaseConfig)
            // datastore-core-android: PreferenceDataStoreFactory доступна на androidMain
            // (транзитивная через datastore-preferences-core не всегда поднимает
            // android-вариант в KMP-своде).
            implementation(libs.datastorePreferencesCore)
            // In-app camera (M11, CameraCapture.android.kt): live preview + ImageCapture.
            implementation(libs.cameraCore)
            implementation(libs.cameraCamera2)
            implementation(libs.cameraLifecycle)
            implementation(libs.cameraCompose)
        }
        jvmMain.dependencies {
            implementation(libs.ktorClientCio)
            implementation(libs.zxingCore)
            // datastore-core-okio-jvm: PreferenceDataStoreFactory на jvmMain
            // (та же логика, что и в androidMain).
            implementation(libs.datastorePreferencesCore)
        }
        iosMain.dependencies {
            // Ktor Darwin engine (NSURLSession) at the existing Ktor pin.
            implementation(libs.ktorClientDarwin)
        }
        iosTest.dependencies {
            implementation(libs.kotlinTest)
            implementation(libs.kotlinxCoroutinesTest)
        }
        jvmTest.dependencies {
            implementation(libs.ktorClientMock)
            implementation(libs.kotlinxCoroutinesTest)
            implementation(libs.kotlinTest)
            // Compose UI-тест на desktop-таргете (VAL-DS-003: pointer down → pressed → up → idle
            // у PrimaryButton). Версия = CMP-пин, без повышения.
            implementation(libs.composeUiTestJunit4)
            // Skia-рантайм для UI-теста: runDesktopComposeUiTest рендерит offscreen и без него
            // падает LibraryLoadException (нет skiko-нативов текущей ОС). Версия = плагин CMP.
            implementation(compose.desktop.currentOs)
            // jvmTest компилирует отдельный source set: без явной datastore-зависимости
            // actual-класс jvmMain не виден из теста (нет транзитивности через jvmTest).
            implementation(libs.datastorePreferencesCore)
            // Явно, как datastore выше: jvmTest видит Room-типы и sqlite-bundled.
            implementation(libs.roomRuntime)
            implementation(libs.sqliteBundled)
            // QrCodeTest decodes with ZXing QRCodeReader.
            implementation(libs.zxingCore)
        }
    }
}

// Компилятор Room — только KSP-конфигурации таргетов (не commonMain).
// iOS-таргеты тоже: KSP генерирует их actual GreenThumbDbConstructor.
dependencies {
    add("kspAndroid", libs.roomCompiler)
    add("kspJvm", libs.roomCompiler)
    add("kspIosArm64", libs.roomCompiler)
    add("kspIosSimulatorArm64", libs.roomCompiler)
}

// iOS unit tests run on the simulator named by GT_IOS_SIM_UDID (check-ios.sh sets it and boots it).
// They run inside the booted simulator, not `simctl spawn --standalone`: a standalone process has no
// Metal device, so CoreImage (the QR encoder and CIDetector in QrCodeIosTest) cannot create a context.
// Without the variable the Kotlin plugin picks its own default simulator in standalone mode.
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
    providers.environmentVariable("GT_IOS_SIM_UDID").orNull?.takeIf { it.isNotBlank() }?.let { udid ->
        device.set(udid)
        standalone.set(false)
    }
}

// Экспорт схемы для будущих миграций. Миграции только добавляют, никогда не удаляют данные.
room {
    schemaDirectory("$projectDir/schemas")
}

// Пакет генерируемого Res-класса (Stage 6 п.4). Дефолт — «{group}.{module}.generated.resources» —
// при пустой group даёт невалидное имя, поэтому фиксируем явно. Res остаётся internal:
// потребители строк — только composables этого модуля (ui.nav, ui.screens).
compose.resources {
    packageOfResClass = "site.xmpp.greenthumb.ui.res"
}
