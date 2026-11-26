"""Conversion of the faculty's resit lists (Apogee CSV exports) into the binary files used by the code.

Input : one CSV file per study program, as exported by the faculty (separator ';', encoding
        Windows-1252). A few title lines precede the header row, which starts with "Numéro d'examen".
        The first four columns identify the student (exam number, Apogee code, last name, first name);
        the following columns give, for each module, the result of the regular session:
          V  : module validated in the regular session                  -> 0
          I  : not validated, grade between 5 and 9.99 / 20 (resit)     -> 1
          NI : absent from the regular session or grade below 5 / 20    -> 0
Output: one text file per program, one line per student with at least one resit module, giving the
        binary vector of the modules to be retaken (e.g. 1100011). The four identifying columns are
        dropped: the output contains no personal information. The order of the students is kept.

Usage:  python python/prepare_data.py INPUT.csv OUTPUT.txt [--modules 7]
        python python/prepare_data.py --example     (converts data/example_raw/example_program.csv)
"""
import argparse, csv, io, sys

CODES = {'V': '0', 'I': '1', 'NI': '0'}
N_ID_COLUMNS = 4   # exam number, Apogee code, last name, first name


def convert(src, dst, n_modules):
    text = open(src, 'rb').read().decode('cp1252')
    rows = list(csv.reader(io.StringIO(text), delimiter=';'))
    header = next(i for i, r in enumerate(rows) if r and r[0].strip().startswith('Num'))
    modules = [m.strip() for m in rows[header][N_ID_COLUMNS:N_ID_COLUMNS + n_modules]]
    if len(modules) != n_modules:
        sys.exit(f'{src}: expected {n_modules} module columns, found {len(modules)}')

    kept, skipped, unknown = [], 0, set()
    for r in rows[header + 1:]:
        if not r or not r[0].strip():
            continue                                      # empty line
        status = [v.strip().upper() for v in r[N_ID_COLUMNS:N_ID_COLUMNS + n_modules]]
        unknown |= {s for s in status if s not in CODES}
        vector = ''.join(CODES.get(s, '0') for s in status)
        if '1' in vector:
            kept.append(vector)                           # identifying columns are never written
        else:
            skipped += 1                                  # no resit module: not concerned by the session
    if unknown:
        sys.exit(f'{src}: unknown status codes {sorted(unknown)}')

    with open(dst, 'w', newline='\n') as f:
        f.write('\n'.join(kept) + '\n')
    print(f'{src}: {len(kept)} students with at least one resit module written to {dst} '
          f'({skipped} without resit module); modules: {", ".join(modules)}')


if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('input', nargs='?')
    ap.add_argument('output', nargs='?')
    ap.add_argument('--modules', type=int, default=7)
    ap.add_argument('--example', action='store_true')
    a = ap.parse_args()
    if a.example:
        convert('data/example_raw/example_program.csv', 'data/example_raw/example_program.txt', a.modules)
    elif a.input and a.output:
        convert(a.input, a.output, a.modules)
    else:
        ap.print_help()
