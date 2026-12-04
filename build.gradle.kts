
plugins {
    java
}

group = "com.kubryan"
version = "1.0.0"

repositories {
    mavenCentral()

    // Paper API
    maven {
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }

    // Slimefun4 API
    maven {
        url = uri("https://jitpack.io")
    }
}

dependencies {
    // Paper API：提供 Bukkit / Paper 開發介面
    compileOnly("io.papermc.paper:paper-api:1.20.4-R0.1-SNAPSHOT")

    // Slimefun4 API
    compileOnly("com.github.Slimefun:Slimefun4:RC-37")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }

    // 以 Java 17 作為插件的最低位元碼目標
    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(17)
    }
}
