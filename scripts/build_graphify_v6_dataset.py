#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Triad-Omni v6.0 Graphify Knowledge + Harness SFT Dataset Builder
Собирает единый SFT-датасет для нового картриджа Xiaomi Mi 10T 5G (apollo):
1. Все статьи ARTICLES/*.md и cluster_docs/*.md (включая свежие 30, 47-53, PovaCam, 11_LOCAL_AGENT).
2. Структурированные знания о кодовой базе и архитектуре из graphify-out/graph.json и graphify-out/wiki/.
3. Проверенные Zero-CoT tool-calling диалоги (triad_omni_harness_sft.jsonl) и профильные SFT (REA, ГОСТ/IPC, Точка Плавления).
"""

import hashlib
import json
import sys
from collections import defaultdict
from pathlib import Path
from typing import Any, Dict, List

BASE_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

from build_sft_dataset import (
    ARTICLES_DIR,
    DOCS_DIR,
    SYSTEM_PROMPT,
    clean_markdown_text,
    extract_qa_from_markdown,
)

GRAPH_JSON = BASE_DIR / "graphify-out" / "graph.json"
WIKI_DIR = BASE_DIR / "graphify-out" / "wiki"
DATASETS_DIR = BASE_DIR / "datasets"
OUTPUT_FILE = DATASETS_DIR / "triad_omni_v6_graphify_sft.jsonl"

FOCUS_PREFIXES = (
    "PovaCam/",
    "android-ad-cleaner/",
    "melvin_src/",
    "scripts/omni_fast_router_v4_9.py",
    "scripts/re_agent.py",
    "scripts/re_swarm_judge.py",
    "scripts/start_brain.sh",
    "scripts/cartridge_manager.py",
    "colab_package/",
)


def extract_graphify_architecture_qa(graph_path: Path) -> List[Dict[str, str]]:
    """Извлекает реальные узлы и связи новых подпроектов из graphify-out/graph.json."""
    if not graph_path.exists():
        return []

    data = json.loads(graph_path.read_text(encoding="utf-8"))
    nodes = data.get("nodes", [])
    links = data.get("links", data.get("edges", []))

    node_by_id: Dict[str, Dict[str, Any]] = {}
    by_source: Dict[str, List[Dict[str, Any]]] = defaultdict(list)

    for node in nodes:
        nid = str(node.get("id", ""))
        node_by_id[nid] = node
        src = str(node.get("source_file", node.get("src", ""))).replace("\\", "/")
        if src and any(src.startswith(pref) for pref in FOCUS_PREFIXES):
            by_source[src].append(node)

    adj: Dict[str, List[str]] = defaultdict(list)
    for edge in links:
        u = str(edge.get("source", ""))
        v = str(edge.get("target", ""))
        rel = str(edge.get("relation", edge.get("type", "related")))
        if u in node_by_id and v in node_by_id:
            v_label = node_by_id[v].get("label", v)
            u_label = node_by_id[u].get("label", u)
            adj[u].append(f"{v_label} ({rel})")
            adj[v].append(f"{u_label} ({rel})")

    qa_pairs: List[Dict[str, str]] = []
    for src_file, file_nodes in sorted(by_source.items()):
        if len(file_nodes) < 2:
            continue

        symbols = []
        relations = []
        for n in file_nodes[:12]:
            label = str(n.get("label", n.get("id", ""))).strip()
            if label:
                symbols.append(label)
            nid = str(n.get("id", ""))
            for r in adj.get(nid, [])[:3]:
                if r not in relations:
                    relations.append(r)

        if not symbols:
            continue

        symbols_str = ", ".join(f"`{s}`" for s in symbols[:10])
        rel_str = "; ".join(relations[:8]) if relations else "внутренние вызовы модуля"
        answer = (
            f"Проверила по графу знаний `graphify-out` структуру файла `{src_file}`. "
            f"В нём зафиксированы {len(file_nodes)} узлов, ключевые символы: {symbols_str}. "
            f"Основные связи в архитектуре: {rel_str}."
        )
        qa_pairs.append({
            "instruction": f"Какие компоненты и связи зафиксированы в графе знаний для модуля `{src_file}`?",
            "response": answer,
        })

    return qa_pairs


def load_existing_jsonl(path: Path) -> List[Dict[str, Any]]:
    """Загружает готовые ChatML-диалоги из JSONL."""
    if not path.exists():
        return []
    items = []
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line:
            continue
        try:
            obj = json.loads(line)
            if isinstance(obj, dict) and "messages" in obj:
                items.append(obj)
        except json.JSONDecodeError:
            continue
    return items


def sample_hash(messages: List[Dict[str, Any]]) -> str:
    """Хеш для дедупликации по пользовательскому запросу и первому ответу."""
    key_parts = [
        f"{m.get('role', '')}:{m.get('content', '').strip().lower()[:300]}"
        for m in messages
        if m.get("role") != "system"
    ]
    return hashlib.sha256("|".join(key_parts).encode("utf-8")).hexdigest()


def build_v6_dataset() -> None:
    DATASETS_DIR.mkdir(parents=True, exist_ok=True)
    final_samples: List[Dict[str, Any]] = []
    seen = set()

    def add_sample(messages: List[Dict[str, Any]]) -> bool:
        h = sample_hash(messages)
        if h in seen:
            return False
        seen.add(h)
        final_samples.append({"messages": messages})
        return True

    # 1. Статьи и документация кластера (включая все свежие файлы)
    md_sources = sorted(list(ARTICLES_DIR.glob("*.md")) + list(DOCS_DIR.glob("*.md")))
    md_count = 0
    for src in md_sources:
        for pair in extract_qa_from_markdown(src):
            resp = pair["response"].strip()
            if len(resp) <= 80:
                continue
            msgs = [
                {"role": "system", "content": SYSTEM_PROMPT},
                {"role": "user", "content": pair["instruction"]},
                {"role": "assistant", "content": resp},
            ]
            if add_sample(msgs):
                md_count += 1

    # 2. Архитектура новых подпроектов из graphify-out/graph.json
    graph_qa = extract_graphify_architecture_qa(GRAPH_JSON)
    graph_count = 0
    for pair in graph_qa:
        msgs = [
            {"role": "system", "content": SYSTEM_PROMPT},
            {"role": "user", "content": pair["instruction"]},
            {"role": "assistant", "content": pair["response"]},
        ]
        if add_sample(msgs):
            graph_count += 1

    # 3. Именованные wiki-страницы из graphify-out/wiki/ (без мелких заглушек)
    wiki_count = 0
    if WIKI_DIR.exists():
        for wfile in sorted(WIKI_DIR.glob("*.md")):
            if wfile.name.startswith("Community_"):
                continue
            text = clean_markdown_text(wfile.read_text(encoding="utf-8"))
            if len(text) < 200:
                continue
            msgs = [
                {"role": "system", "content": SYSTEM_PROMPT},
                {"role": "user", "content": f"Расскажи об архитектуре и назначении компонента `{wfile.stem}` из базы знаний Graphify."},
                {"role": "assistant", "content": text[:2800]},
            ]
            if add_sample(msgs):
                wiki_count += 1

    # 4. Zero-CoT Harness + профильные SFT-датасеты
    aux_files = [
        DATASETS_DIR / "triad_omni_harness_sft.jsonl",
        DATASETS_DIR / "rea_sft.jsonl",
        DATASETS_DIR / "standards_sft.jsonl",
        DATASETS_DIR / "tochka_plavleniya_sft.jsonl",
    ]
    aux_count = 0
    for aux in aux_files:
        for obj in load_existing_jsonl(aux):
            if add_sample(obj["messages"]):
                aux_count += 1

    # Запись итогового датасета
    total_chars = 0
    with open(OUTPUT_FILE, "w", encoding="utf-8") as f:
        for item in final_samples:
            line = json.dumps(item, ensure_ascii=False)
            f.write(line + "\n")
            total_chars += len(line)

    # Синхронизация в web_ui/datasets и colab_package/datasets
    import shutil
    for target_dir in (BASE_DIR / "web_ui" / "datasets", BASE_DIR / "colab_package" / "datasets"):
        target_dir.mkdir(parents=True, exist_ok=True)
        shutil.copy2(OUTPUT_FILE, target_dir / OUTPUT_FILE.name)

    est_tokens = int(total_chars / 2.8)
    print(f"✅ Собран датасет: {OUTPUT_FILE}")
    print(f"   • Из ARTICLES + cluster_docs ({len(md_sources)} файлов): {md_count} сэмплов")
    print(f"   • Из graphify-out/graph.json (новые подпроекты): {graph_count} сэмплов")
    print(f"   • Из graphify-out/wiki (компоненты): {wiki_count} сэмплов")
    print(f"   • Из Harness / REA / ГОСТ / Точка Плавления: {aux_count} сэмплов")
    print(f"   • ИТОГО уникальных сэмплов: {len(final_samples)} (~{est_tokens:,} токенов, {OUTPUT_FILE.stat().st_size / 1024:.1f} КБ)")


if __name__ == "__main__":
    build_v6_dataset()
