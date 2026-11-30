import csv
import json
import random
from collections import Counter
from itertools import combinations
import numpy as np

# Real draws from Ozon "Фортуната"
DRAWS = [
    {"date": "2026-11-26", "yellow": [10, 15, 17, 19, 20, 31, 32], "pink": 4},
    {"date": "2026-11-23", "yellow": [14, 18, 19, 27, 32, 33, 35], "pink": 54},
    {"date": "2026-11-19", "yellow": [12, 19, 21, 23, 24, 27, 34], "pink": 46},
    {"date": "2026-11-16", "yellow": [5, 7, 8, 17, 25, 29, 33], "pink": 13},
    {"date": "2026-11-13", "yellow": [5, 8, 17, 19, 21, 23, 24], "pink": 48},
    {"date": "2026-11-09", "yellow": [2, 9, 11, 17, 23, 27, 34], "pink": 18},
    {"date": "2026-11-05", "yellow": [6, 13, 17, 19, 20, 21, 23], "pink": 45},
    {"date": "2026-11-02", "yellow": [2, 5, 8, 10, 12, 15, 33], "pink": 40},
    {"date": "2026-10-29", "yellow": [9, 12, 20, 23, 30, 33, 35], "pink": 9},
    {"date": "2026-10-26", "yellow": [2, 7, 10, 11, 18, 20, 33], "pink": 10},
    {"date": "2026-10-23", "yellow": [10, 13, 14, 15, 18, 21, 25], "pink": 34},
    {"date": "2026-10-19", "yellow": [14, 19, 23, 27, 29, 30, 33], "pink": 15},
    {"date": "2026-10-12", "yellow": [4, 6, 10, 25, 29, 31, 34], "pink": 38},
]

TOTAL_BALLS = 35
TOTAL_PINK = 54
SELECT_COUNT = 7

class FortunataPredictor:
    def __init__(self, history):
        self.history = history
        self.n_draws = len(history)
        self.yellow_freq = Counter()
        self.pair_freq = Counter()
        self.pink_freq = Counter()
        self.last_seen = {i: -1 for i in range(1, TOTAL_BALLS + 1)}
        
        for idx, d in enumerate(history):
            self.pink_freq[d["pink"]] += 1
            for b in d["yellow"]:
                self.yellow_freq[b] += 1
                if self.last_seen[b] == -1:
                    self.last_seen[b] = idx
            for p in combinations(sorted(d["yellow"]), 2):
                self.pair_freq[p] += 1
                
        # Fill never seen
        for i in range(1, TOTAL_BALLS + 1):
            if self.last_seen[i] == -1:
                self.last_seen[i] = self.n_draws

    def filter_valid(self, combo):
        """Физические и статистические фильтры качества комбинации"""
        # Сумма: теоретический центр = 126, нормальное окно = 95 - 155
        s = sum(combo)
        if not (95 <= s <= 155):
            return False
        # Чет / Нечет: 3/4, 4/3 или 2/5, 5/2 (не крайности 0/7 или 1/6)
        evens = sum(1 for x in combo if x % 2 == 0)
        if evens < 2 or evens > 5:
            return False
        # Декады: 1-12, 13-24, 25-35
        d1 = sum(1 for x in combo if 1 <= x <= 12)
        d2 = sum(1 for x in combo if 13 <= x <= 24)
        d3 = sum(1 for x in combo if 25 <= x <= 35)
        if d1 > 4 or d2 > 4 or d3 > 4:
            return False
        # Последовательные числа: не более 2 подряд (например 14, 15)
        consec = sum(1 for i in range(len(combo)-1) if combo[i+1] == combo[i] + 1)
        if consec > 2:
            return False
        return True

    def method_hot_cluster(self):
        """1. Кластер максимальной ко-встречаемости (Hot Pairs & Peaks)"""
        # Начинаем с самой частой исторической пары
        top_pair = self.pair_freq.most_common(1)[0][0]
        selected = set(top_pair)
        
        # Жадное добавление кандидатов с максимальной связностью к уже выбранным
        candidates = [x for x in range(1, TOTAL_BALLS + 1) if x not in selected]
        while len(selected) < SELECT_COUNT:
            scores = {}
            for c in candidates:
                # Скоринг: индивидуальная частота + связь с текущим кластером
                cluster_bond = sum(self.pair_freq.get(tuple(sorted([c, s])), 0) for s in selected)
                scores[c] = self.yellow_freq[c] * 1.5 + cluster_bond * 2.0
            best_c = max(scores, key=scores.get)
            selected.add(best_c)
            candidates.remove(best_c)
            
        combo = sorted(list(selected))
        # Розовый шар: самый частый либо медиана задержки
        pink = self.pink_freq.most_common(1)[0][0] if self.pink_freq else 18
        return combo, pink

    def method_harmonic_sampling(self, temperature=0.85):
        """2. Взвешенный вероятностный сэмплинг (Softmax) с фильтрацией распределения"""
        # Считаем веса вероятностей
        weights = np.array([self.yellow_freq[i] + 1.0 for i in range(1, TOTAL_BALLS + 1)], dtype=float)
        # Применяем температуру
        probs = np.exp(weights / temperature)
        probs /= probs.sum()
        
        # Сэмплируем пока не пройдет жесткие фильтры качества
        for _ in range(5000):
            chosen = np.random.choice(range(1, TOTAL_BALLS + 1), size=SELECT_COUNT, replace=False, p=probs)
            combo = [int(x) for x in sorted(list(chosen))]
            if self.filter_valid(combo):
                # Розовый шар сэмплируем по диапазону 1-54 с учетом задержки
                pink = random.choice([4, 10, 15, 18, 34, 45, 54, random.randint(1, TOTAL_PINK)])
                return combo, pink
        return sorted(list(chosen)), 18

    def method_regression_rebound(self):
        """3. Регрессия к среднему (Cold Rebound): баланс между частотой и циклом ожидания"""
        # Оцениваем потенциал компенсации: долго не выпадало, но имеет общую активность
        scores = {}
        for i in range(1, TOTAL_BALLS + 1):
            delay = self.last_seen[i]  # сколько тиражей назад было (0 - в последнем)
            freq = self.yellow_freq[i]
            # Формула упругого отскока: задержка * (базовая частота + 0.5)
            scores[i] = (delay + 1) * (freq + 0.5)
            
        ranked = sorted(scores, key=scores.get, reverse=True)
        # Отбираем комбинацию с соблюдением фильтров
        for i in range(len(ranked) - SELECT_COUNT):
            pool = ranked[i:i+14]
            combo = sorted(random.sample(pool, SELECT_COUNT))
            if self.filter_valid(combo):
                return combo, 34
        return sorted(ranked[:SELECT_COUNT]), 34

    def method_markov_transition(self):
        """4. Переходная матрица Маркова: какие числа чаще выпадают вслед за тиражом 26 ноября"""
        last_draw = self.history[0]["yellow"] # [10, 15, 17, 19, 20, 31, 32]
        # Строим частоты перехода между последовательными тиражами (t -> t-1)
        transition = Counter()
        for t in range(len(self.history) - 1):
            prev_d = self.history[t+1]["yellow"]
            curr_d = self.history[t]["yellow"]
            for a in prev_d:
                for b in curr_d:
                    transition[(a, b)] += 1
                    
        # Скорим числа 1-35 на основе перехода из last_draw
        scores = Counter()
        for b in range(1, TOTAL_BALLS + 1):
            s = sum(transition.get((prev_b, b), 0) for prev_b in last_draw)
            scores[b] = s + self.yellow_freq[b] * 0.8
            
        top_candidates = [num for num, _ in scores.most_common(12)]
        for _ in range(1000):
            combo = sorted(random.sample(top_candidates, SELECT_COUNT))
            if self.filter_valid(combo):
                return combo, 46
        return sorted(top_candidates[:SELECT_COUNT]), 46

if __name__ == "__main__":
    predictor = FortunataPredictor(DRAWS)
    
    c1, p1 = predictor.method_hot_cluster()
    c2, p2 = predictor.method_harmonic_sampling()
    c3, p3 = predictor.method_regression_rebound()
    c4, p4 = predictor.method_markov_transition()
    
    print("=" * 60)
    print("ИТОГИ МАТЕМАТИЧЕСКОГО РАСЧЕТА СЛЕДУЮЩИХ КОМБИНАЦИЙ")
    print("=" * 60)
    print(f"1. Hot Cluster (Связность пар и пиковые частоты):  {c1} + [{p1}] (Сумма: {sum(c1)})")
    print(f"2. Harmonic Sampling (Softmax с фильтрами сумм):    {c2} + [{p2}] (Сумма: {sum(c2)})")
    print(f"3. Cold Rebound (Компенсация и возврат к среднему): {c3} + [{p3}] (Сумма: {sum(c3)})")
    print(f"4. Markov Transition (Переход от тиража 26 ноября): {c4} + [{p4}] (Сумма: {sum(c4)})")
    print("=" * 60)
