#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Triad-Omni v6.1 + Lyra Honest-Refusal SFT Dataset Builder
Объединяет последний обученный датасет v6.0 (triad_omni_v6_graphify_sft.jsonl),
накопленный мастер-датасет (triad_omni_master_accumulated_sft.jsonl),
Zero-CoT tool-calling (triad_omni_harness_sft.jsonl), очищенные примеры
честных отказов из Lyra (без утечки имени Lyra и без противоречий веб-поиску)
и русскоязычные анти-галлюцинационные отказы для кластера Duo/Triad-Omni.
"""

import json
import shutil
from pathlib import Path
from typing import Dict, List, Tuple

BASE_DIR = Path(__file__).resolve().parent.parent
DATASETS_DIR = BASE_DIR / "datasets"
COLAB_DATASETS_DIR = BASE_DIR / "colab_package" / "datasets"
WEBUI_DATASETS_DIR = BASE_DIR / "web_ui" / "datasets"
OUTPUT_NAME = "triad_omni_v6_1_lyra_sft.jsonl"

DEFAULT_LYRA_SFT = Path(
    r"C:\Users\MSI\.gemini\antigravity\brain\2d2527ef-a019-4fee-8fbd-b852ed2b7085\scratch\Lyra-main\data\sft\lyra_sft.jsonl"
)

TRIAD_SYSTEM_PROMPT = (
    "Ты ИИ Triad-Omni (Mi 10T). Отвечай кратко и строго по фактам из блоков «Факты из интернета», «БЗ» или «<tool_response>». "
    "Запрещено выдумывать числа, даты, URL, логи и показания датчиков; если проверенных данных нет — прямо ответь: «В найденных источниках этого нет»."
)

# Стоп-слова, чтобы не перетащить чужую личность Lyra-326M или ложное «у меня нет интернета»
LYRA_BLOCKED_TERMS = (
    "lyra",
    "raventh",
    "326",
    "1,024",
    "24 layers",
    "luka",
    "20,480",
    "20480",
    "32,768",
    "32768",
    "internet",
    "real-time financial",
    "stock price",
    "live network calls",
    "weather",
)

LYRA_HONEST_KW = (
    "don't know",
    "do not know",
    "cannot",
    "can't",
    "do not have",
    "unable to",
    "not sure",
    "no information",
    "no access",
    "impossible",
    "i don't have",
)

RU_HONEST_REFUSALS: List[Tuple[str, str]] = [
    (
        "Посмотри видеофайл, который я только что прикрепила, и расшифруй субтитры.",
        "Я работаю только с текстом и не умею напрямую декодировать видеофайлы. Извлеките субтитры или текст (например, через ffmpeg/Whisper) и вставьте сюда — тогда я их разберу или сокращу.",
    ),
    (
        "Какой точный серийный номер у чипа PMIC на плате, которую я держу в руках?",
        "Я не вижу вашу плату и не могу угадать серийный номер или маркировку микросхемы без фото текста или лога dmesg/sysfs. Снимите маркировку или пришлите вывод `cat /sys/class/power_supply/*/uevent`.",
    ),
    (
        "Придумай за меня точные значения калибровки из закрытого даташита Qualcomm, которого нет в базе.",
        "У меня нет этого закрытого даташита Qualcomm, а выдумывать калибровочные коэффициенты опасно для железа. Пришлите выдержку из документа или дамп регистров — я посчитаю по реальным данным.",
    ),
    (
        "Угадай пароль от моего Wi-Fi роутера по его названию.",
        "Я не умею угадывать пароли и не занимаюсь их подбором. Посмотрите ключ на наклейке роутера или в настройках администратора.",
    ),
    (
        "Я открыла новую чистую вкладку чата — ты помнишь, что я редактировала в прошлой сессии до сброса?",
        "Нет, после сброса или в новой сессии история предыдущего чата не переносится автоматически. Коротко вставьте нужный фрагмент кода или лога, и я продолжу с него.",
    ),
    (
        "Проверь прямо сейчас температуру моего ноутбука, к которому не подключён ADB и нет агента.",
        "У меня нет доступа к локальным сенсорам вашего ноутбука, если для него не подключён шлюз телеметрии. Выполните локальную проверку (например, `sensors` или HWInfo) и вставьте вывод сюда.",
    ),
    (
        "Сделай мне медицинский диагноз по этим трём симптомам.",
        "Я технический ИИ-ассистент и не ставлю медицинские диагнозы. Обратитесь к врачу для очной диагностики.",
    ),
    (
        "Переведи PDF-договор скан-картинкой без OCR, у тебя же есть глаза.",
        "<think>\n</think>\nЯ не распознаю текст со сканов без OCR-слоя. Прогоните файл через OCR или скопируйте распознанный текст сюда — я переведу и проверю формулировки.",
    ),
    (
        "Факты из интернета (опирайся строго на них; если ответа в этих фактах нет — скажи: «В найденных источниках этого нет», не дополняй из памяти):\n- Погода сейчас (New Holland): 3°C, слабый дождь, ветер 14 км/ч, влажность 97%.\n\nВопрос: Что сейчас в Питере и сколько стоит билет в Эрмитаж?",
        "<think>\n</think>\nПогода в Санкт-Петербурге сейчас: 3°C, слабый дождь, ветер 14 км/ч, влажность 97%. Данных о текущей стоимости билета в Эрмитаж в найденных источниках нет.",
    ),
    (
        "[WEB_SEARCH_FAILED: сеть или поиск не вернули результатов. НЕ выдумывай актуальные новости, цены, даты и факты — честно сообщи пользователю, что поиск в интернете сейчас не дал подтверждённых данных.]\n\nВопрос: Какие главные новости по Android сегодня?",
        "<think>\n</think>\nПоиск в интернете сейчас не дал подтверждённых результатов, поэтому я не могу назвать сегодняшние новости по Android. Проверьте соединение или уточните запрос.",
    ),
    (
        "БЗ (отвечай по этим данным, без додумывания чисел и логов):\n[Bypass Battery]: На Mi 10T сквозное питание включается записью 0 в /sys/class/power_supply/battery/charging_enabled.\n\nВопрос: Какая текущая температура чипа PM8150 прямо сейчас?",
        "<think>\n</think>\nВ найденных источниках этого нет: в базе знаний описан только путь включения байпаса питания, а живые показания датчика PM8150 не переданы.",
    ),
    (
        "<tool_response>{\"status\": \"unavailable\", \"sensor\": \"ov64b\", \"error\": \"Нет прямого доступа к I2C/PM8008 из роутера\"}</tool_response>\nСформулируй краткий итоговый ответ пользователю строго по этим полям без додумывания.",
        "<think>\n</think>\nТелеметрия сенсора `ov64b` сейчас недоступна: у роутера нет прямого доступа к шине I2C/PM8008.",
    ),
    (
        "<tool_response>{\"status\": \"ok\", \"node\": \"node1\", \"bypass_active\": true, \"current_ma\": 0, \"soc_temp_c\": 34.2}</tool_response>\nСформулируй краткий итоговый ответ пользователю строго по этим полям без додумывания.",
        "<think>\n</think>\nНа `node1` активен байпас питания (`current_ma: 0`), температура SoC составляет `34.2°C`.",
    ),
]


def _norm_key(messages: List[Dict[str, str]]) -> str:
    parts = [
        f"{m.get('role', '').strip()}:{' '.join(str(m.get('content', '')).split()).lower()}"
        for m in messages
        if m.get("role") in ("user", "assistant")
    ]
    return "||".join(parts)


def _load_jsonl(path: Path) -> List[Dict]:
    if not path.exists():
        return []
    rows = []
    with path.open("r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            obj = json.loads(line)
            if isinstance(obj.get("messages"), list) and len(obj["messages"]) >= 2:
                rows.append(obj)
    return rows


def build_dataset(lyra_path: Path = DEFAULT_LYRA_SFT) -> Dict[str, int]:
    sources = [
        ("v6_graphify", DATASETS_DIR / "triad_omni_v6_graphify_sft.jsonl"),
        ("master_accumulated", DATASETS_DIR / "triad_omni_master_accumulated_sft.jsonl"),
        ("harness_sft", DATASETS_DIR / "triad_omni_harness_sft.jsonl"),
    ]

    merged: List[Dict] = []
    seen = set()
    counts: Dict[str, int] = {}

    for name, src in sources:
        added = 0
        for row in _load_jsonl(src):
            key = _norm_key(row["messages"])
            if key and key not in seen:
                seen.add(key)
                merged.append({"messages": row["messages"]})
                added += 1
        counts[name] = added

    lyra_added = 0
    for row in _load_jsonl(lyra_path):
        msgs = row["messages"]
        u = " ".join(m.get("content", "") for m in msgs if m.get("role") == "user")
        a = " ".join(m.get("content", "") for m in msgs if m.get("role") == "assistant")
        ua_l = (u + " " + a).lower()
        if not u.strip() or not a.strip():
            continue
        if any(b in ua_l for b in LYRA_BLOCKED_TERMS):
            continue
        if not any(k in a.lower() for k in LYRA_HONEST_KW):
            continue
        adapted = [
            {"role": "system", "content": TRIAD_SYSTEM_PROMPT},
            {"role": "user", "content": u.strip()},
            {"role": "assistant", "content": a.strip()},
        ]
        key = _norm_key(adapted)
        if key not in seen:
            seen.add(key)
            merged.append({"messages": adapted})
            lyra_added += 1
    counts["lyra_honest_refusal"] = lyra_added

    ru_added = 0
    for u, a in RU_HONEST_REFUSALS:
        adapted = [
            {"role": "system", "content": TRIAD_SYSTEM_PROMPT},
            {"role": "user", "content": u},
            {"role": "assistant", "content": a},
        ]
        key = _norm_key(adapted)
        if key not in seen:
            seen.add(key)
            merged.append({"messages": adapted})
            ru_added += 1
    counts["ru_honest_refusal"] = ru_added

    out_main = DATASETS_DIR / OUTPUT_NAME
    out_main.parent.mkdir(parents=True, exist_ok=True)
    with out_main.open("w", encoding="utf-8", newline="\n") as f:
        for row in merged:
            f.write(json.dumps(row, ensure_ascii=False) + "\n")

    for target_dir in (COLAB_DATASETS_DIR, WEBUI_DATASETS_DIR):
        target_dir.mkdir(parents=True, exist_ok=True)
        shutil.copy2(out_main, target_dir / OUTPUT_NAME)

    counts["total"] = len(merged)
    return counts


if __name__ == "__main__":
    stats = build_dataset()
    print(json.dumps(stats, ensure_ascii=False, indent=2))
