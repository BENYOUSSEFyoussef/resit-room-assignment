"""Exact solution of the resit room-assignment BILP with OR-Tools CP-SAT (Section 5.3, Table 6).

Joint model for one time-slot group (all programs at once), equivalent to the BILP of
Section 3.2, Eqs. (5)-(10) (w_kr = 1 when room r is opened for program k):

    min  sum_{k,r} w_kr
    s.t. sum_r y_pr = 1                                  for every sub-profile p
         y_pr <= w_{k(p) r}                              (room r opened for p's program)
         sum_k w_kr <= 1                                 (one program per room and slot)  <- new (M9)
         sum_{p in k} a_pm s_p y_pr <= C_r w_kr          for every program k, module m, room r
         y, w binary

Modes:
  joint       : the model above (true optimum of the group);
  sequential  : programs solved one by one to optimality, rooms of earlier programs blocked
                (sequential decomposition of Section 3.3, solved exactly);
Solver: OR-Tools CP-SAT; LP relaxation bound with GLOP.
"""
import argparse, json, math, sys, time
from collections import Counter

CAP = [50, 40, 36, 36, 36, 36, 36, 36, 36, 36, 100, 90, 70, 50, 50, 36, 36, 36,
       36, 65, 65, 65, 36, 36, 36, 36, 36, 36, 36, 36, 36, 36, 36, 36, 32, 28]


def read_program(path, nmod, split, reuse=True):
    cnt = Counter(l.strip()[:nmod] for l in open(path) if len(l.strip()) >= nmod)
    subs = []
    for comb, n in cnt.items():
        mods = [m for m in range(nmod) if (comb[m] == '1' or not reuse)]
        while n > 0:
            t = min(n, split)
            subs.append((comb, t, mods))
            n -= t
    return subs


def read_group(gfile, nmod, split, reuse=True):
    progs, names = [], []
    for line in open(gfile):
        line = line.strip()
        if not line or line.startswith('#'):
            continue
        p = line.split()
        progs.append(read_program(p[0], nmod, split, reuse))
        names.append(p[1] if len(p) > 1 else p[0])
    return progs, names


def capacity_lb(progs, nmod, cap, blocked=()):
    """Room lower bound per program: fewest rooms whose capacities cover its heaviest module."""
    free = sorted((c for r, c in enumerate(cap) if r not in blocked), reverse=True)
    out = []
    for subs in progs:
        need = max(sum(s for _, s, mods in subs if m in mods) for m in range(nmod))
        k, acc = 0, 0
        while acc < need and k < len(free):
            acc += free[k]; k += 1
        out.append(k)
    return out


def solve_cpsat(progs, nmod, cap, tlimit, workers, blocked=(), symmetry=True, hint=None):
    from ortools.sat.python import cp_model
    R = [r for r in range(len(cap)) if r not in blocked]
    K = len(progs)
    md = cp_model.CpModel()
    w = {(k, r): md.NewBoolVar(f'w{k}_{r}') for k in range(K) for r in R}
    y = {}
    for k, subs in enumerate(progs):
        for p, (_, s, mods) in enumerate(subs):
            for r in R:
                y[k, p, r] = md.NewBoolVar(f'y{k}_{p}_{r}')
                md.AddImplication(y[k, p, r], w[k, r])
            md.AddExactlyOne(y[k, p, r] for r in R)
        for r in R:
            for m in range(nmod):
                terms = [s * y[k, p, r] for p, (_, s, mods) in enumerate(subs) if m in mods]
                if terms:
                    md.Add(sum(terms) <= cap[r] * w[k, r])
            # a room opened for k must host at least one of its sub-profiles
            md.Add(sum(y[k, p, r] for p in range(len(subs))) >= w[k, r])
    for r in R:
        md.Add(sum(w[k, r] for k in range(K)) <= 1)
    if symmetry:  # identical-capacity rooms are used in index order
        by_cap = {}
        for r in R:
            by_cap.setdefault(cap[r], []).append(r)
        for rs in by_cap.values():
            for a, b in zip(rs, rs[1:]):
                md.Add(sum(w[k, a] for k in range(K)) >= sum(w[k, b] for k in range(K)))
    lbs = capacity_lb(progs, nmod, cap, blocked)
    md.Add(sum(w.values()) >= sum(lbs))
    md.Minimize(sum(w.values()))
    sv = cp_model.CpSolver()
    sv.parameters.max_time_in_seconds = tlimit
    sv.parameters.num_workers = workers
    t0 = time.time()
    st = sv.Solve(md)
    el = time.time() - t0
    res = {'status': sv.StatusName(st), 'time_s': round(el, 2), 'bound': sv.BestObjectiveBound(),
           'capacity_lb': sum(lbs), 'n_sub': sum(len(s) for s in progs)}
    if st in (cp_model.OPTIMAL, cp_model.FEASIBLE):
        res['obj'] = sv.ObjectiveValue()
        res['rooms_per_program'] = [sum(int(sv.Value(w[k, r])) for r in R) for k in range(K)]
        res['used'] = sorted(r for k in range(K) for r in R if sv.Value(w[k, r]))
    return res


def lp_bound(progs, nmod, cap, blocked=()):
    """LP relaxation of the joint model (GLOP)."""
    from ortools.linear_solver import pywraplp
    s = pywraplp.Solver.CreateSolver('GLOP')
    R = [r for r in range(len(cap)) if r not in blocked]
    K = len(progs)
    w = {(k, r): s.NumVar(0, 1, '') for k in range(K) for r in R}
    for k, subs in enumerate(progs):
        y = {(p, r): s.NumVar(0, 1, '') for p in range(len(subs)) for r in R}
        for p in range(len(subs)):
            s.Add(sum(y[p, r] for r in R) == 1)
            for r in R:
                s.Add(y[p, r] <= w[k, r])
        for r in R:
            for m in range(nmod):
                t = [sz * y[p, r] for p, (_, sz, mods) in enumerate(subs) if m in mods]
                if t:
                    s.Add(sum(t) <= cap[r] * w[k, r])
    for r in R:
        s.Add(sum(w[k, r] for k in range(K)) <= 1)
    s.Minimize(sum(w.values()))
    s.Solve()
    return s.Objective().Value()


if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('--group', required=True)
    ap.add_argument('--mode', default='joint', choices=['joint', 'sequential', 'lp'])
    ap.add_argument("--nmod", type=int, default=7)
    ap.add_argument('--time', type=float, default=3600)
    ap.add_argument('--workers', type=int, default=2)
    ap.add_argument('--noreuse', action='store_true')
    ap.add_argument('--caps', default='')
    ap.add_argument('--label', default='')
    a = ap.parse_args()
    cap = [int(x) for x in open(a.caps).read().split(',')] if a.caps else CAP
    progs, names = read_group(a.group, a.nmod, min(cap), reuse=not a.noreuse)
    out = {'label': a.label, 'group': a.group, 'mode': a.mode, 'reuse': not a.noreuse}
    if a.mode == 'lp':  # LP relaxation bound only (a few seconds)
        t0 = time.time()
        z = lp_bound(progs, a.nmod, cap)
        out.update({'lp_bound': round(z, 3), 'lower_bound': math.ceil(z - 1e-6), 'time_s': round(time.time() - t0, 2),
                    'n_sub': sum(len(s) for s in progs)})
    elif a.mode == 'joint':
        out.update(solve_cpsat(progs, a.nmod, cap, a.time, a.workers))
        try:
            out['lp_bound'] = round(lp_bound(progs, a.nmod, cap), 3)
        except Exception as e:  # pragma: no cover
            out['lp_bound'] = f'error: {e}'
    else:
        blocked, per, tot_t, status = set(), [], 0.0, []
        for k, subs in enumerate(progs):
            r = solve_cpsat([subs], a.nmod, cap, a.time / len(progs), a.workers, blocked=blocked)
            per.append(r.get('obj')); tot_t += r['time_s']; status.append(r['status'])
            blocked |= set(r.get('used', []))
        out.update({'rooms_per_program': per, 'obj': sum(x for x in per if x is not None),
                    'time_s': round(tot_t, 2), 'status': status})
    print(json.dumps(out))
