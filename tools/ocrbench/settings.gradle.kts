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
        maven("https://jitpack.io") {
            content {
                includeGroup("cz.adaptech")
                includeGroup("cz.adaptech.tesseract4android")
            }
        }
    }
}

// 본 앱과 섞이지 않는 독립 측정 프로젝트 (루트 ./gradlew -p tools/ocrbench 로 실행)
rootProject.name = "ocrbench"
