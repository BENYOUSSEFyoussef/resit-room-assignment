"""Lower bound of the limitations paragraph of the Conclusion: rooms needed when each program only has to seat its largest module.

All the students of a program who attend a module sit at the same time, in rooms of that program (a room
serves one program during the whole time slot). The rooms of a program must therefore have a total
capacity at least equal to the number of its students in its most demanding module. This script computes
the smallest number of rooms that satisfies this condition for all the programs of a group. Rooms of
equal capacity are interchangeable, so the model counts, for each program and each capacity value, the
rooms given to the program; it is solved with CP-SAT in less than one second.

Its optimum is a lower bound on the number of rooms of any assignment of the group: of the joint model,
whatever the splitting of the profiles, of assignments of individual students without splitting, and even
of per-period assignments, as in the classroom assignment literature, in which a student may sit in a
different room for each module. When it equals the optimum R* of the joint model, neither the splitting
nor the single-room requirement costs any room.

With --seats, the script also computes the smallest and the largest total capacity of the rooms over the
solutions of this relaxation that use exactly the bound number of rooms. Every plan of the joint model with
that number of rooms is such a solution, so its opened capacity lies between these two values.

With --rooms FILE, the room set of Table 1 is replaced by the capacities listed in FILE (one integer per
room), and --nmod M sets another number of modules.

Usage:  python python/per_period_bound.py groups/G1.txt [groups/G2.txt ...] [--nmod 7] [--seats] [--rooms FILE]
"""
import argparse
import json
import time
from collections import Counter

from ortools.sat.python import cp_model

CAP = [50, 40, 36, 36, 36, 36, 36, 36, 36, 36, 100, 90, 70, 50, 50, 36, 36, 36, 36, 65, 65, 65,
       36, 36, 36, 36, 36, 36, 36, 36, 36, 36, 36, 36, 32, 28]


def largest_modules(group_file, nmod):
    names, peaks = [], []
    for line in open(group_file):
        if not line.strip() or line.lstrip().startswith('#'):
            continue
        parts = line.split()
        demand = [0] * nmod
        with open(parts[0]) as f:
            for row in f:
                row = row.strip()
                if len(row) >= nmod:
                    for m in range(nmod):
                        demand[m] += row[m] == '1'
        names.append(parts[1] if len(parts) > 1 else parts[0])
        peaks.append(max(demand))                  # students of the program in its largest module
    return names, peaks


def model(peaks, rooms=None, seats=None):
    """rooms=None: minimize the number of rooms; otherwise exactly `rooms` rooms, and seats='min'/'max'."""
    classes = sorted(Counter(CAP).items(), reverse=True)        # (capacity, number of rooms)
    if sum(n for _, n in classes) < len(peaks):
        raise ValueError('fewer rooms than programs')
    m = cp_model.CpModel()
    y = {(k, c): m.NewIntVar(0, n, f'y_{k}_{c}') for k in range(len(peaks)) for c, n in classes}
    for c, n in classes:
        m.Add(sum(y[k, c] for k in range(len(peaks))) <= n)
    for k, p in enumerate(peaks):
        m.Add(sum(c * y[k, c] for c, _ in classes) >= p)
    capacity = sum(c * y[k, c] for k in range(len(peaks)) for c, _ in classes)
    if rooms is None:
        m.Minimize(sum(y.values()))
    else:
        m.Add(sum(y.values()) == rooms)
        (m.Minimize if seats == 'min' else m.Maximize)(capacity)
    sv = cp_model.CpSolver()
    sv.parameters.max_time_in_seconds = 600
    sv.parameters.num_workers = 2
    st = sv.Solve(m)
    return sv, st, y, classes


def solve(group_file, nmod, seats=False):
    names, peaks = largest_modules(group_file, nmod)
    t0 = time.time()
    sv, st, y, classes = model(peaks)
    per = [int(sum(sv.Value(y[k, c]) for c, _ in classes)) for k in range(len(peaks))]
    out = {'group': group_file, 'status': sv.StatusName(st), 'rooms': int(sv.ObjectiveValue()),
           'bound': sv.BestObjectiveBound(), 'time_s': round(time.time() - t0, 2),
           'largest_module_per_program': dict(zip(names, peaks)), 'rooms_per_program': dict(zip(names, per))}
    if seats:
        rng = []
        for sense in ['min', 'max']:
            sv2, st2, _, _ = model(peaks, out['rooms'], sense)
            assert sv2.StatusName(st2) == 'OPTIMAL'
            rng.append(int(sv2.ObjectiveValue()))
        out['opened_capacity_range'] = rng
    return out


if __name__ == '__main__':
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('groups', nargs='+')
    ap.add_argument('--nmod', type=int, default=7)
    ap.add_argument('--seats', action='store_true')
    ap.add_argument('--rooms', default='')
    a = ap.parse_args()
    if a.rooms:
        CAP[:] = [int(x) for x in open(a.rooms).read().split()]
    for g in a.groups:
        print(json.dumps(solve(g, a.nmod, a.seats)), flush=True)
