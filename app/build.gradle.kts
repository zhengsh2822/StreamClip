import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 签名密码不入库：优先读 local.properties（已被 .gitignore 排除），
// 其次读环境变量 KEY_STORE_PASSWORD（build.sh 用同一套约定）。
val signingProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val storePasswordValue = signingProps.getProperty("STREAMCLIP_STORE_PASSWORD")
    ?: System.getenv("KEY_STORE_PASSWORD")
    ?: ""
val keyAliasValue = signingProps.getProperty("STREAMCLIP_KEY_ALIAS") ?: "streamclip"

android {
    namespace = "com.pisces312.streamclip"
    compileSdk = 36

    defaultConfig {
        // 本地定制分支的包名：与上游 com.pisces312.streamclip 不同，
        // 因此可以和原版同时安装、各自保留数据（SharedPreferences / 输出目录互不干扰）。
        // namespace 仍沿用上游，避免改动全部源码包路径。
        applicationId = "com.zhengsh2822.streamclip"
        minSdk = 26
        targetSdk = 36
        versionCode = 19
        versionName = "2.4.1"
    }

    signingConfigs {
        create("release") {
            // 发布签名：keystore/streamclip-release.keystore
            // 密码从 local.properties 的 STREAMCLIP_STORE_PASSWORD 读取（本机配置，不入库）
            storeFile = file("../keystore/streamclip-release.keystore")
            storePassword = storePasswordValue
            keyAlias = keyAliasValue
            keyPassword = storePasswordValue
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = project.findProperty("enableMinify")?.toString()?.toBoolean() ?: true
            isShrinkResources = project.findProperty("enableShrinkResources")?.toString()?.toBoolean() ?: true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("full") {
            dimension = "distribution"
            buildConfigField("String", "DISTRIBUTION", "\"full\"")
        }
        create("github") {
            dimension = "distribution"
            buildConfigField("String", "DISTRIBUTION", "\"github\"")
        }
        create("store") {
            dimension = "distribution"
            buildConfigField("String", "DISTRIBUTION", "\"store\"")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    testOptions {
        // Mp4RotationUtils 等日志走 LogCollector（android.util.Log），host JVM 单测需默认返回值；
        // AGP 9.5 的 Compose Preview 任务要求单测包含 Android 资源
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Jetpack Compose（与 BandPilot / qinglong_app_Android 已验证版本组合一致）
    val composeVersion = "1.8.3"
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui:$composeVersion")
    implementation("androidx.compose.ui:ui-graphics:$composeVersion")
    implementation("androidx.compose.ui:ui-tooling-preview:$composeVersion")
    implementation("androidx.compose.foundation:foundation:$composeVersion")
    implementation("androidx.compose.animation:animation:$composeVersion")
    implementation("androidx.compose.material3:material3:1.3.2")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    // 可打断弹簧动效引擎（SpringAnimation，速度继承）
    implementation("androidx.dynamicanimation:dynamicanimation:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    
    // FFmpeg Kit Next 9.0.2 (自编译 ffmpeg-kit-next fork，FFmpeg n9.0.2 + x264/x265/lame/libiconv + MediaCodec)
    // 回退：改回 files("libs/ffmpeg-kit-8.1.aar") 并删除下一行 smart-exception 依赖
    implementation(files("libs/ffmpeg-kit-next-9.0.2-arm64.aar"))
    // smart-exception-java 是 ffmpeg-kit-next 9.0.2 的运行期依赖
    implementation("com.arthenica:smart-exception-java:0.2.1")

    // Media3 for video preview
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    implementation("androidx.media3:media3-common:1.6.1")
    
    // DocumentFile for SAF
    implementation("androidx.documentfile:documentfile:1.0.1")

    // VideoCompressor native dependencies
    implementation(files("libs/isoparser-1.0.6.jar"))
    implementation(files("libs/aspectjrt-1.7.3.jar"))

    // Host JVM 单测（对齐上游 v2.4.1）
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
}

// ===================== i18n 守卫 =====================
//
// 目的：把「补翻译」从靠人眼变成靠机器拦截，防止硬编码中文再次堆积。
// 规则（任一不满足即中断构建）：
//   1) res/values/strings.xml 与 res/values-en/strings.xml 的键集合完全一致；
//   2) res/layout/*.xml 的 text / hint / title / lcLabel / lcHint 不含中文；
//   3) java/**/*.kt 的字符串字面量不含中文（内部日志文件在白名单内）。
//
// 新增文案流程（3 步）：
//   1) res/values/strings.xml 加中文键（前缀：common_ / module_ / tab_ / 功能名_ / dialog_ / donate_ / about_
//      / status_ / error_ / toast_ / settings_）；
//   2) res/values-en/strings.xml 加同名英文键（键集合必须完全一致）；
//   3) 布局用 @string/xxx，代码用 getString(R.string.xxx, args)。
// 面向用户的文案禁止写死；纯内部日志文件加入 i18nAllowList。

val checkI18n = tasks.register("checkI18n") {
    group = "verification"
    description = "校验中英文资源键一致、布局与代码无硬编码中文"

    // 关键：目录与白名单必须作为**配置阶段求值的局部变量**捕获进 doLast。
    // 若在 doLast 里直接读脚本级属性（如 layout.xxx），会捕获整个 Gradle 脚本对象，
    // 配置缓存会报 "cannot serialize Gradle script object references" 而构建失败。
    val resDir = layout.projectDirectory.dir("src/main/res").asFile
    val srcDir = layout.projectDirectory.dir("src/main/java").asFile
    val allowList = setOf("LogCollector.kt")

    inputs.dir(resDir)
    inputs.dir(srcDir)
    doLast {
        val cjk = Regex("[\\u4e00-\\u9fff]")
        val errors = mutableListOf<String>()

        fun stringKeys(file: File): Set<String> {
            if (!file.exists()) return emptySet()
            return Regex("<string name=\"([^\"]+)\"")
                .findAll(file.readText())
                .map { it.groupValues[1] }
                .toSet()
        }

        val zh = stringKeys(File(resDir, "values/strings.xml"))
        val en = stringKeys(File(resDir, "values-en/strings.xml"))
        (zh - en).sorted().forEach { errors += "[英文缺失] $it" }
        (en - zh).sorted().forEach { errors += "[中文缺失] $it" }

        val attrRegex = Regex(
            "(android:text|android:hint|android:title|app:lcLabel|app:lcHint)=\"([^\"]*)\""
        )
        File(resDir, "layout").listFiles()
            ?.filter { it.isFile && it.name.endsWith(".xml") }
            ?.forEach { f ->
                val body = f.readText().replace(Regex("<!--[\\s\\S]*?-->"), "")
                attrRegex.findAll(body).forEach { m ->
                    if (cjk.containsMatchIn(m.groupValues[2])) {
                        errors += "[布局硬编码] ${f.name}: ${m.groupValues[2].take(24)}"
                    }
                }
            }

        val stringLiteral = Regex("\"([^\"\\\\]*(?:\\\\.[^\"\\\\]*)*)\"")
        srcDir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") && it.name !in allowList }
            .forEach { f ->
                // 先剥掉块注释（含 KDoc），再逐行剥掉行注释，避免注释里的中文误报
                val body = f.readText().replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
                body.lines().forEachIndexed { index, line ->
                    val code = line.substringBefore("//")
                    if (stringLiteral.findAll(code).any { cjk.containsMatchIn(it.groupValues[1]) }) {
                        errors += "[代码硬编码] ${f.name}:${index + 1} ${code.trim().take(60)}"
                    }
                }
            }

        if (errors.isNotEmpty()) {
            throw GradleException(
                "i18n 校验失败（${errors.size} 处），请补齐资源或改用 getString：\n" +
                    errors.joinToString("\n")
            )
        }
    }
}

tasks.named("preBuild") { dependsOn(checkI18n) }

// ===================== 字号守卫 =====================
//
// 字号唯一来源是 res/values/dimens.xml 的 5 档 Token：
//   text_title(24) / text_display(20) / text_section(18) / text_body(16) / text_caption(12)
//
// 规则：布局禁止写 `android:textSize="18sp"`（必须 @dimen/text_*），
// Kotlin 禁止 `textSize = 18f` / `setTextSize(..., 18f)`（必须 context.textSizeSp(R.dimen.*)）。
// 历史问题：同一语义"主按钮"在元数据页 18sp、在音频页 16sp，视觉层级直接失效。

val checkTypography = tasks.register("checkTypography") {
    group = "verification"
    description = "校验字号统一走 @dimen/text_* Token，禁止布局/代码写数字字号"

    val resDir = layout.projectDirectory.dir("src/main/res").asFile
    val srcDir = layout.projectDirectory.dir("src/main/java").asFile

    inputs.dir(resDir)
    inputs.dir(srcDir)
    doLast {
        val errors = mutableListOf<String>()

        val rawSize = Regex("android:textSize=\"\\s*\\d+(\\.\\d+)?sp")
        File(resDir, "layout").listFiles()
            ?.filter { it.isFile && it.name.endsWith(".xml") }
            ?.forEach { f ->
                f.readLines().forEachIndexed { index, line ->
                    if (rawSize.containsMatchIn(line)) {
                        errors += "[布局数字字号] ${f.name}:${index + 1} ${line.trim()}"
                    }
                }
            }

        val codeSize = Regex("textSize\\s*=\\s*\\d|setTextSize\\([^)]*\\d+(\\.\\d+)?f")
        // Compose：禁止 fontSize = 18.sp 这类数字字号字面量，必须走 LcTheme.typography.*（Token 读取 @dimen/text_*）
        val composeSize = Regex("fontSize\\s*=\\s*\\d+(\\.\\d+)?\\.sp")
        srcDir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .forEach { f ->
                val body = f.readText().replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
                body.lines().forEachIndexed { index, line ->
                    val code = line.substringBefore("//")
                    if (codeSize.containsMatchIn(code)) {
                        errors += "[代码数字字号] ${f.name}:${index + 1} ${code.trim().take(60)}"
                    }
                    if (composeSize.containsMatchIn(code)) {
                        errors += "[Compose数字字号] ${f.name}:${index + 1} ${code.trim().take(60)}"
                    }
                }
            }

        if (errors.isNotEmpty()) {
            throw GradleException(
                "字号校验失败（${errors.size} 处），请改用 @dimen/text_* / context.textSizeSp：\n" +
                    errors.joinToString("\n")
            )
        }
    }
}

tasks.named("preBuild") { dependsOn(checkTypography) }

// ===================== 配色守卫（Compose） =====================
//
// 颜色唯一来源是 res/values/colors.xml + values-night/colors.xml 的 lc_* Token。
// 规则：Compose 代码禁止 `Color(0x...)` 字面量，必须走 `LcTheme.colors.*`。
// 白名单：com/kyant/ 为原样拷入的 AndroidLiquidGlass 底座（第三方原版源码，不动）。

val checkColors = tasks.register("checkColors") {
    group = "verification"
    description = "校验 Compose 代码不写死颜色字面量，统一走 LcTheme.colors"

    val srcDir = layout.projectDirectory.dir("src/main/java").asFile
    inputs.dir(srcDir)
    doLast {
        val errors = mutableListOf<String>()
        val colorLiteral = Regex("Color\\(\\s*0x")
        srcDir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .filter { !it.invariantSeparatorsPath.contains("/com/kyant/") }
            .forEach { f ->
                val body = f.readText().replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
                body.lines().forEachIndexed { index, line ->
                    val code = line.substringBefore("//")
                    if (colorLiteral.containsMatchIn(code)) {
                        errors += "[颜色硬编码] ${f.name}:${index + 1} ${code.trim().take(60)}"
                    }
                }
            }
        if (errors.isNotEmpty()) {
            throw GradleException(
                "配色校验失败（${errors.size} 处），请改用 LcTheme.colors.*（@color/lc_*）：\n" +
                    errors.joinToString("\n")
            )
        }
    }
}

tasks.named("preBuild") { dependsOn(checkColors) }
