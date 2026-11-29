plugins {
    java
    id("org.springframework.boot") version "4.1.2"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.back"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(27)
    }
}

configurations {
    compileOnly {
        extendsFrom(configurations.annotationProcessor.get())
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-h2console")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-flyway")   // Flyway 자동 설정 추가
    runtimeOnly("org.flywaydb:flyway-database-postgresql")  // PostgreSQL 전용 Flyway 지원을 추가함
    implementation("org.postgresql:postgresql") // PostgreSQL JDBC 드라이버
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-client")
    implementation("io.jsonwebtoken:jjwt-api:0.13.0") // JWT 라이브러리
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.2.0") // Swagger
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation(platform("software.amazon.awssdk:bom:2.40.0"))
    implementation("software.amazon.awssdk:s3")
    implementation("software.amazon.awssdk:url-connection-client")    // Redis
    compileOnly("org.projectlombok:lombok")
    developmentOnly("org.springframework.boot:spring-boot-devtools")
    runtimeOnly("com.h2database:h2")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.13.0")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.13.0")
    annotationProcessor("org.projectlombok:lombok")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
}

tasks.withType<Test> {
    useJUnitPlatform()
}

// Windows 전용 JVM 회귀와 Linux Docker 통합 검증을 CI의 필수 작업 두 개로 나눈다.
// 기본 test는 Docker 통합 검증도 포함한다.
tasks.named<Test>("test") {
    // H2의 날짜 변환과 JDBC의 날짜 매핑을 영업일 시간대에 맞춘다.
    systemProperty("user.timezone", "Asia/Seoul")
    if (providers.gradleProperty("windowsJvmTests").isPresent) {
        useJUnitPlatform { excludeTags("oauth-infra") }
    }
}

// DEV8 harness is deliberately absent from test, bootJar and the publishing workflow.
val performance = sourceSets.create("performance") {
    java.srcDir("src/test/performance/java")
    resources.srcDir("src/test/performance/resources")
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations[performance.implementationConfigurationName].extendsFrom(configurations.implementation.get(), configurations.testImplementation.get())
configurations[performance.runtimeOnlyConfigurationName].extendsFrom(configurations.runtimeOnly.get(), configurations.testRuntimeOnly.get())

tasks.register<Test>("perfTest") {
    description = "DEV8 harness checks; -PperfServer runs explicitly owned PostgreSQL scenarios"
    testClassesDirs = performance.output.classesDirs
    classpath = performance.runtimeClasspath
    useJUnitPlatform {
        if (!providers.gradleProperty("perfServer").isPresent) excludeTags("server")
        else includeTags("server")
    }
    providers.gradleProperty("perfCandidate").orNull?.let {
        require(it.matches(Regex("[1-8]"))) { "perfCandidate must be 1..8" }
        filter { includeTestsMatching("*.PerfServerTest.case${it}*") }
    }
    maxParallelForks = 1
}
tasks.register<org.springframework.boot.gradle.tasks.bundling.BootJar>("perfBootJar") {
    description = "Disposable measurement application and HTTP mock PG; never a release artifact"
    archiveClassifier.set("perf")
    targetJavaVersion.set(JavaVersion.VERSION_27)
    mainClass.set("com.back.coffeeprod.performance.PerfApplication")
    classpath(performance.runtimeClasspath)
}
