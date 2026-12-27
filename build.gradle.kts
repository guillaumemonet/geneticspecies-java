plugins {
    java
}

allprojects {
    group = "fr.eloane.gs"
    version = "0.4.0"
}

// le module android a son propre plugin (AGP)
configure(subprojects.filter { it.name != "android" }) {
    apply(plugin = "java")

    repositories {
        mavenCentral()
    }

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.add("-Xlint:all")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        // Donnees d'origine pour les tests : gradle test -Dgs.data=<chemin>
        // Resolu depuis la racine du projet : un chemin relatif resolu depuis le module ne
        // designerait rien, et les tests s'ignoreraient en silence.
        System.getProperty("gs.data")?.let {
            systemProperty("gs.data", rootProject.file(it).absolutePath)
        }
    }

    dependencies {
        "testImplementation"("org.junit.jupiter:junit-jupiter:5.11.3")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }
}
