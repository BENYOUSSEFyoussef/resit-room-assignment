"""Effect of the program order on the sequential framework (limitations paragraph of the Conclusion).

For every order of the programs of a group, the programs are solved one after the other to optimality
with CP-SAT, the rooms opened for the previous programs being blocked (exact version of the sequential
decomposition mentioned in Section 3.3 of the paper), and the total number of rooms is recorded. Two rules choose the
rooms of a program among its room sets of minimum size:
  arbitrary : the set returned by the solver (one worker, hence reproducible);
  smallest  : lexicographic objective, fewest rooms first, then smallest total capacity, so that the
              largest rooms remain available to the following programs.
Identical sub-problems (same program, same blocked rooms) are solved only once.

Usage:  python python/order_study.py groups/G1.txt [--rule arbitrary|smallest] [--nmod 7] [--out orders.jsonl]
Prints the range and the distribution of the number of rooms over all the orders, and the number of rooms
obtained with the order of the group file (the order of Table 3 for the groups of the paper).
"""
import argparse
import itertools
import json
import os
import sys
import time
from collections import Counter

from ortools.sat.python import cp_model

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from exact_cpsat import CAP, read_group, capacity_lb  # noqa: E402


def solve_program(subs, blocked, nmod, rule, tlimit=120):
    """Rooms of one program, the rooms in `blocked` being unavailable: (number of rooms, rooms, status)."""
    R = [r for r in range(len(CAP)) if r not in blocked]
    md = cp_model.CpModel()
    w = {r: md.NewBoolVar(f'w{r}') for r in R}
    y = {}
    for p, (_, s, mods) in enumerate(subs):
        for r in R:
            y[p, r] = md.NewBoolVar(f'y{p}_{r}')
            md.AddImplication(y[p, r], w[r])
        md.AddExactlyOne(y[p, r] for r in R)
    for r in R:
        for m in range(nmod):
            terms = [s * y[p, r] for p, (_, s, mods) in enumerate(subs) if m in mods]
            if terms:
                md.Add(sum(terms) <= CAP[r] * w[r])
        md.Add(sum(y[p, r] for p in range(len(subs))) >= w[r])
    by_cap = {}
    for r in R:
        by_cap.setdefault(CAP[r], []).append(r)
    for rooms in by_cap.values():               # identical rooms are used in index order
        for a, b in zip(rooms, rooms[1:]):
            md.Add(w[a] >= w[b])
    md.Add(sum(w.values()) >= capacity_lb([subs], nmod, CAP, blocked)[0])
    if rule == 'arbitrary':
        md.Minimize(sum(w.values()))
    else:                                        # 10000 > total capacity: the number of rooms comes first
        md.Minimize(sum((10000 + CAP[r]) * w[r] for r in R))
    solver = cp_model.CpSolver()
    solver.parameters.max_time_in_seconds = tlimit
    solver.parameters.num_workers = 1
    status = solver.Solve(md)
    used = frozenset(r for r in R if solver.Value(w[r]))
    return len(used), used, solver.StatusName(status)


def main():
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('group')
    ap.add_argument('--rule', default='arbitrary', choices=['arbitrary', 'smallest'])
    ap.add_argument('--nmod', type=int, default=7)
    ap.add_argument('--out', default='')
    a = ap.parse_args()
    progs, names = read_group(a.group, a.nmod, min(CAP))
    memo, totals, file_order, t0 = {}, [], None, time.time()
    f = open(a.out, 'w') if a.out else None
    for perm in itertools.permutations(range(len(progs))):
        blocked, per, optimal = frozenset(), [], True
        for k in perm:
            if (k, blocked) not in memo:
                memo[k, blocked] = solve_program(progs[k], blocked, a.nmod, a.rule)
            n, used, status = memo[k, blocked]
            optimal &= status == 'OPTIMAL'
            per.append(n)
            blocked = blocked | used
        totals.append(sum(per))
        if list(perm) == list(range(len(progs))):
            file_order = sum(per)
        if f:
            f.write(json.dumps({'order': [names[k] for k in perm], 'rooms_per_program': per,
                                'total': sum(per), 'optimal': optimal}) + '\n')
    if f:
        f.close()
    print(json.dumps({'group': a.group, 'rule': a.rule, 'orders': len(totals), 'min': min(totals),
                      'max': max(totals), 'mean': round(sum(totals) / len(totals), 2),
                      'distribution': dict(sorted(Counter(totals).items())), 'file_order': file_order,
                      'subproblems_solved': len(memo), 'time_s': round(time.time() - t0, 1)}))


if __name__ == '__main__':
    main()
