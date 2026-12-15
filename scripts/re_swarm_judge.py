#!/usr/bin/env python3
"""
scripts/re_swarm_judge.py - Мульти-агентный аудит с арбитражем (4 параллельных эксперта + Судья)
с автоматическими ADB-скриншотами, генерацией статей голосом Practico и синхронизацией graphify.

Использование в agy cli:
  agy run-workflow scripts/re_swarm_judge.py --args '{"target": "target.apk", "title": "разбор_защиты_архитектуры"}'
"""

import os
import sys
import subprocess
from datetime import datetime

# Входные параметры из workflow
target = args.get("target", "target_app.apk")
title_slug = args.get("title", f"re_investigation_{datetime.now().strftime('%Y%m%d_%H%M')}")

phase("1. Фиксация скриншота устройства (ADB)")
screenshot_path = f"screenshots/re_{title_slug}.png"
try:
    log("Проверяю подключенное устройство и снимаю скриншот экрана...")
    adb_res = await call_tool("run_command", CommandLine=f"python scripts/adb_screenshot.py {screenshot_path}", WaitMsBeforeAsync=5000, toolSummary="Capture ADB screen")
    log(f"Скриншот зафиксирован: {screenshot_path}")
except Exception as e:
    log(f"ADB скриншот пропущен (устройство не подключено или оффлайн): {e}")
    screenshot_path = None

phase("2. Параллельный залп 4 экспертов")

experts = [
    {
        "role": "re-android",
        "prompt": f"Исследуй {target} со стороны Android: DEX, манифест, exported-компоненты, обфускация (R8/DexGuard), JNI-мосты."
    },
    {
        "role": "re-ios",
        "prompt": f"Исследуй {target} со стороны Apple iOS: Mach-O архитектура, Info.plist, entitlements, Swift метаданные, dylib зависимости."
    },
    {
        "role": "re-binary",
        "prompt": f"Исследуй нативный код {target}: декомпиляция C-псевдокода, ARM64 ассемблер, крипто-константы, заготовки под Frida хуки."
    },
    {
        "role": "re-os-kernel",
        "prompt": f"Исследуй системный уровень {target}: песочница, SELinux, IPC (Binder vs Mach-порты), риски эскалации привилегий."
    }
]

# Параллельный запуск всех 4 экспертов в изолированных процессах
reports = await parallel(
    experts,
    lambda exp: agent(
        prompt=exp["prompt"],
        schema={"type": "string"},
        role=exp["role"],
        model="flash"
    )
)

phase("3. Арбитраж Судьи и написание статьи голосом Practico")

screenshot_markdown = f"\n![Скриншот этапа]({screenshot_path})\n" if screenshot_path else ""

judge_prompt = f"""
Ты — re-coordinator, ведущий инженер-диагност и верховный Судья.
Перед тобой 4 независимых параллельных отчета по цели '{target}':

[ОТЧЕТ 1: re-android]
{reports[0]}

[ОТЧЕТ 2: re-ios]
{reports[1]}

[ОТЧЕТ 3: re-binary]
{reports[2]}

[ОТЧЕТ 4: re-os-kernel]
{reports[3]}

ТВОЯ ЗАДАЧА:
1. Выступить Судьей: сопоставить отчеты, выявить нестыковки, отбросить галлюцинации и выбрать сильнейшие доказанные факты.
2. Написать полноценную инженерную статью в директорию ARTICLES/ в официальном авторском стиле PRACTICO:
   - Пол: Женский род прошедшего времени («раскопала», «проверила», «декомпилировала», «собрала», «прошила», «вывела»).
   - Обращение к читателю: на «Вы» (с заглавной буквы), уважительно, как к коллеге.
   - Ритм: 8–12 слов в предложении, 1–3 предложения в абзаце. Короткие фразы чередуются с объяснением.
   - Структура: **Answer First** (первая же фраза бьет в суть, никаких «В современном мире...»). Цепочка: Факт → Физический/кодовый механизм → Практическое последствие.
   - Сигнатурные приемы: Диагностическая рамка (симптом → признак → проверка → действие), Формула-вывод («было → стало»), сухая инженерная ирония над «зелеными статусами» в UI.
   - Обязательно вставь скриншот: {screenshot_markdown}

Верни готовый Markdown текст статьи.
"""

article_content = await agent(
    prompt=judge_prompt,
    schema={"type": "string"},
    role="re-coordinator (Practico Judge)",
    model="pro"
)

phase("4. Сохранение статьи и валидация стиля")
article_filename = f"ARTICLES/{title_slug}.md"
await call_tool("write_file", Path=os.path.abspath(article_filename), Content=article_content, Overwrite=True)
log(f"[✓] Статья успешно сохранена в: {article_filename}")

# Валидация авторского голоса
try:
    val_res = await call_tool("run_command", CommandLine=f"python scripts/brand_voice_analyzer.py {article_filename}", WaitMsBeforeAsync=5000, toolSummary="Validate Practico voice")
    log(f"Результат проверки стиля Practico:\n{val_res}")
except Exception as e:
    log(f"Проверка стиля пропущена: {e}")

phase("5. Синхронизация графа знаний Graphify")
try:
    await call_tool("run_command", CommandLine="graphify update .", WaitMsBeforeAsync=10000, toolSummary="Update knowledge graph")
    log("[✓] Граф знаний graphify успешно синхронизирован с новой статьей!")
except Exception as e:
    log(f"Синхронизация graphify: {e}")

log("\n=== АРБИТРАЖ И ГЕНЕРАЦИЯ СТАТЬИ ЗАВЕРШЕНЫ ===")
