# Student-to-room assignment in resit examination sessions

Source code of the paper

> Y. Ben Youssef, M. Gabli, M. Blej, "Student-to-Room Assignment in Resit Examination Sessions: A Binary Profile-Based Approach with Dynamic Seat Reuse and Metaheuristic Solvers", *International Journal of Modern Education and Computer Science (IJMECS)*, under review.

The repository contains the four metaheuristics of the paper (ACO, SA, GA, GA+HC, in Java), which
assign all the programs of a time slot together, the adaptive room-reduction joint simulated
annealing (ARR-JSA, in Java), the greedy algorithm and the GRASP of Lemos et al. (2019) adapted to
the joint model (in Java, for the comparison given in the response to the reviewers), the exact
model (joint BILP, solved with CP-SAT or CPLEX, and its LP relaxation), the scripts used for the
statistics, and a synthetic example instance. The real resit data of the faculty are not included
(see *Data* below).

## Contents

| Path | Content |
|---|---|
| `java/src/runall/RunAllJoint.java` | Runs the experiments of Table 4 (SA, ACO, GA, GA+HC and ARR-JSA) one after the other in the same Java virtual machine. |
| `java/src/aco/ACOConjoint.java`, `ExperimentACOJoint.java` | ACO on the complete model of a time slot, and its 30 seeded runs. |
| `java/src/sa/RecuitSimuleConjoint.java`, `ExperimentSAJoint.java` | SA on the complete model of a time slot: `RecuitSimuleConjoint` with the room closure, swap and displacement only (its room exchange and minimum-seat-increase move are disabled), and its 30 seeded runs. |
| `java/src/ga/GAConjoint.java`, `ExperimentGAJoint.java` | GA and GA+HC on the complete model of a time slot (`-Dmethod=GA` or `-Dmethod=GAHC`), and their 30 seeded runs. |
| `java/src/sa/RecuitSimuleARRConjoint.java`, `ExperimentARRJSA.java` | ARR-JSA (Section 4.6, Algorithm 6), its 30 seeded runs and the options of the ablation study. |
| `java/src/aco`, `sa`, `ga`, `gahc` (other files) | `RoomConfig` (room capacities, number of modules), `Group` (sub-profile) and `Executable*` (reading of the data files, profile aggregation and splitting) of each package; the sequential versions of the methods (`ACO`, `RecuitSimule`, `GeneticAlgorithm`, `GeneticHillClimbing`, run by `Experiment*` and `runall/RunAll`), in which the programs are solved one after the other with blocked rooms, used in the first revision and kept for reference; `ExperimentJSA` (ARR-JSA without its adaptive choice of the operators). |
| `java/src/sa/GraspConjoint.java`, `ExperimentGRASP.java` | Greedy algorithm and GRASP of Lemos et al. (2019), adapted to the joint model, and their seeded runs (comparison with existing room assignment methods given in the response to the reviewers, not reported in the paper). |
| `python/analyze_joint.py` | Statistics of Tables 4 to 8 and of the sensitivity analysis: means, standard deviations, runs reaching the optimum, optimality gaps, Wilcoxon signed-rank tests (and Mann-Whitney U tests as a check) with Holm correction. |
| `python/exact_cpsat.py` | Exact solution of the joint BILP with OR-Tools CP-SAT, as in Section 5.3 of the paper (`--mode joint`), LP relaxation bound with GLOP (`--mode lp`), and exact solution of each program one after the other with blocked rooms (`--mode sequential`). |
| `python/cplex_exact.py` | The same joint BILP and LP bound solved with IBM CPLEX (requires the full CPLEX). |
| `python/degenerate.py`, `python/exact_degenerate.py` | Limiting case without seat reuse (Section 5.4): builds the degenerate instances, in which all the students of a program share the same module set, and computes their optimum with an aggregated exact model. |
| `python/order_study.py` | Effect of the program order on a sequential decomposition (limitations paragraph of the Conclusion): every program solved exactly one after the other, for every order of the programs of a group. |
| `python/per_period_bound.py` | Lower bound of the limitations paragraph of the Conclusion, also used for the comparison with per-period assignment (response to the reviewers, Major Issue 8): minimum number of rooms when each program only has to seat its largest module, valid for any assignment. |
| `python/analyze.py` | Generic statistics of a set of results files (means, standard deviations, pairwise Wilcoxon and Mann-Whitney tests with Holm correction). |
| `python/prepare_data.py` | Conversion of the faculty's resit lists (CSV exports) into the binary files, with removal of all identifying columns (see *Data preparation*). |
| `python/gen.py` | Generator of synthetic instances in the same file format. |
| `groups/` | One file per time-slot group, listing its programs. `G1`-`G4` are the groups of the paper (data not public); `example.txt` uses the synthetic data. |
| `data/example/` | Synthetic instance (random data, 5 programs, 340 students). |
| `data/example_raw/` | Fictitious resit list in the format of the faculty's exports (invented names and codes), to illustrate the data preparation. |
| `results/` | Output folder of the experiments; `sensitivity.md` gives the results of the parameter sensitivity analysis. |

### Where the components of the paper are implemented

| Paper | Code |
|---|---|
| Binary encoding, aggregation into profiles, profile splitting (Algorithm 1) | `lireFichier` in `Executable*.java`: students with the same binary vector form a profile, which is split greedily into sub-profiles of at most `C_min` students, `C_min` being the smallest room capacity. |
| Dynamic seat reuse | Capacity checks per module (`charges[m][s]`): a sub-profile only occupies its seats in the slots of its own modules. |
| Program exclusivity, owner of each room (Section 3.3) | `proprietaire` in `sa/RecuitSimuleConjoint.java` and `sa/RecuitSimuleARRConjoint.java`, `owner` in `aco/ACOConjoint.java`, rows `M..M+K-1` of the loads in `ga/GAConjoint.java`. |
| Heuristic term of ACO, fill, Eqs. (12)-(14) | `heuristique` in `aco/ACOConjoint.java`. |
| SA operators (room closure, swap, displacement) | `voisinFermetureSalle`, `voisinSwap`, `voisinDeplacement` in `sa/RecuitSimuleConjoint.java`; incremental loads (`placer`, `retirer`) and undo of rejected moves (`annuler`). |
| Uniform crossover, random-reset mutation, roulette selection, penalties | `croisementUniforme`, `mutationRandomReset`, `selectionRoulette`, `calculerCout` in `ga/GAConjoint.java`. |
| Hill Climbing of GA+HC | `hillClimbing` in `ga/GAConjoint.java` (`avecHC = true`). |
| Room exchange between programs, Eq. (18) | `voisinEchangeSalles` in `sa/RecuitSimuleARRConjoint.java`. |
| Minimum-seat-increase move, Eq. (19) | `voisinReutilisation` in `sa/RecuitSimuleARRConjoint.java`. |
| Closure probability q(T), Eq. (20), and adaptive weights of the other operators, Eqs. (21)-(22) | `executer` in `sa/RecuitSimuleARRConjoint.java` (parameters `-Dqmin`, `-Dqmax`, `-Dlr`, `-Dwmin`). |
| Parameter sensitivity (Section 5.1) | `-Dalpha`, `-Dbeta` (ACO), `-DalphaT` (SA and ARR-JSA), `-Dpc` (GA); results in `results/sensitivity.md`. |
| Limiting case without seat reuse (Table 7) | `python/degenerate.py`, `python/exact_degenerate.py`, and the experiment programs run on `groups/deg_G*.txt` with `-Dtag=_deg`. |
| Ablation study (Section 5.5, Table 8) | `ExperimentARRJSA` with `-Dreuse=false` (without dynamic seat reuse: `Group.reutilisationDesPlaces`), `-Daggregate=false` (without profile aggregation: one item per student) or `-Dexclusive=false` (without program exclusivity: the programs are merged into one, with the same number of iterations; the column `shared_rooms` counts the rooms given to several programs). |
| Limitations (paragraph of the Conclusion) | `python/order_study.py` (every order, exact solution of each program), `python/per_period_bound.py` (lower bound). |
| Comparison with existing methods (response to the reviewers) | `sa/GraspConjoint.java` run by `ExperimentGRASP` (greedy algorithm: `-Drcl=0 -Diters=1 -Dls=false`; GRASP: default settings, or `-Diters=3000`), `python/per_period_bound.py` for the per-period assignment. |
| Parameters (Table 2) | Constants at the top of each algorithm class. |

## Data preparation

The faculty provides, for each study program, a CSV export of the results of the regular session:
four identifying columns (exam number, Apogee code, last name, first name) followed by one column
per module with one of three codes:

| Code | Meaning | Bit |
|---|---|---|
| `V` | Module validated in the regular session | 0 |
| `I` | Not validated, grade between 5 and 9.99 out of 20: the student must take the resit | 1 |
| `NI` | Absent from the regular session, or grade below 5 out of 20: not admitted to the resit | 0 |

`python/prepare_data.py` converts such a file into the binary format below: it drops the four
identifying columns, encodes each module with the table above, keeps only the students with at
least one resit module, and preserves their order. The output contains no personal information.

```
python python/prepare_data.py export_of_program.csv data/PROGRAM.txt
python python/prepare_data.py --example      # fictitious file of data/example_raw/
```

## Data format

One text file per study program, one line per student: a binary vector of 7 characters, where
character `m` is `1` if the student must retake module `m`. The files contain no student
identifier. Example: `1100011`.

## Requirements

* Java 22 or later (tested with Java 23.0.1; the code uses unnamed lambda parameters `_`).
* Python 3.10 or later with `pip install ortools==9.15.* pandas scipy`.
* Optional: IBM CPLEX 22.2 with its Python API (`pip install cplex docplex`, then
  `docplex config --upgrade <CPLEX installation folder>` to use the full edition).

## Usage

Compile (from the repository root):

```
javac -encoding UTF-8 -d out java/src/aco/*.java java/src/sa/*.java java/src/ga/*.java java/src/gahc/*.java java/src/runall/*.java
```

Run the experiment of one method (30 runs, seeds 1 to 30) on the synthetic example:

```
java -cp out sa.ExperimentARRJSA groups/example.txt
java -cp out sa.ExperimentSAJoint groups/example.txt
java -cp out aco.ExperimentACOJoint groups/example.txt
java -Dmethod=GA -cp out ga.ExperimentGAJoint groups/example.txt
java -Dmethod=GAHC -Druns=2 -cp out ga.ExperimentGAJoint groups/example.txt     # only 2 runs, for a quick test
```

All the experiments of Table 4 (SA, ACO, GA, GA+HC and ARR-JSA, 30 runs on the groups G1 to G4)
in one call, in the same Java virtual machine (in Eclipse: `runall/RunAllJoint.java`, Run As > Java
Application, with the project folder as working directory):

```
java -cp out runall.RunAllJoint                  # all five methods
java -cp out runall.RunAllJoint SA ARRJSA        # only some of them
```

Timing: the time of a run is the time of the search, measured with `System.nanoTime()`; it does not
include the reading of the data files. Before the 30 measured runs, every experiment program makes
one warm-up run on the first group (seed 0), whose result and time are not recorded, so that the
reported times exclude the JIT compilation of the Java virtual machine (`-Dwarmup=W` for W warm-up
runs, `-Dwarmup=0` for none). The warm-up run does not change the results of the measured runs,
which depend only on their seeds. The times of Table 4 were measured with `RunAllJoint` on a laptop
connected to the mains, in its high-performance power mode, with sleep and screen switch-off
disabled: with the default power settings, the operating system may slow long sessions down and
inflate the standard deviations of the times.

Ablation study of ARR-JSA, one component removed at a time (the results files get the suffix
`_noreuse`, `_noaggregate` or `_noexclusive`):

```
java -Dreuse=false -cp out sa.ExperimentARRJSA groups/example.txt        # without dynamic seat reuse
java -Daggregate=false -cp out sa.ExperimentARRJSA groups/example.txt    # without profile aggregation
java -Dexclusive=false -cp out sa.ExperimentARRJSA groups/example.txt    # without program exclusivity (infeasible)
```

Parameter sensitivity (use `-Dtag` to keep the results files apart):

```
java -Dbeta=1 -Dtag=_ab11 -cp out aco.ExperimentACOJoint groups/example.txt             # alpha/beta = 1/1
java -Dalpha=2 -Dbeta=1 -Dtag=_ab21 -cp out aco.ExperimentACOJoint groups/example.txt   # alpha/beta = 2/1
java -DalphaT=0.99 -Dtag=_a099 -cp out sa.ExperimentSAJoint groups/example.txt          # cooling rate 0.99
java -DalphaT=0.995 -Dtag=_a0995 -cp out sa.ExperimentARRJSA groups/example.txt         # cooling rate 0.995
java -Dpc=0.5 -Dtag=_pc05 -Dmethod=GA -cp out ga.ExperimentGAJoint groups/example.txt    # crossover rate 0.5
```

Limiting case without seat reuse (degenerate instances built from the real group files):

```
python python/degenerate.py groups/G1.txt groups/G2.txt groups/G3.txt groups/G4.txt
java -Dtag=_deg -cp out sa.ExperimentARRJSA groups/deg_G1.txt groups/deg_G2.txt groups/deg_G3.txt groups/deg_G4.txt
python python/exact_degenerate.py groups/deg_G1.txt groups/deg_G2.txt groups/deg_G3.txt groups/deg_G4.txt
python python/exact_cpsat.py --group groups/deg_G1.txt --mode joint --time 600 --workers 2
```

Exact model and LP bound:

```
python python/exact_cpsat.py --group groups/example.txt --mode joint --time 3600 --workers 2
python python/exact_cpsat.py --group groups/example.txt --mode lp
python python/cplex_exact.py --group groups/example.txt --time 3600 --threads 2
```

Limitations (effect of the program order on a sequential decomposition, lower bound):

```
python python/order_study.py groups/example.txt --rule arbitrary
python python/per_period_bound.py groups/example.txt --seats
```

Comparison with existing methods: greedy algorithm and GRASP of Lemos et al. adapted to the joint
model, and per-period assignment:

```
java -Dname=Greedy -Drcl=0 -Diters=1 -Dls=false -Druns=1 -cp out sa.ExperimentGRASP groups/example.txt
java -cp out sa.ExperimentGRASP groups/example.txt                                   # 1000 iterations
java -Diters=3000 -Dname=GRASP_3000 -cp out sa.ExperimentGRASP groups/example.txt
python python/per_period_bound.py groups/example.txt
```

Statistics (after running the experiments of the paper on G1 to G4):

```
python python/analyze_joint.py results
```

Without argument, the experiment programs run the four groups `groups/G1.txt` to `groups/G4.txt`
of the paper. The results are written to `results/results_<method>.csv`, one line per run: group,
algorithm, seed, rooms, time in seconds, capacity violations, unassigned sub-profiles and rooms
shared by several programs, which must all be 0 (except the shared rooms in the ablation without
program exclusivity). `ExperimentARRJSA` also gives the share of each operator in the run and the
final adaptive weights.

## Reproducing the results of the paper

The resit data of the Faculty of Sciences, Mohammed First University, are institutional records and
cannot be published. They are available from the corresponding author upon reasonable request,
subject to the approval of the faculty. With these files placed in `data/`, the commands above
without the `groups/example.txt` argument reproduce the experiments of the paper. Because the seeds
are fixed, the numbers of rooms of every run are reproduced exactly; the running times depend on the
computer (the paper used an Intel Core i7-10510U with 16 GB of RAM).

## License

MIT License (see `LICENSE`).
