plugins {
    java
}

allprojects {
    version = "0.1.0"
}

subprojects {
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
        // Les 19 archives d'Aminet : gradle test -Dgs.data=<chemin> -Dgs.archives=<chemin>
        System.getProperty("gs.archives")?.let {
            systemProperty("gs.archives", rootProject.file(it).absolutePath)
            testLogging.showStandardStreams = true
        }
    }

    dependencies {
        "testImplementation"("org.junit.jupiter:junit-jupiter:5.11.3")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }
}
