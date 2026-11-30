import csv
import json
from collections import Counter
from itertools import combinations
import numpy as np

# Real draws extracted directly from OnePlus Nord N10 Ozon "Фортуната"
draws = [
    {"date": "2026-11-26", "yellow": [10, 15, 17, 19, 20, 31, 32], "pink": 4, "jackpot_won": False},
    {"date": "2026-11-23", "yellow": [14, 18, 19, 27, 32, 33, 35], "pink": 54, "jackpot_won": False},
    {"date": "2026-11-19", "yellow": [12, 19, 21, 23, 24, 27, 34], "pink": 46, "jackpot_won": False},
    {"date": "2026-11-16", "yellow": [5, 7, 8, 17, 25, 29, 33], "pink": 13, "jackpot_won": False},
    {"date": "2026-11-13", "yellow": [5, 8, 17, 19, 21, 23, 24], "pink": 48, "jackpot_won": False},
    {"date": "2026-11-09", "yellow": [2, 9, 11, 17, 23, 27, 34], "pink": 18, "jackpot_won": False},
    {"date": "2026-11-05", "yellow": [6, 13, 17, 19, 20, 21, 23], "pink": 45, "jackpot_won": True},
    {"date": "2026-11-02", "yellow": [2, 5, 8, 10, 12, 15, 33], "pink": 40, "jackpot_won": False},
    {"date": "2026-10-29", "yellow": [9, 12, 20, 23, 30, 33, 35], "pink": 9, "jackpot_won": True},
    {"date": "2026-10-26", "yellow": [2, 7, 10, 11, 18, 20, 33], "pink": 10, "jackpot_won": False},
    {"date": "2026-10-23", "yellow": [10, 13, 14, 15, 18, 21, 25], "pink": 34, "jackpot_won": False},
    {"date": "2026-10-19", "yellow": [14, 19, 23, 27, 29, 30, 33], "pink": 15, "jackpot_won": True},
    {"date": "2026-10-12", "yellow": [4, 6, 10, 25, 29, 31, 34], "pink": 38, "jackpot_won": False},
]

# Save to CSV
csv_path = "screenshots/ozon_fortunata_history.csv"
with open(csv_path, "w", newline="", encoding="utf-8") as f:
    writer = csv.writer(f)
    writer.writerow(["date", "ball_1", "ball_2", "ball_3", "ball_4", "ball_5", "ball_6", "ball_7", "pink_bonus", "jackpot_won"])
    for d in draws:
        writer.writerow([d["date"]] + d["yellow"] + [d["pink"], d["jackpot_won"]])

print(f"Saved {len(draws)} draws to {csv_path}")

# Frequency analysis
all_yellow = [b for d in draws for b in d["yellow"]]
all_pink = [d["pink"] for d in draws]

freq_yellow = Counter(all_yellow)
freq_pink = Counter(all_pink)

# Pair frequencies
pair_counter = Counter()
for d in draws:
    for pair in combinations(sorted(d["yellow"]), 2):
        pair_counter[pair] += 1

print("\n--- ТОП-10 НАИБОЛЕЕ ЧАСТЫХ ЖЁЛТЫХ ЧИСЕЛ ---")
for num, cnt in freq_yellow.most_common(10):
    pct = (cnt / len(draws)) * 100
    print(f"Число {num:2d}: {cnt} раз ({pct:.1f}% тиражей)")

print("\n--- ТОП-5 НАИБОЛЕЕ ЧАСТЫХ ПАР ---")
for pair, cnt in pair_counter.most_common(5):
    print(f"Пара {pair}: {cnt} раз")

print("\n--- РОЗОВЫЕ БОНУС-ЧИСЛА ---")
for num, cnt in freq_pink.most_common(5):
    print(f"Розовый {num:2d}: {cnt} раз")

# Statistical test: chi-square on yellow balls
# Total numbers range: observed min 2, max 35 -> total 35 balls (standard 7 of 35 lotto format)
total_possible = 35
total_draws_count = len(draws)
expected_freq = (total_draws_count * 7) / total_possible
chi2 = sum(((freq_yellow.get(i, 0) - expected_freq) ** 2) / expected_freq for i in range(1, total_possible + 1))
print(f"\n--- МАТЕМАТИЧЕСКИЙ АНАЛИЗ РАВНОМЕРНОСТИ ---")
print(f"Формат лотереи: 7 из 35 (+1 бонусный шар)")
print(f"Теоретическое матожидание выпадения: {expected_freq:.2f} раз на шар")
print(f"Хи-квадрат критерий: {chi2:.2f} (df={total_possible - 1})")
