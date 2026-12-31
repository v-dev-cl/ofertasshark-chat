# Telegram's image plus what its media3 module asks for. The build does not run as root,
# so Gradle cannot install it on the fly as it does in Telegram's own setup.
FROM tg-android-build:13.4.6
RUN sdkmanager --sdk_root="${ANDROID_HOME}" "ndk;28.2.13676358"
