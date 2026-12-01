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
        maven("https://maven.ghostscript.com") {
            content { includeGroup("com.artifex.mupdf") }
        }
        // Tesseract4Android는 JitPack에만 있다. 이 그룹 말고는 JitPack에서 받지 않는다.
        maven("https://jitpack.io") {
            content {
                includeGroup("cz.adaptech")
                includeGroup("cz.adaptech.tesseract4android")
            }
        }
    }
}

rootProject.name = "pdf-toolkit"
include(":app")
