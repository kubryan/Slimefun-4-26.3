plugins {
    java
}

group = "com.kubryan"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.essentialsx.net/releases/")
    maven("https://jitpack.io") {
        content {
            includeGroupByRegex("com\\.github\\..*")
        }
    }
}

dependencies {
    // Paper 26.3 API
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")

    // Netty（Purpur/Paper 執行期已內建，僅供編譯期精準方塊放置封包攔截使用，不打包進插件）
    compileOnly("io.netty:netty-transport:4.1.115.Final")

    // EssentialsX（關閉傳遞依賴，避免拉進舊版 Paper API）
    compileOnly("net.essentialsx:EssentialsX:2.21.2") {
        isTransitive = false
    }

    compileOnly(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))

    // LuckPerms API
    compileOnly("net.luckperms:api:5.5")

    // HikariCP（由 Paper 透過 plugin.yml libraries 於執行期自動載入，不打包進插件）
    compileOnly("com.zaxxer:HikariCP:7.1.0")

    // JDA（由 Paper 透過 plugin.yml libraries 於執行期自動載入，不打包進插件；排除語音模組）
    compileOnly("net.dv8tion:JDA:6.7.0") {
        exclude(module = "opus-java")
        exclude(module = "tink")
    }

    // Slimefun4 API（排除舊版 Bukkit / Paper 傳遞依賴）
    compileOnly("com.github.Slimefun:Slimefun4:RC-37") {
        exclude(group = "io.papermc.paper", module = "paper-api")
        exclude(group = "org.spigotmc", module = "spigot-api")
        exclude(group = "org.bukkit", module = "bukkit")
    }

    // 單元測試依賴（僅用於測試期，不打包進插件）
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.xerial:sqlite-jdbc:3.55.0.0")
    testImplementation("io.papermc.paper:paper-api:26.3.build.+")
    testImplementation("com.github.Slimefun:Slimefun4:RC-37") {
        exclude(group = "io.papermc.paper", module = "paper-api")
        exclude(group = "org.spigotmc", module = "spigot-api")
        exclude(group = "org.bukkit", module = "bukkit")
    }
}

tasks.test {
    useJUnitPlatform()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    val props = mapOf("version" to version)
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand(props)
    }
}

