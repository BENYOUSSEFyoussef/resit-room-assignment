"""Synthetic resit instances in the authors' file format (one binary module vector per line).

Two generators:
  * random   : each student fails module m independently with probability p_m (all-zero vectors dropped);
  * bootstrap: resamples student vectors from a real program file (keeps the empirical profile mix);
  * identical: every student retakes exactly the same module set (no seat reuse possible, reviewer M6).
"""
import argparse, os, random


def random_program(n, nmod, rng, pmin=0.15, pmax=0.55):
    p = [rng.uniform(pmin, pmax) for _ in range(nmod)]
    rows = []
    while len(rows) < n:
        v = ''.join('1' if rng.random() < p[m] else '0' for m in range(nmod))
        if '1' in v:
            rows.append(v)
    return rows


def bootstrap_program(src, n, nmod, rng):
    pool = [l.strip()[:nmod] for l in open(src) if len(l.strip()) >= nmod]
    return [rng.choice(pool) for _ in range(n)]


def identical_program(n, nmod, pattern=None):
    return [(pattern or '1' * nmod)] * n


if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('--out', required=True)
    ap.add_argument('--mode', default='random', choices=['random', 'bootstrap', 'identical'])
    ap.add_argument('--sizes', default='300,200,150,100,50', help='students per program')
    ap.add_argument('--nmod', type=int, default=7)
    ap.add_argument('--src', default='', help='comma list of real files for bootstrap (one per program)')
    ap.add_argument('--pattern', default=None)
    ap.add_argument('--seed', type=int, default=1)
    a = ap.parse_args()
    rng = random.Random(a.seed)
    os.makedirs(a.out, exist_ok=True)
    sizes = [int(x) for x in a.sizes.split(',')]
    srcs = a.src.split(',') if a.src else []
    lines = []
    for k, n in enumerate(sizes):
        if a.mode == 'random':
            rows = random_program(n, a.nmod, rng)
        elif a.mode == 'bootstrap':
            rows = bootstrap_program(srcs[k % len(srcs)], n, a.nmod, rng)
        else:
            rows = identical_program(n, a.nmod, a.pattern)
        f = os.path.join(a.out, f'P{k + 1}.txt')
        open(f, 'w').write('\n'.join(rows) + '\n')
        lines.append(f'{f} P{k + 1}')
    open(os.path.join(a.out, 'group.txt'), 'w').write('\n'.join(lines) + '\n')
    print(os.path.join(a.out, 'group.txt'))
