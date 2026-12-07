#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Duo Omni v7.0 SFT Dataset Builder
Собирает обновлённый датасет для дообучения поверх v6.0/v6.1:
- Нормализует системные промпты под архитектуру Duo Omni (Mi 10T 5G + Redmi Note 4, без Nord N10).
- Добавляет свежие примеры работы с KV-слотами (/api/kv/save, /api/kv/restore),
  Instant Web Fast-Path, Micro-Extract, честных отказов и DeepSeek-V4-Pro-Qwen3.5-9B-MTP.
- Подтягивает проверенные живые диалоги из trajectories.jsonl (если есть).
"""

import json
import shutil
from pathlib import Path
from typing import Dict, List

BASE_DIR = Path(__file__).resolve().parent.parent
DATASETS_DIR = BASE_DIR / "datasets"
COLAB_DATASETS_DIR = BASE_DIR / "colab_package" / "datasets"
WEBUI_DATASETS_DIR = BASE_DIR / "web_ui" / "datasets"
OUTPUT_NAME = "duo_omni_v7_sft.jsonl"

DUO_SYSTEM_PROMPT = (
    "Ты ИИ Duo Omni (Xiaomi Mi 10T 5G + Redmi Note 4). Отвечай кратко и строго по фактам из блоков "
    "«Факты из интернета», «БЗ» или «<tool_response>». Запрещено выдумывать числа, версии, даты, URL, "
    "логи и показания датчиков; если проверенных данных нет — прямо ответь: "
    "«Данных об этом в предоставленном контексте нет.»"
)

V7_NEW_SAMPLES: List[Dict] = [
    {
        "messages": [
            {"role": "system", "content": DUO_SYSTEM_PROMPT},
            {"role": "user", "content": "Из каких узлов состоит наш кластер Duo Omni?"},
            {"role": "assistant", "content": "Кластер Duo Omni состоит из двух смартфонов: NODE-1 Xiaomi Mi 10T 5G (Snapdragon 865, 8 ГБ RAM, мозг 9B на порту :8080) и NODE-2 Xiaomi Redmi Note 4 (Snapdragon 625, Master Hub и Fast-Path диспетчер на порту :8000). OnePlus Nord N10 из архитектуры исключён."},
        ]
    },
    {
        "messages": [
            {"role": "system", "content": DUO_SYSTEM_PROMPT},
            {"role": "user", "content": "Какая модель и параметры запуска используются на Xiaomi Mi 10T?"},
            {"role": "assistant", "content": "На NODE-1 (Xiaomi Mi 10T 5G) работает DeepSeek-V4-Pro-Qwen3.5-9B-MTP в кванте IQ4_XS (~4.9 ГБ) через нативный llama-server с параметрами: taskset -c 4,5,6,7, -c 8192, -fa on, -b 512 -ub 256, -ctk q8_0 -ctv q8_0, -lcd lookup.cache и --slot-save-path kv_slots."},
        ]
    },
    {
        "messages": [
            {"role": "system", "content": DUO_SYSTEM_PROMPT},
            {"role": "user", "content": "Как быстро переключить прогретый контекст в роутере Duo Omni?"},
            {"role": "assistant", "content": "В роутере omni_fast_router_v4_9.py для мгновенного сохранения и восстановления прогретого KV-кэша слота 0 используются эндпоинты POST /api/kv/save и POST /api/kv/restore с параметром {\"name\": \"profile_name\"}. Восстановление из kv_slots занимает ~58 мс."},
        ]
    },
    {
        "messages": [
            {"role": "system", "content": DUO_SYSTEM_PROMPT},
            {"role": "user", "content": "Факты из интернета:\n[1] GitHub ggml-org/llama.cpp: C/C++ LLM inference.\n\nВопрос: Какая последняя версия llama.cpp?"},
            {"role": "assistant", "content": "Данных о конкретном номере последней версии llama.cpp в предоставленном контексте нет."},
        ]
    },
    {
        "messages": [
            {"role": "system", "content": DUO_SYSTEM_PROMPT},
            {"role": "user", "content": "Факты из интернета:\n[1] [Хабр] OpenAI приняла Model Context Protocol (MCP) в Codex, а Google — в Gemini.\n\nВопрос: Какие последние новости в мире ИИ?"},
            {"role": "assistant", "content": "Судя по найденным фактам, главная новость — внедрение Model Context Protocol (MCP) крупными игроками: OpenAI добавила поддержку MCP в Codex, а Google — в Gemini."},
        ]
    },
    {
        "messages": [
            {"role": "system", "content": DUO_SYSTEM_PROMPT},
            {"role": "user", "content": "Факты из интернета:\n[1] GitHub ggml-org/llama.cpp — Latest release: v1.1.1 (2026-12-04).\n\nВопрос: Какая последняя версия llama.cpp?"},
            {"role": "assistant", "content": "Последний релиз в репозитории ggml-org/llama.cpp — v1.1.1 от 2026-12-04."},
        ]
    },
    {
        "messages": [
            {"role": "system", "content": DUO_SYSTEM_PROMPT},
            {"role": "user", "content": "Сколько сейчас градусов на процессоре Redmi Note 4, если телеметрия ещё не пришла?"},
            {"role": "assistant", "content": "Данных о текущей температуре процессора Redmi Note 4 в предоставленном контексте нет."},
        ]
    },
    {
        "messages": [
            {"role": "system", "content": DUO_SYSTEM_PROMPT},
            {"role": "user", "content": "Как работает быстрый поиск новостей в Duo Omni?"},
            {"role": "assistant", "content": "Для новостных запросов (РИА Новости, Хабр, Лента.ру, РБК) срабатывает Instant Web Fast-Path (TIER_1_INSTANT_WEB): роутер парсит RSS напрямую на stdlib за ~200–300 мс без нагрузки на 9B-модель. Для аналитических веб-вопросов работает Micro-Extract (сжатие до <= 450 символов и отключение старой истории диалога)."},
        ]
    },
]


def _normalize_sample(item: Dict) -> Dict:
    msgs = item.get("messages")
    if not isinstance(msgs, list) or len(msgs) < 2:
        return {}
    norm_msgs = []
    for m in msgs:
        role = m.get("role", "")
        content = str(m.get("content", ""))
        if role == "system":
            content = (
                content.replace("Triad-Omni (Xiaomi Mi 10T 5G, OnePlus Nord N10 5G, Redmi Note 4)", "Duo Omni (Xiaomi Mi 10T 5G + Xiaomi Redmi Note 4)")
                .replace("Triad-Omni", "Duo Omni")
            )
        norm_msgs.append({"role": role, "content": content})
    return {"messages": norm_msgs}


def build():
    samples: List[Dict] = []
    seen_users = set()

    # 1. Сначала свежие Duo Omni v7.0 примеры
    for s in V7_NEW_SAMPLES:
        u = s["messages"][1]["content"].strip()
        seen_users.add(u)
        samples.append(s)

    # 2. Живые траектории с телефона (если есть)
    traj_path = DATASETS_DIR / "trajectories.jsonl"
    traj_count = 0
    if traj_path.exists():
        for line in traj_path.read_text(encoding="utf-8", errors="ignore").splitlines():
            line = line.strip()
            if not line:
                continue
            try:
                obj = json.loads(line)
                u = str(obj.get("user", "")).strip()
                a = str(obj.get("assistant", "")).strip()
                if len(u) >= 5 and len(a) >= 12 and "Ошибка:" not in a and u not in seen_users:
                    seen_users.add(u)
                    samples.append({
                        "messages": [
                            {"role": "system", "content": DUO_SYSTEM_PROMPT},
                            {"role": "user", "content": u},
                            {"role": "assistant", "content": a},
                        ]
                    })
                    traj_count += 1
            except Exception:
                pass

    # 3. База v6.1 (triad_omni_v6_1_lyra_sft.jsonl) с нормализацией под Duo Omni
    v6_path = COLAB_DATASETS_DIR / "triad_omni_v6_1_lyra_sft.jsonl"
    v6_count = 0
    if v6_path.exists():
        for line in v6_path.read_text(encoding="utf-8", errors="ignore").splitlines():
            line = line.strip()
            if not line:
                continue
            try:
                obj = _normalize_sample(json.loads(line))
                if not obj:
                    continue
                user_msg = next((m["content"] for m in obj["messages"] if m["role"] == "user"), "").strip()
                if user_msg and user_msg not in seen_users:
                    seen_users.add(user_msg)
                    samples.append(obj)
                    v6_count += 1
            except Exception:
                pass

    for d in (DATASETS_DIR, COLAB_DATASETS_DIR, WEBUI_DATASETS_DIR):
        d.mkdir(parents=True, exist_ok=True)
        out = d / OUTPUT_NAME
        with out.open("w", encoding="utf-8") as f:
            for item in samples:
                f.write(json.dumps(item, ensure_ascii=False) + "\n")

    print(f"Built {OUTPUT_NAME}: total={len(samples)} (v7_new={len(V7_NEW_SAMPLES)}, trajectories={traj_count}, v6_1_norm={v6_count})")

    # Обновляем triad_omni_trainer.ipynb и пакуем duo_omni_colab_package_v7.0.zip
    import zipfile
    nb_path = BASE_DIR / "colab_package" / "triad_omni_trainer.ipynb"
    if nb_path.exists():
        nb = json.loads(nb_path.read_text(encoding="utf-8"))
        old_list = '["techwithsergiu/Qwen3.5-text-9B-bnb-4bit"'
        new_list = '["Jackrong/DeepSeek-V4-Pro-Qwen3.5-9B-MTP", "techwithsergiu/Qwen3.5-text-9B-bnb-4bit"'
        for cell in nb.get("cells", []):
            src = "".join(cell.get("source", []))
            src = src.replace("Triad-Omni v5.2: Fast-Path Harness Adapter & LoRA Trainer", "Duo Omni v7.0: Fast-Path Harness Adapter & LoRA Trainer")
            src = src.replace("Xiaomi Mi 10T 5G (Snapdragon 865) и OnePlus Nord N10 5G", "Xiaomi Mi 10T 5G (Snapdragon 865) и Xiaomi Redmi Note 4 (Duo Omni)")
            src = src.replace(old_list, new_list)
            src = src.replace("triad-omni-fast-tool", "duo-omni-fast-tool")
            src = src.replace("v6.0", "v7.0")
            lines = src.splitlines()
            cell["source"] = [line + "\n" for line in lines[:-1]] + ([lines[-1]] if lines else [])
        out_json = json.dumps(nb, ensure_ascii=False, indent=1)
        for target in (nb_path, BASE_DIR / "triad_omni_trainer.ipynb", BASE_DIR / "web_ui" / "cartridges" / "triad_omni_trainer.ipynb"):
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(out_json, encoding="utf-8")

    zip_out = BASE_DIR / "duo_omni_colab_package_v7.0.zip"
    with zipfile.ZipFile(zip_out, "w", zipfile.ZIP_DEFLATED) as z:
        for f in (
            BASE_DIR / "colab_package" / "card.json",
            BASE_DIR / "colab_package" / "triad_omni_trainer.ipynb",
            BASE_DIR / "colab_package" / "datasets" / OUTPUT_NAME,
            BASE_DIR / "scripts" / "train_lora_unsloth.py",
            BASE_DIR / "scripts" / "build_duo_v7_dataset.py",
        ):
            if f.exists():
                z.write(f, f.relative_to(BASE_DIR))
    print(f"Packaged {zip_out.name}: {zip_out.stat().st_size} bytes")


if __name__ == "__main__":
    build()
