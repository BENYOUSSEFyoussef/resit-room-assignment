"""Exact solution of the joint BILP with IBM CPLEX (same model as exact_cpsat.py, Major Issue 1).

Model for one time-slot group (all programs at once):
    min  sum_{k,r} w_kr
    s.t. sum_r y_pr = 1                              every sub-profile p
         y_pr <= w_{k(p) r}                          room r opened for the program of p
         sum_k w_kr <= 1                             one program per room in the time slot
         sum_{p in k} a_pm s_p y_pr <= C_r w_kr      every program k, module m, room r
         y, w binary

Requires the full CPLEX (free academic edition of CPLEX Optimization Studio): the
Community Edition installed by "pip install cplex" is limited to 1000 variables/constraints.
Usage:
    python cplex_exact.py --group groups/G4.txt --nmod 7 --time 3600 --threads 2
"""
import argparse, json, math, time
from docplex.mp.model import Model
from exact_cpsat import read_group, CAP


def build(progs, nmod, cap, relaxed=False):
    md = Model(name='resit_joint')
    R = range(len(cap))
    K = len(progs)
    w = {(k, r): (md.continuous_var(lb=0, ub=1, name=f'w{k}_{r}') if relaxed else md.binary_var(name=f'w{k}_{r}'))
         for k in range(K) for r in R}
    for k, subs in enumerate(progs):
        y = {(p, r): (md.continuous_var(lb=0, ub=1, name=f'y{k}_{p}_{r}') if relaxed else md.binary_var(name=f'y{k}_{p}_{r}'))
             for p in range(len(subs)) for r in R}
        for p in range(len(subs)):
            md.add_constraint(md.sum(y[p, r] for r in R) == 1)
            for r in R:
                md.add_constraint(y[p, r] <= w[k, r])
        for r in R:
            for mod in range(nmod):
                terms = [s * y[p, r] for p, (_, s, mods) in enumerate(subs) if mod in mods]
                if terms:
                    md.add_constraint(md.sum(terms) <= cap[r] * w[k, r])
    for r in R:
        md.add_constraint(md.sum(w[k, r] for k in range(K)) <= 1)
    md.minimize(md.sum(w.values()))
    return md


if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('--group', required=True)
    ap.add_argument('--nmod', type=int, default=7)
    ap.add_argument('--split', type=int, default=min(CAP))
    ap.add_argument('--time', type=float, default=3600)
    ap.add_argument('--threads', type=int, default=0, help='0 = all cores')
    ap.add_argument('--out')
    a = ap.parse_args()

    progs, names = read_group(a.group, a.nmod, a.split)

    # LP relaxation (lower bound)
    lp = build(progs, a.nmod, CAP, relaxed=True)
    z_lp = lp.solve().objective_value

    # Exact BILP
    md = build(progs, a.nmod, CAP)
    md.parameters.timelimit = a.time
    if a.threads:
        md.parameters.threads = a.threads
    t0 = time.time()
    sol = md.solve(log_output=True)
    det = md.solve_details
    res = {'group': a.group, 'nmod': a.nmod, 'solver': f'CPLEX {md.get_cplex().get_version()}',
           'status': det.status, 'time_s': round(time.time() - t0, 2),
           'lp_bound': round(z_lp, 3), 'lp_bound_rounded': math.ceil(z_lp - 1e-6),
           'n_sub': sum(len(s) for s in progs),
           'n_vars': md.number_of_variables, 'n_constrs': md.number_of_constraints}
    if sol is not None:
        res['obj'] = round(sol.objective_value)
        res['best_bound'] = round(det.best_bound, 3)
        res['mip_gap_percent'] = round(100 * det.mip_relative_gap, 2)
    print(json.dumps(res, indent=1))
    if a.out:
        json.dump(res, open(a.out, 'w'), indent=1)
