# Zombie Siege 1.7.2

Тестовая сборка для Minecraft 1.20.1, Forge 47.4.0 и Java 17.

## Как поиграть

1. Скачай [Zombie Siege 1.7.2](dist/siege-1.7.2+mc1.20.1.jar?raw=true) и установи Mekanism 10.4.16.80 для Forge 1.20.1.
2. Положи оба JAR в папку `mods` выбранного профиля. Удали из неё предыдущую версию Zombie Siege.
3. Запусти Forge и создай тестовый мир. Лазеры и взрывы разрушают постройки.

По умолчанию **K** открывает меню, **V** включает лазеры, **G** заряжает фиолетовый шар. Для запуска шара отпусти клавишу.

[Описание механик, рецепты и команды](ZOMBIE-SIEGE.md)

## Карта проекта

Готовый мод лежит в [dist](dist/). Исходники находятся в [dev/siege](src/main/java/dev/siege/).

| Что ищешь | Где смотреть |
|---|---|
| Регистрация предметов и сетевые сообщения | [Siege](src/main/java/dev/siege/Siege.java) |
| Настройки мира, сила лазера и перезарядка | [Game](src/main/java/dev/siege/Game.java) |
| Клавиши, меню, лучи, звук и анимации | [Client](src/main/java/dev/siege/Client.java), [LaserBuzz](src/main/java/dev/siege/LaserBuzz.java), [Motion](src/main/java/dev/siege/Motion.java) |
| Поведение зомби, шум, волны и оборона деревень | [Horde](src/main/java/dev/siege/Horde.java), [Villages](src/main/java/dev/siege/Villages.java) |
| Король заражённых, заражение, антидот и радар | [King](src/main/java/dev/siege/King.java), [Outbreak](src/main/java/dev/siege/Outbreak.java), [Radar](src/main/java/dev/siege/Radar.java) |
| Чефирок, нагрев, энергия и добавление напитка в сундуки | [HotTea](src/main/java/dev/siege/HotTea.java), [Heater](src/main/java/dev/siege/Heater.java), [PowerPort](src/main/java/dev/siege/PowerPort.java), [TeaLoot](src/main/java/dev/siege/TeaLoot.java) |
| Амулеты, лизириум и газовая граната | [Amulets](src/main/java/dev/siege/Amulets.java), [Lizirium](src/main/java/dev/siege/Lizirium.java), [GasGrenade](src/main/java/dev/siege/GasGrenade.java) |
| Фиолетовый шар, баланс и отрисовка | [VioletOrb](src/main/java/dev/siege/VioletOrb.java), [OrbBalance](src/main/java/dev/siege/OrbBalance.java), [OrbRenderer](src/main/java/dev/siege/OrbRenderer.java) |
| Пусковая установка, полёт ракеты и камера | [LaunchPad](src/main/java/dev/siege/LaunchPad.java), [GuidedRocket](src/main/java/dev/siege/GuidedRocket.java), [RocketView](src/main/java/dev/siege/RocketView.java) |
| Глушилка и ударная волна | [Jammer](src/main/java/dev/siege/Jammer.java), [Shockwave](src/main/java/dev/siege/Shockwave.java) |

### Ресурсы и настройки

- [Рецепты](src/main/resources/data/siege/recipes/) и [таблицы добычи](src/main/resources/data/siege/loot_tables/) определяют крафт и содержимое сундуков.
- В [structures](src/main/resources/data/siege/structures/) лежат шаблоны зданий, в [worldgen](src/main/resources/data/siege/worldgen/) — настройки генерации зданий и руды.
- В [assets/siege](src/main/resources/assets/siege/) находятся переводы, модели, состояния блоков и описание звуков.
- [gradle.properties](gradle.properties) задаёт версии Minecraft, Forge и мода. В [build.gradle](build.gradle) подключён Mekanism и настроена сборка.

## Сборка из исходников

Положи `Mekanism-1.20.1-10.4.16.80.jar` в папку `libs` в корне проекта. Запусти `.\gradlew.bat build` в Windows или `./gradlew build` в Linux и macOS. Готовый мод появится в `build/libs`. Для запуска из IDEA используй задачу Gradle `runClient`.
