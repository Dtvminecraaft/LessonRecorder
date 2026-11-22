# LessonRecorder (stub-режим)

Офлайн-запись уроков и пакетная обработка на Xiaomi 14. Без GMS и аналитики. Сеть используется только для загрузки моделей по кнопке (Настройки → Данные → Модели).

Пайплайн: raw.wav → DPDFNet → Silero VAD (pre-roll) → GigaAM RNNT → ruT5 → анализ → саммари.
Сейчас все ML-этапы — заглушки (VAD — по RMS, STT — «речь N с», коррекция — заглавная + точка).

## О проекте
Автор: DimonTV33 — https://github.com/Dtvminecraaft

## Структура
lessons/YYYY-MM-DD/HH-mm_<Предмет>/ — raw.wav, denoised.*, transcript.txt, analysis.txt, summary.txt, meta.json
Служебные: segments.tsv (выход VAD), stt_raw.tsv (выход STT).
Хранилище: getExternalFilesDir(null)/lessons/. Модели: filesDir/models/.

## Сборка
gradle wrapper --gradle-version 8.7   # один раз, если нет gradlew
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk

## Этап B
Готово: Silero VAD (onnxruntime-android). Модель `silero_vad.onnx` (v5) импортируется из Настройки → Данные → «Импортировать модели»; без неё VAD работает по громкости.
Не готово (заглушки): шумоподавление, STT, ruT5, саммари — нужен sherpa-onnx.aar.
См. TODO в app/build.gradle.kts и комментарии «этап B» в domain/pipeline/stages/*.
