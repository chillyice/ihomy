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
        // HMS Health Kit(华为运动健康数据读取):SDK 只发布在华为 maven 仓
        maven { url = uri("https://developer.huawei.com/repo/") }
    }
}

rootProject.name = "ihomy-native"
include(":app")
