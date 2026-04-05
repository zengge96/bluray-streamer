# Android App 模板 (Java 版)

基于房贷计算器项目的 Android Studio 模板，已配置好 ARM64 编译环境。

## 配置
- AGP: 8.7.0
- Gradle: 8.9
- compileSdk: 34
- minSdk: 26
- targetSdk: 34

## 编译
```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
cd /path/to/project
./gradlew assembleDebug
```

## 关键配置
gradle.properties 中已添加 AAPT2 Override：
```
android.aapt2FromMavenOverride=/root/android-sdk/build-tools/34.0.0/aapt2
```