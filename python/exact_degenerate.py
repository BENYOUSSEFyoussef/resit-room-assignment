"""Exact optimum of the degenerate instances (paper, Section 5.4).

When all the students of a program share the same module set, the program is a single profile,
split at C_min into F full sub-profiles of C_min students and, if its size is not a multiple of
C_min, one remainder sub-profile. The sub-profiles of a program are then identical (except the
remainder) and the rooms of equal capacity are interchangeable, so the joint model can be
aggregated without loss of optimality: x[k, c, a, e] is the number of rooms of capacity c opened
for program k that hold a full sub-profiles and e (0 or 1) remainder. The model is solved with
CP-SAT in less than one second.

Usage:  python python/exact_degenerate.py groups/deg_G1.txt [groups/deg_G2.txt ...] [--nmod 7]
"""
import argparse
import json
import time
from collections import Counter

from ortools.sat.python import cp_model

CAP = [50, 40, 36, 36, 36, 36, 36, 36, 36, 36, 100, 90, 70, 50, 50, 36, 36, 36, 36, 65, 65, 65,
       36, 36, 36, 36, 36, 36, 36, 36, 36, 36, 36, 36, 32, 28]
CMIN = min(CAP)


def solve(group_file, nmod):
    progs = []
    for line in open(group_file):
        if not line.strip() or line.lstrip().startswith('#'):
            continue
        parts = line.split()
        with open(parts[0]) as f:
            s = sum(1 for row in f if len(row.strip()) >= nmod)
        full, rem = divmod(s, CMIN)
        progs.append((parts[1] if len(parts) > 1 else parts[0], s, full, rem))
    classes = sorted(Counter(CAP).items(), reverse=True)        # (capacity, number of rooms)
    m = cp_model.CpModel()
    x = {}
    for k, (_, _, full, rem) in enumerate(progs):
        for c, n in classes:
            for e in ([0, 1] if rem else [0]):
                for a in range(c // CMIN + 1):
                    if a + e > 0 and a * CMIN + e * rem <= c:
                        x[k, c, a, e] = m.NewIntVar(0, n, f'x_{k}_{c}_{a}_{e}')
    for c, n in classes:
        m.Add(sum(v for (k, cc, a, e), v in x.items() if cc == c) <= n)
    for k, (_, _, full, rem) in enumerate(progs):
        m.Add(sum(a * v for (kk, c, a, e), v in x.items() if kk == k) >= full)
        if rem:
            m.Add(sum(v for (kk, c, a, e), v in x.items() if kk == k and e == 1) >= 1)
    m.Minimize(sum(x.values()))
    sv = cp_model.CpSolver()
    sv.parameters.max_time_in_seconds = 600
    sv.parameters.num_workers = 2
    t0 = time.time()
    st = sv.Solve(m)
    per = [int(sum(sv.Value(v) for (kk, c, a, e), v in x.items() if kk == k)) for k in range(len(progs))]
    return {'group': group_file, 'status': sv.StatusName(st), 'rooms': int(sv.ObjectiveValue()),
            'bound': sv.BestObjectiveBound(), 'time_s': round(time.time() - t0, 2),
            'rooms_per_program': per, 'students_per_program': [p[1] for p in progs]}


if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('groups', nargs='+')
    ap.add_argument('--nmod', type=int, default=7)
    a = ap.parse_args()
    for g in a.groups:
        print(json.dumps(solve(g, a.nmod)))
