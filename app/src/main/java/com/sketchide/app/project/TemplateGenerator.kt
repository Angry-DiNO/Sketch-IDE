package com.sketchide.app.project

import java.io.File

/** Bytes of the Gradle wrapper files copied into generated projects. */
class WrapperFiles(val gradlew: ByteArray, val gradlewBat: ByteArray, val jar: ByteArray)

/**
 * Writes a complete, buildable Android project for a [NewProjectSpec].
 * Generated projects use the same Gradle (8.9) and Android Gradle Plugin (8.7.3) as Sketch-IDE
 * itself. The Java template deliberately avoids lambdas so the code stays Java 7-compatible.
 */
object TemplateGenerator {
    const val GRADLE_VERSION = "8.9"
    const val AGP_VERSION = "8.7.3"
    const val KOTLIN_VERSION = "2.0.21"
    const val COMPILE_SDK = 35

    /** Returns the relative paths of all files written. */
    fun generate(dir: File, spec: NewProjectSpec, wrapper: WrapperFiles?, progress: (String) -> Unit = {}): List<String> {
        val files = linkedMapOf<String, String>()
        val kotlin = spec.language == ProjectLanguage.KOTLIN
        val pkgPath = spec.packageName.replace('.', '/')
        val parts = parts(spec)

        progress("Writing Gradle files")
        files["settings.gradle"] = settingsGradle(spec)
        files["build.gradle"] = rootBuildGradle(kotlin)
        files["gradle.properties"] = GRADLE_PROPERTIES
        files["gradle/wrapper/gradle-wrapper.properties"] = wrapperProperties()
        files[".gitignore"] = GITIGNORE
        files["README.md"] = "# ${spec.name}\n\nCreated with Sketch-IDE (${spec.template.label}, ${spec.language.label}).\n\n" +
            "Build: `./gradlew assembleDebug`\n"
        files["app/build.gradle"] = appBuildGradle(spec, kotlin)
        files["app/proguard-rules.pro"] = "# Add project specific ProGuard rules here.\n"

        progress("Writing sources and resources")
        val ext = if (kotlin) "kt" else "java"
        files["app/src/main/AndroidManifest.xml"] = manifest()
        files["app/src/main/java/$pkgPath/MainActivity.$ext"] = if (kotlin) parts.kotlin else parts.java
        files["app/src/main/res/layout/activity_main.xml"] = parts.layout
        files["app/src/main/res/values/strings.xml"] = strings(spec)
        files["app/src/main/res/values/colors.xml"] = COLORS
        files["app/src/main/res/values/themes.xml"] = themes(spec.template)
        files["app/src/main/res/drawable/ic_launcher_foreground.xml"] = LAUNCHER_FOREGROUND
        files["app/src/main/res/mipmap-anydpi/ic_launcher.xml"] = LAUNCHER_LEGACY
        files["app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml"] = LAUNCHER_ADAPTIVE
        if (spec.template == ProjectTemplate.WEBVIEW) {
            files["app/src/main/assets/index.html"] = indexHtml(spec)
        }

        for ((path, content) in files) {
            val f = File(dir, path)
            f.parentFile?.mkdirs()
            f.writeText(content)
        }
        val written = files.keys.toMutableList()
        if (wrapper != null) {
            progress("Adding Gradle wrapper")
            File(dir, "gradlew").apply { writeBytes(wrapper.gradlew); setExecutable(true) }
            File(dir, "gradlew.bat").writeBytes(wrapper.gradlewBat)
            File(dir, "gradle/wrapper/gradle-wrapper.jar").writeBytes(wrapper.jar)
            written += listOf("gradlew", "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar")
        }
        return written
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun settingsGradle(spec: NewProjectSpec) = """
        pluginManagement {
            repositories {
                google()
                mavenCentral()
                gradlePluginPortal()
            }
        }
        dependencyResolutionManagement {
            repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
            repositories {
                google()
                mavenCentral()
            }
        }
        rootProject.name = "${spec.name}"
        include ':app'
    """.trimIndent() + "\n"

    private fun rootBuildGradle(kotlin: Boolean): String {
        val k = if (kotlin) "\n    id 'org.jetbrains.kotlin.android' version '$KOTLIN_VERSION' apply false" else ""
        return "plugins {\n    id 'com.android.application' version '$AGP_VERSION' apply false$k\n}\n"
    }

    private fun appBuildGradle(spec: NewProjectSpec, kotlin: Boolean): String {
        val lines = mutableListOf<String>()
        lines += "plugins {"
        lines += "    id 'com.android.application'"
        if (kotlin) lines += "    id 'org.jetbrains.kotlin.android'"
        lines += "}"
        lines += ""
        lines += "android {"
        lines += "    namespace '${spec.packageName}'"
        lines += "    compileSdk $COMPILE_SDK"
        lines += ""
        lines += "    defaultConfig {"
        lines += "        applicationId '${spec.packageName}'"
        lines += "        minSdk ${spec.minSdk}"
        lines += "        targetSdk ${spec.targetSdk}"
        lines += "        versionCode 1"
        lines += "        versionName '1.0'"
        lines += "    }"
        lines += ""
        lines += "    buildTypes {"
        lines += "        release {"
        lines += "            minifyEnabled false"
        lines += "            proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'), 'proguard-rules.pro'"
        lines += "        }"
        lines += "    }"
        lines += ""
        lines += "    compileOptions {"
        lines += "        sourceCompatibility JavaVersion.VERSION_1_8"
        lines += "        targetCompatibility JavaVersion.VERSION_1_8"
        lines += "    }"
        if (kotlin) {
            lines += ""
            lines += "    kotlinOptions {"
            lines += "        jvmTarget = '1.8'"
            lines += "    }"
        }
        lines += "}"
        lines += ""
        lines += "dependencies {"
        lines += "    implementation 'androidx.appcompat:appcompat:1.7.0'"
        lines += "    implementation 'com.google.android.material:material:1.12.0'"
        lines += "}"
        return lines.joinToString("\n") + "\n"
    }

    private fun wrapperProperties() = """
        distributionBase=GRADLE_USER_HOME
        distributionPath=wrapper/dists
        distributionUrl=https\://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip
        networkTimeout=10000
        zipStoreBase=GRADLE_USER_HOME
        zipStorePath=wrapper/dists
    """.trimIndent() + "\n"

    private fun manifest() = """
        <?xml version="1.0" encoding="utf-8"?>
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">

            <application
                android:allowBackup="true"
                android:icon="@mipmap/ic_launcher"
                android:label="@string/app_name"
                android:supportsRtl="true"
                android:theme="@style/Theme.App">

                <activity
                    android:name=".MainActivity"
                    android:exported="true">
                    <intent-filter>
                        <action android:name="android.intent.action.MAIN" />
                        <category android:name="android.intent.category.LAUNCHER" />
                    </intent-filter>
                </activity>
            </application>

        </manifest>
    """.trimIndent() + "\n"

    private fun strings(spec: NewProjectSpec) = """
        <resources>
            <string name="app_name">${esc(spec.name)}</string>
            <string name="hello_message">Hello, ${esc(spec.name)}!</string>
            <string name="tap_me">Tap me</string>
            <string name="count">Count</string>
            <string name="greet">Greet</string>
            <string name="your_name">Your name</string>
        </resources>
    """.trimIndent() + "\n"

    private fun themes(t: ProjectTemplate): String {
        val parent = if (t == ProjectTemplate.MATERIAL3) "Theme.Material3.DayNight.NoActionBar"
        else "Theme.AppCompat.DayNight.DarkActionBar"
        return "<resources>\n    <style name=\"Theme.App\" parent=\"$parent\" />\n</resources>\n"
    }

    private fun indexHtml(spec: NewProjectSpec) = """
        <!DOCTYPE html>
        <html>
        <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>${esc(spec.name)}</title>
        </head>
        <body>
            <h1>${esc(spec.name)}</h1>
            <p>This page is bundled in the app's assets and shown in a WebView.</p>
        </body>
        </html>
    """.trimIndent() + "\n"

    private class Parts(val layout: String, val java: String, val kotlin: String)

    private fun parts(spec: NewProjectSpec): Parts {
        val pkg = spec.packageName
        return when (spec.template) {
            ProjectTemplate.EMPTY -> Parts(
                layout = """
                    <?xml version="1.0" encoding="utf-8"?>
                    <FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"
                        android:layout_width="match_parent"
                        android:layout_height="match_parent">

                    </FrameLayout>
                """.trimIndent() + "\n",
                java = javaActivity(pkg, imports = emptyList(), body = ""),
                kotlin = kotlinActivity(pkg, imports = emptyList(), body = ""),
            )
            ProjectTemplate.BASIC -> Parts(
                layout = linearLayout(
                    """
                        <TextView
                            android:id="@+id/messageText"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:text="@string/hello_message"
                            android:textSize="20sp" />

                        <Button
                            android:id="@+id/actionButton"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:layout_marginTop="16dp"
                            android:text="@string/tap_me" />
                    """.trimIndent()
                ),
                java = javaActivity(
                    pkg,
                    imports = listOf("android.view.View", "android.widget.Button", "android.widget.Toast"),
                    body = """
                        Button button = (Button) findViewById(R.id.actionButton);
                        button.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                Toast.makeText(MainActivity.this, "Button tapped", Toast.LENGTH_SHORT).show();
                            }
                        });
                    """.trimIndent(),
                ),
                kotlin = kotlinActivity(
                    pkg,
                    imports = listOf("android.widget.Button", "android.widget.Toast"),
                    body = """
                        findViewById<Button>(R.id.actionButton).setOnClickListener {
                            Toast.makeText(this, "Button tapped", Toast.LENGTH_SHORT).show()
                        }
                    """.trimIndent(),
                ),
            )
            ProjectTemplate.JAVA, ProjectTemplate.KOTLIN -> Parts(
                layout = linearLayout(
                    """
                        <TextView
                            android:id="@+id/counterText"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:text="0"
                            android:textSize="48sp" />

                        <Button
                            android:id="@+id/counterButton"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:layout_marginTop="16dp"
                            android:text="@string/count" />
                    """.trimIndent()
                ),
                java = javaActivity(
                    pkg,
                    imports = listOf("android.view.View", "android.widget.Button", "android.widget.TextView"),
                    fields = "private int count = 0;",
                    body = """
                        final TextView counter = (TextView) findViewById(R.id.counterText);
                        Button button = (Button) findViewById(R.id.counterButton);
                        button.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                count++;
                                counter.setText(String.valueOf(count));
                            }
                        });
                    """.trimIndent(),
                ),
                kotlin = kotlinActivity(
                    pkg,
                    imports = listOf("android.widget.Button", "android.widget.TextView"),
                    fields = "private var count = 0",
                    body = """
                        val counter = findViewById<TextView>(R.id.counterText)
                        findViewById<Button>(R.id.counterButton).setOnClickListener {
                            count++
                            counter.text = count.toString()
                        }
                    """.trimIndent(),
                ),
            )
            ProjectTemplate.MATERIAL3 -> Parts(
                layout = """
                    <?xml version="1.0" encoding="utf-8"?>
                    <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                        android:layout_width="match_parent"
                        android:layout_height="match_parent"
                        android:orientation="vertical">

                        <com.google.android.material.appbar.MaterialToolbar
                            android:id="@+id/topAppBar"
                            android:layout_width="match_parent"
                            android:layout_height="?attr/actionBarSize"
                            android:background="?attr/colorSurface"
                            app:title="@string/app_name"
                            xmlns:app="http://schemas.android.com/apk/res-auto" />

                        <com.google.android.material.card.MaterialCardView
                            android:layout_width="match_parent"
                            android:layout_height="wrap_content"
                            android:layout_margin="16dp">

                            <TextView
                                android:layout_width="match_parent"
                                android:layout_height="wrap_content"
                                android:padding="16dp"
                                android:text="@string/hello_message" />
                        </com.google.android.material.card.MaterialCardView>

                        <com.google.android.material.textfield.TextInputLayout
                            android:id="@+id/nameLayout"
                            style="@style/Widget.Material3.TextInputLayout.OutlinedBox"
                            android:layout_width="match_parent"
                            android:layout_height="wrap_content"
                            android:layout_marginStart="16dp"
                            android:layout_marginEnd="16dp"
                            android:hint="@string/your_name">

                            <com.google.android.material.textfield.TextInputEditText
                                android:id="@+id/nameInput"
                                android:layout_width="match_parent"
                                android:layout_height="wrap_content"
                                android:inputType="textPersonName" />
                        </com.google.android.material.textfield.TextInputLayout>

                        <com.google.android.material.button.MaterialButton
                            android:id="@+id/greetButton"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:layout_margin="16dp"
                            android:text="@string/greet" />
                    </LinearLayout>
                """.trimIndent() + "\n",
                java = javaActivity(
                    pkg,
                    imports = listOf("android.view.View", "android.widget.EditText", "android.widget.Toast"),
                    body = """
                        final EditText input = (EditText) findViewById(R.id.nameInput);
                        findViewById(R.id.greetButton).setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                String name = input.getText().toString().trim();
                                Toast.makeText(MainActivity.this, "Hello, " + name + "!", Toast.LENGTH_SHORT).show();
                            }
                        });
                    """.trimIndent(),
                ),
                kotlin = kotlinActivity(
                    pkg,
                    imports = listOf("android.widget.EditText", "android.widget.Toast"),
                    body = """
                        val input = findViewById<EditText>(R.id.nameInput)
                        findViewById<android.view.View>(R.id.greetButton).setOnClickListener {
                            Toast.makeText(this, "Hello, " + input.text.toString().trim() + "!", Toast.LENGTH_SHORT).show()
                        }
                    """.trimIndent(),
                ),
            )
            ProjectTemplate.WEBVIEW -> Parts(
                layout = """
                    <?xml version="1.0" encoding="utf-8"?>
                    <FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"
                        android:layout_width="match_parent"
                        android:layout_height="match_parent">

                        <WebView
                            android:id="@+id/webView"
                            android:layout_width="match_parent"
                            android:layout_height="match_parent" />
                    </FrameLayout>
                """.trimIndent() + "\n",
                java = javaActivity(
                    pkg,
                    imports = listOf("android.webkit.WebView"),
                    body = """
                        WebView webView = (WebView) findViewById(R.id.webView);
                        webView.loadUrl("file:///android_asset/index.html");
                    """.trimIndent(),
                ),
                kotlin = kotlinActivity(
                    pkg,
                    imports = listOf("android.webkit.WebView"),
                    body = """
                        findViewById<WebView>(R.id.webView).loadUrl("file:///android_asset/index.html")
                    """.trimIndent(),
                ),
            )
        }
    }

    private fun linearLayout(children: String): String {
        val indented = children.lines().joinToString("\n") { if (it.isBlank()) it else "    $it" }
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
            "<LinearLayout xmlns:android=\"http://schemas.android.com/apk/res/android\"\n" +
            "    android:layout_width=\"match_parent\"\n" +
            "    android:layout_height=\"match_parent\"\n" +
            "    android:gravity=\"center\"\n" +
            "    android:orientation=\"vertical\">\n\n" +
            indented + "\n</LinearLayout>\n"
    }

    private fun indent(text: String, spaces: Int): String {
        val pad = " ".repeat(spaces)
        return text.lines().joinToString("\n") { if (it.isBlank()) "" else pad + it }
    }

    private fun javaActivity(pkg: String, imports: List<String>, body: String, fields: String = ""): String {
        val allImports = (listOf("android.os.Bundle", "androidx.appcompat.app.AppCompatActivity") + imports).sorted()
        val sb = StringBuilder()
        sb.append("package $pkg;\n\n")
        allImports.forEach { sb.append("import $it;\n") }
        sb.append("\npublic class MainActivity extends AppCompatActivity {\n\n")
        if (fields.isNotEmpty()) sb.append(indent(fields, 4)).append("\n\n")
        sb.append("    @Override\n    protected void onCreate(Bundle savedInstanceState) {\n")
        sb.append("        super.onCreate(savedInstanceState);\n        setContentView(R.layout.activity_main);\n")
        if (body.isNotEmpty()) sb.append("\n").append(indent(body, 8)).append("\n")
        sb.append("    }\n}\n")
        return sb.toString()
    }

    private fun kotlinActivity(pkg: String, imports: List<String>, body: String, fields: String = ""): String {
        val allImports = (listOf("android.os.Bundle", "androidx.appcompat.app.AppCompatActivity") + imports).sorted()
        val sb = StringBuilder()
        sb.append("package $pkg\n\n")
        allImports.forEach { sb.append("import $it\n") }
        sb.append("\nclass MainActivity : AppCompatActivity() {\n\n")
        if (fields.isNotEmpty()) sb.append(indent(fields, 4)).append("\n\n")
        sb.append("    override fun onCreate(savedInstanceState: Bundle?) {\n")
        sb.append("        super.onCreate(savedInstanceState)\n        setContentView(R.layout.activity_main)\n")
        if (body.isNotEmpty()) sb.append("\n").append(indent(body, 8)).append("\n")
        sb.append("    }\n}\n")
        return sb.toString()
    }

    private const val GRADLE_PROPERTIES =
        "org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8\nandroid.useAndroidX=true\nandroid.nonTransitiveRClass=true\n"

    private const val GITIGNORE =
        "*.iml\n.gradle/\n/local.properties\n/.idea/\n.DS_Store\n/build/\n/app/build/\n.sketchide/\n*.jks\n*.keystore\n"

    private const val COLORS =
        "<resources>\n    <color name=\"ic_launcher_background\">#4355B9</color>\n</resources>\n"

    private const val GLYPH = "M9.4,16.6L4.8,12l4.6,-4.6L8,6l-6,6 6,6 1.4,-1.4zM14.6,16.6l4.6,-4.6 -4.6,-4.6L16,6l6,6 -6,6 -1.4,-1.4z"

    private const val LAUNCHER_FOREGROUND = """<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group
        android:scaleX="2.5"
        android:scaleY="2.5"
        android:translateX="24"
        android:translateY="24">
        <path
            android:fillColor="#FFFFFF"
            android:pathData="$GLYPH" />
    </group>
</vector>
"""

    private const val LAUNCHER_LEGACY = """<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="48dp"
    android:height="48dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#4355B9"
        android:pathData="M0,0h108v108h-108z" />
    <group
        android:scaleX="2.5"
        android:scaleY="2.5"
        android:translateX="24"
        android:translateY="24">
        <path
            android:fillColor="#FFFFFF"
            android:pathData="$GLYPH" />
    </group>
</vector>
"""

    private const val LAUNCHER_ADAPTIVE = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
"""
}
