# OfertasShark Chat

App de Android **no oficial** que usa la API de Telegram, hecha a partir de [Telegram para Android](https://github.com/TelegramMessenger/Telegram-Android) 13.5.0. No tiene relación con Telegram.

Agrega una cosa: **Filtros**. En cada canal de alertas de [OfertasShark](https://www.ofertasshark.cl) eliges cuáles suenan, según descuento, precio, tienda o palabras. Las demás llegan sin sonido o no se notifican. El filtro funciona en tu celular: no nos envía tus mensajes, tu número ni tus filtros.

**Descargar:** el archivo `.apk` de [la última versión](https://github.com/v-dev-cl/ofertasshark-chat/releases/latest). Necesita Android 6 o más nuevo, 64 bits y servicios de Google.

**Cómo instalarla y configurarla:** [la guía](GUIA.md).

**Un problema o una sugerencia:** abre un [issue](https://github.com/v-dev-cl/ofertasshark-chat/issues).

## In English

An **unofficial** Android app that uses the Telegram API, based on Telegram for Android 13.5.0 and not affiliated with Telegram. It adds one screen, "Filtros", that decides per channel which deal alerts of OfertasShark make a sound. Filtering happens on the phone.

### Build it

You need Linux with Docker, about 40 GB of disk, [your own API ID](https://core.telegram.org/api/obtaining_api_id) and your own Firebase project.

1. Clone with `git clone --recursive --shallow-submodules`.
2. Build the image, from the repo's folder:
   ```bash
   docker build -t tg-android-build:13.4.6 .
   docker build -t ofertasshark-chat-build:13.4.6 tools
   ```
3. In `~/.config/ofertasshark-chat/`, create `secrets.properties` with the lines `API_ID=…` and `API_HASH=…`, `google-services.json` from a Firebase project with the Android apps `cl.ofertasshark.chat` and `cl.ofertasshark.chat.beta`, and `forbidden-api-ids`, which may be empty: API IDs that this app must never use, one per line. If you share your build, change the name, the icon and the package (`APP_PACKAGE` in `gradle.properties`).
4. `tools/build.sh` writes a debug build to `out/`. `tools/build.sh release` writes a release, signed with the key that `tools/make_key.sh` creates. That script also keeps a copy of the key in Google Secret Manager, in the project named in the file `key-project` of the same folder. `tools/build.sh --placeholder` needs no accounts, but that app cannot log in.

### What is ours

Our own files are in `TMessagesProj/src/main/java/cl/ofertasshark/` (tests in `TMessagesProj/src/test/java/cl/ofertasshark/`) and `tools/`. Our changes to Telegram's files date from December 2026, are marked with `OfertasShark` where the format allows comments, and are all in this repo's commits on top of Telegram's [`6121048`](https://github.com/TelegramMessenger/Telegram-Android/commit/6121048fa20114a8a44534ffad0758a5587be63d). Telegram's own README is [README-Telegram.md](README-Telegram.md).

## Licencia

GNU GPL v2 o posterior, igual que Telegram para Android. Ver [LICENSE](LICENSE).
