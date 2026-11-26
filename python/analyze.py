"""Statistics of the paper (Tables 4 and 5) from the CSV files written by the Java experiments.

Usage:  python python/analyze.py results/results_*.csv

For each group and algorithm: mean, min, max and standard deviation of the number of rooms,
mean and standard deviation of the running time. For each group and pair of algorithms:
Wilcoxon signed-rank test (runs paired by seed) and Mann-Whitney U test, both with Holm
correction, and the Vargha-Delaney effect size A12. Friedman test across the groups.
"""
import sys, itertools
import numpy as np
import pandas as pd
from scipy import stats


def a12(x, y):
    """Probability that a run of x uses FEWER rooms than a run of y (ties count 1/2)."""
    x, y = np.asarray(x), np.asarray(y)
    return ((x[:, None] < y[None, :]).sum() + 0.5 * (x[:, None] == y[None, :]).sum()) / (len(x) * len(y))


def holm(p):
    p = np.asarray(p, float); n = len(p); adj = np.empty(n); run = 0.0
    for i, j in enumerate(np.argsort(p)):
        run = max(run, (n - i) * p[j]); adj[j] = min(1.0, run)
    return adj


def main(paths):
    df = pd.concat([pd.read_csv(p) for p in paths], ignore_index=True)
    bad = df[(df.capacity_violations != 0) | (df.unassigned != 0)]
    print(f'{len(df)} runs, {len(bad)} with a capacity violation or an unassigned sub-profile\n')

    summ = df.groupby(['group', 'algorithm']).agg(
        runs=('rooms', 'size'), R_mean=('rooms', 'mean'), R_min=('rooms', 'min'), R_max=('rooms', 'max'),
        R_sd=('rooms', lambda v: v.std(ddof=1)), T_mean=('time_s', 'mean'), T_sd=('time_s', lambda v: v.std(ddof=1)))
    print(summ.round(2).to_string(), '\n')

    rows = []
    for g, d in df.groupby('group'):
        res = []
        for a, b in itertools.combinations(sorted(d.algorithm.unique()), 2):
            xa = d[d.algorithm == a].set_index('seed')['rooms']; xb = d[d.algorithm == b].set_index('seed')['rooms']
            common = xa.index.intersection(xb.index); diff = (xa[common] - xb[common]).values
            pw = 1.0 if np.all(diff == 0) else stats.wilcoxon(diff, zero_method='zsplit').pvalue
            pm = 1.0 if (np.all(xa.values == xa.values[0]) and np.all(xb.values == xa.values[0])) \
                else stats.mannwhitneyu(xa.values, xb.values, alternative='two-sided').pvalue
            res.append([g, a, b, round(xa.mean() - xb.mean(), 3), pw, pm, round(a12(xa.values, xb.values), 3)])
        if res:
            for r, qw, qm in zip(res, holm([r[4] for r in res]), holm([r[5] for r in res])):
                rows.append(r + [round(qw, 4), round(qm, 4)])
    pw = pd.DataFrame(rows, columns=['group', 'A', 'B', 'meanA-meanB', 'p_Wilcoxon', 'p_MWU', 'A12(A<B)',
                                     'p_Wilcoxon_Holm', 'p_MWU_Holm'])
    print(pw.drop(columns=['p_Wilcoxon', 'p_MWU']).to_string(), '\n')

    piv = df.groupby(['group', 'algorithm'])['rooms'].mean().unstack()
    if piv.shape[0] >= 2 and piv.shape[1] >= 3:
        st = stats.friedmanchisquare(*[piv[c].values for c in piv.columns])
        print(f'Friedman: chi2 = {st.statistic:.2f}, p = {st.pvalue:.3f}')
        print('Mean ranks:', piv.rank(axis=1).mean().round(2).to_dict())


if __name__ == '__main__':
    main(sys.argv[1:])
