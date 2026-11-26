"""Degenerate instances of the limiting case without seat reuse (paper, Section 5.4).

For every program listed in the given group files, a data file is written with the same number of
students, all of them having the same module set (all the modules), so that each program forms a
single profile and no seat can be reused. A group file deg_<name>.txt that points to these files is
written next to each original group file.

Usage:  python python/degenerate.py groups/G1.txt groups/G2.txt groups/G3.txt groups/G4.txt \
            [--out data/degenerate] [--nmod 7]
Then:   java -Dtag=_deg -cp out sa.ExperimentSA groups/deg_G1.txt groups/deg_G2.txt ...
        python python/exact_degenerate.py groups/deg_G1.txt ...       (optimum of the degenerate groups)
"""
import argparse
import os


def n_students(path, nmod):
    """Same rule as the Java reader: a trimmed line of at least nmod characters is one student."""
    with open(path) as f:
        return sum(1 for line in f if len(line.strip()) >= nmod)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('groups', nargs='+')
    ap.add_argument('--out', default='data/degenerate')
    ap.add_argument('--nmod', type=int, default=7)
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    for gf in a.groups:
        lines = []
        for line in open(gf):
            if not line.strip() or line.lstrip().startswith('#'):
                continue
            parts = line.split()
            n = n_students(parts[0], a.nmod)
            dst = os.path.join(a.out, os.path.basename(parts[0]))
            with open(dst, 'w') as f:
                f.write(('1' * a.nmod + '\n') * n)
            lines.append(' '.join([dst.replace(os.sep, '/')] + parts[1:]))
            print(f'{parts[0]}: {n} students -> {dst}')
        dg = os.path.join(os.path.dirname(gf), 'deg_' + os.path.basename(gf))
        with open(dg, 'w') as f:
            f.write('\n'.join(lines) + '\n')
        print('group file:', dg)


if __name__ == '__main__':
    main()
