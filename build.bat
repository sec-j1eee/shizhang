@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

REM 优先用项目自带的 wrapper（首次运行会自动下载对应版本的 Gradle）
if exist "%~dp0gradlew.bat" (
    set "GRADLE_CMD=%~dp0gradlew.bat"
) else (
    where gradle >nul 2>nul
    if errorlevel 1 (
        echo [!] 既没有 gradlew.bat，PATH 里也找不到 gradle。
        echo     用 Android Studio 打开本项目，或先装 Gradle 8.11+。
        exit /b 1
    )
    set "GRADLE_CMD=gradle"
)

REM 可选：本机装了多个 JDK 时可以在这里指定 17
REM set "JAVA_HOME=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"

REM 可选：如果构建机的用户目录不可写（Gradle 无法解压原生库 / 缓存），
REM 把 GRADLE_USER_HOME 指到一个可写目录，并加上下面这个参数：
REM set "GRADLE_USER_HOME=D:\gradle-home"
REM set "GRADLE_OPTS=-Dorg.gradle.native=false"

echo 正在编译...
call "%GRADLE_CMD%" :app:assembleDebug --console=plain %*
if errorlevel 1 (
    echo.
    echo 编译失败。
    exit /b 1
)

echo.
echo 编译成功。APK 在：
echo   app\build\outputs\apk\debug\app-debug.apk
