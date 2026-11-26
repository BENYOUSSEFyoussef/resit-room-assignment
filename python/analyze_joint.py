"""Statistics of the paper (Tables 4 to 8 and the sensitivity analysis of Section 5.1) from the CSV
files written by the Java experiments (all the methods assign the programs of a time slot jointly).

Usage:  python python/analyze_joint.py [RESULTS_FOLDER]          (default: results)

Expected files (missing ones are skipped):
  Table 4-6   results_ACO_joint.csv, results_SA_joint.csv, results_GA_joint.csv,
              results_GAHC_joint.csv, results_ARR-JSA.csv
  Table 7     results_<method>_deg.csv (runs on groups/deg_G*.txt with -Dtag=_deg)
  Table 8     results_ARR-JSA_noreuse.csv, results_ARR-JSA_noaggregate.csv, results_ARR-JSA_noexclusive.csv
  Sensitivity results_ACO_joint_ab11.csv, results_ACO_joint_ab21.csv, results_SA_joint_a099.csv,
              results_SA_joint_a0995.csv, results_ARR-JSA_a099.csv, results_ARR-JSA_a0995.csv,
              results_GA_joint_pc05.csv, results_GA_joint_pc09.csv
Wilcoxon signed-rank test (zero_method='zsplit'), runs paired by seed, Holm correction within each
group; Mann-Whitney U test with the same correction as a check.
"""
import os, sys
import numpy as np, pandas as pd
from scipy import stats

DIR = sys.argv[1] if len(sys.argv) > 1 else 'results'
R_STAR = {'G1': 14, 'G2': 17, 'G3': 15, 'G4': 13}           # optimum of the joint model (CP-SAT)
R0 = {'G1': 30, 'G2': 27, 'G3': 26, 'G4': 25}               # optimum of the degenerate groups
MAIN = {'ACO': 'ACO_joint', 'SA': 'SA_joint', 'GA': 'GA_joint', 'GA+HC': 'GAHC_joint', 'ARR-JSA': 'ARR-JSA'}

def load(name):
    f = os.path.join(DIR, f'results_{name}.csv')
    if not os.path.exists(f): return None
    d = pd.read_csv(f)
    d['group'] = d.group.str.replace('deg_', '', regex=False)
    bad = d[(d.capacity_violations > 0) | (d.unassigned > 0)]
    if len(bad): print(f'  WARNING {name}: {len(bad)} runs with a capacity violation or an unassigned sub-profile')
    return d
def runs(d, g):
    x = d[d.group == g].sort_values('seed'); assert list(x.seed) == list(range(1, 31)), g; return x
def holm(p):
    p = np.asarray(p, float); n = len(p); adj = np.empty(n); run = 0.0
    for i, j in enumerate(np.argsort(p)):
        run = max(run, (n - i) * p[j]); adj[j] = min(1.0, run)
    return adj
def wil(a, b):
    d = np.asarray(a) - np.asarray(b); return 1.0 if np.all(d == 0) else stats.wilcoxon(d, zero_method='zsplit').pvalue
def mw(a, b):
    return 1.0 if len(set(a) | set(b)) == 1 else stats.mannwhitneyu(a, b, alternative='two-sided').pvalue

D = {m: load(f) for m, f in MAIN.items()}
if all(v is not None for v in D.values()):
    print('Table 4: mean, min, max, sd of the rooms; mean and sd of the time; runs at R*; mean gap (Table 6)')
    for g in R_STAR:
        for m, d in D.items():
            x = runs(d, g)
            print(f'  {g} {m:8s} {x.rooms.mean():6.2f} {x.rooms.min():3d} {x.rooms.max():3d} {x.rooms.std():5.2f}'
                  f'   T {x.time_s.mean():6.1f} ± {x.time_s.std():4.1f}   at R* {(x.rooms == R_STAR[g]).sum():2d}'
                  f'   gap {100 * (x.rooms.mean() - R_STAR[g]) / R_STAR[g]:5.1f}%')
    print('Table 5: Holm-adjusted p (Wilcoxon / Mann-Whitney)')
    fams = [[('SA', 'ACO'), ('SA', 'GA'), ('SA', 'GA+HC'), ('ACO', 'GA'), ('ACO', 'GA+HC'), ('GA', 'GA+HC')],
            [('ARR-JSA', m) for m in ['ACO', 'SA', 'GA', 'GA+HC']]]
    for fam in fams:
        res = {}
        for g in R_STAR:
            a = [(runs(D[x], g).rooms.values, runs(D[y], g).rooms.values) for x, y in fam]
            for (pair, pw, pm) in zip(fam, holm([wil(u, v) for u, v in a]), holm([mw(u, v) for u, v in a])):
                res.setdefault(pair, []).append(f'{pw:.3f}/{pm:.3f}')
        for pair, v in res.items(): print(f'  {pair[0]} vs {pair[1]:6s} ' + '  '.join(v))

dg = {m: load(f + '_deg') for m, f in MAIN.items()}
if all(v is not None for v in dg.values()):
    print('Table 7: degenerate groups, mean rooms (runs at R*_0), mean time')
    for g in R0:
        print(f'  {g} ' + '  '.join(f'{m} {runs(d, g).rooms.mean():.2f} ({(runs(d, g).rooms == R0[g]).sum()}) {runs(d, g).time_s.mean():.1f}s'
                                    for m, d in dg.items()))

ab = {'without dynamic seat reuse': load('ARR-JSA_noreuse'), 'without profile aggregation': load('ARR-JSA_noaggregate'),
      'without program exclusivity': load('ARR-JSA_noexclusive')}
if D['ARR-JSA'] is not None and all(v is not None for v in ab.values()):
    print('Table 8: ablation of ARR-JSA (Holm over the two feasible variants within each group)')
    for g in R_STAR:
        c = runs(D['ARR-JSA'], g)
        feas = ['without dynamic seat reuse', 'without profile aggregation']
        p = holm([wil(runs(ab[k], g).rooms.values, c.rooms.values) for k in feas])
        line = f'  {g} complete {c.rooms.mean():.2f} ({c.time_s.mean():.1f}s)'
        for k, q in zip(feas, p):
            x = runs(ab[k], g); line += f' | {k} {x.rooms.mean():.2f} p={q:.4f} at bound {(x.rooms == x.rooms.min()).sum()} ({x.time_s.mean():.1f}s)'
        x = runs(ab['without program exclusivity'], g)
        line += f' | without exclusivity {x.rooms.mean():.2f} distinct, {x.rooms_summed.mean():.2f} summed, runs with a shared room {(x.shared_rooms > 0).sum()}'
        print(line)

print('Sensitivity (mean rooms; Holm over the two alternative values within each group)')
for base, alts in [('ACO_joint', ['ab11', 'ab21']), ('SA_joint', ['a099', 'a0995']), ('ARR-JSA', ['a099', 'a0995']), ('GA_joint', ['pc05', 'pc09'])]:
    b = load(base); A = [load(f'{base}_{a}') for a in alts]
    if b is None or any(a is None for a in A): continue
    for g in R_STAR:
        p = holm([wil(runs(a, g).rooms.values, runs(b, g).rooms.values) for a in A])
        print(f'  {base:9s} {g} default {runs(b, g).rooms.mean():.2f} ' + ' '.join(
            f'{n} {runs(a, g).rooms.mean():.2f} (p={q:.3f})' for n, a, q in zip(alts, A, p)))
