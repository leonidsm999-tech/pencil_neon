# DoodleWorld («Мир-каракуля») — Fabric 1.21.1

Мод для Minecraft 1.21.1 (Fabric, Java 21), в котором обычный крафт отключён, а игрок рисует предметы, блоки и постройки Волшебным карандашом в стиле Каракули.

## Настройка Gemini API
После первого запуска мода появится файл `config/doodlemod.json`:
```json
{
  "geminiApiKey": "ВАШ_КЛЮЧ_GEMINI",
  "model": "gemini-2.5-flash-lite",
  "disableVanillaCrafting": true,
  "raidIntervalMinutes": 17
}
```
Если ключ не указан, работает встроенный оффлайн-режим распознавания по силуэту.

## Сборка через GitHub Actions
Положите отдельный файл `build.yml` в папку `.github/workflows/build.yml` в вашем репозитории на GitHub. Сборка `.jar` запустится автоматически при каждом пуше.
