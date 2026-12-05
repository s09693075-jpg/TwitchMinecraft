# Twitch Minecraft

Клиентский мод для **Minecraft 26.2 (Fabric)**: показывает чат вашего Twitch-стрима прямо в игре.

Автор: **OCA__B_TPYCAX**

## Что умеет

- проверка стрима по нику или ссылке Twitch — мод сам понимает, идёт ли эфир;
- анонимное подключение к чату канала (без авторизации Twitch, только чтение);
- HUD с чатом: настраиваются размер и место перетаскиванием мышью на экране «Переместить»;
- свой фон: перетащите картинку (png/jpg) прямо в окно игры или выберите файл кнопкой «Выбрать фон…» — папка фонов открывается оттуда же;
- фон под чатом (пресеты и своя картинка из `config/twitchmc/backgrounds/`) и анимации фона/текста;
- все настройки открываются из **Mod Menu**.

## Требования

| Что | Версия |
| --- | --- |
| Minecraft | 26.2 |
| Fabric Loader | 0.19.3+ |
| Fabric API | для 26.2 |
| Mod Menu | 20.0.4+ |
| Java | 25 (64-бит) |

## Установка

1. Поставьте Fabric Loader 0.19.3+ и Fabric API для Minecraft 26.2.
2. Положите `twitchminecraft-1.0.1.jar` в папку `.minecraft/mods` (вместе с Mod Menu).
3. Либо запустите `TwitchMinecraft-Setup.exe` — он сам скопирует мод и Mod Menu в папку mods. Тихий режим: `TwitchMinecraft-Setup.exe /silent "D:\Games\.minecraft\mods"`.

## Сборка мода

Нужны JDK 25 и Gradle 9.8.2:

```bash
gradle build
```

Готовый jar появится в `build/libs/twitchminecraft-1.0.1.jar`. Mod Menu подтягивается из локального maven-репозитория, см. `build.gradle`.

## Установщик

Исходник — `installer/Installer.cs` (C#, WinForms). Сборка универсальная (AnyCPU, работает и на 32-, и на 64-битной Windows):

```powershell
csc /target:winexe /platform:anycpu /win32icon:installer/installer.ico ^
    /out:TwitchMinecraft-Setup.exe ^
    /resource:build/libs/twitchminecraft-1.0.1.jar,twitchmc.jar ^
    /resource:modmenu-20.0.4.jar,modmenu.jar ^
    /resource:installer/installer.ico,app.ico ^
    /resource:installer/app.png,app.png ^
    /resource:installer/music.wav,music.wav ^
    installer/Installer.cs /r:System.Windows.Forms.dll /r:System.Drawing.dll
```

Mod Menu (`modmenu-20.0.4.jar`) в репозиторий не входит — скачайте с Modrinth и положите рядом с исходником.

## Обновления

В установщике есть кнопка **«Обновления»**. Источником может быть:

- ссылка на этот репозиторий — `https://github.com/<пользователь>/TwitchMinecraft` (берётся последний релиз с `.exe`);
- ссылка Modrinth (`https://modrinth.com/mod/<slug>`) — тогда `.jar` скачивается и сразу кладётся в mods;
- свой `update.json`:

```json
{ "version": "1.0.1", "url": "https://example.com/TwitchMinecraft-Setup.exe", "notes": "что нового" }
```

Источник запоминается в `%APPDATA%\twitchmc\update-source.txt`. Если файл `update.json` лежит рядом с установщиком, он используется по умолчанию.
