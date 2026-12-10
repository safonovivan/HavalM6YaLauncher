# HavalM6YaLauncher

Лаунчер для головного устройства Haval M6.

## Модули

- `app` — лаунчер: главный экран, инфобар CAN, плеер, экран «М6» (эфирное радио и чужие медиа-сессии).
- `canpanel` — панель поверх навигатора: часы, чипы CAN, карточка трека.
- `floating` — плавающая кнопка.
- `canmonitor` — монитор CAN (только чтение): питание, передача, скорость, температуры, двери, напряжение АКБ; отдельный APK, запуск вручную.

## Сборка

Только release, из корня проекта:

```
set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr
.\gradlew.bat :app:assembleRelease :canpanel:assembleRelease :floating:assembleRelease --offline
```

Только лаунчер:

```
.\gradlew.bat :app:assembleRelease --offline
```

APK: `app\build\outputs\apk\release\app-release.apk`, `canpanel\build\outputs\apk\release\canpanel-release.apk`, `floating\build\outputs\apk\release\floating-release.apk`.

Монитор CAN:

```
.\gradlew.bat :canmonitor:assembleRelease --offline
```

APK: `canmonitor\build\outputs\apk\release\canmonitor-release.apk`.

## Версия

Версия общая для всех модулей и задаётся в `gradle.properties` (`app.versionName`, `app.versionCode`).

Исходники соответствуют версии 1.5.40: номер поднят сразу после сборки 1.5.39, код релиза 1.5.39 идентичен.

## Подпись

`signing/platform.p12` — платформенный ключ вендора (PKCS12, alias `platform`), параметры в `keystore.properties`. Ключ взят из открытых источников, поэтому опубликован вместе с проектом: собранные APK ставятся на головное устройство без переподписи.

## Релизы

- Лаунчер 1.5.12 — `havalm6yamlauncher.1.5.12.apk`
- Лаунчер 1.5.39 — `havalm6yamlauncher.1.5.39.apk` (диагностическая сборка: те же функции, расширенное логирование радио)
- Лаунчер 1.5.43 — `havalm6yamlauncher.1.5.43.apk` (список радио по скану, самозакрепление роли главного приложения)
- Лаунчер 1.5.44 — `havalm6yamlauncher.1.5.44.apk` (роль главного приложения проверяется при каждом выходе на экран)
- Лаунчер 1.5.45 — `havalm6yamlauncher.1.5.45.apk` (HOME-активность штатного лаунчера отключается, чтобы система не сбрасывала выбор)
- Панель 1.5.11 — `havalm6canpanel.1.5.11.apk`
- Кнопка 1.5.11 — `havalm6backbutton.1.5.11.apk`
- CAN Monitor 1.0.0 — `havalm6canmonitor.1.0.0.apk`
