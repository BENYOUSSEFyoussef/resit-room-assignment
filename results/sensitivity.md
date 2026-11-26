# Parameter sensitivity

Each parameter is varied around its default value (bold), all the other parameters being unchanged.
All the methods assign the programs of a time slot jointly. Every configuration is run with the seeds
1 to 30 on the four time-slot groups. The table gives the mean number of rooms; `*` marks a
configuration significantly different from the default (Wilcoxon signed-rank test, runs paired by
seed, Holm correction over the two alternative values, level 0.05).

| Method | Parameter | Value | G1 | G2 | G3 | G4 |
|---|---|---|---|---|---|---|
| ACO | alpha/beta | 1/1 | 18.13* | 19.70* | 16.67* | 16.37* |
| | | **1/2** | **16.83** | **18.43** | **15.80** | **15.20** |
| | | 2/1 | 22.23* | 22.73* | 19.67* | 20.53* |
| SA | cooling rate | 0.99 | 17.83 | 18.40 | 16.33* | 15.90 |
| | | **0.993** | **17.73** | **18.50** | **16.70** | **15.77** |
| | | 0.995 | 17.57 | 18.47 | 16.53 | 15.60 |
| GA | crossover rate | 0.5 | 18.30 | 19.73 | 18.23 | 16.37 |
| | | **0.7** | **18.30** | **19.70** | **18.17** | **16.37** |
| | | 0.9 | 18.30 | 19.73 | 18.23 | 16.37 |

To reproduce a configuration, run the corresponding experiment program with the option of the
parameter and a tag, so that the main results files are not overwritten, for example
`java -Dbeta=1 -Dtag=_ab11 -cp out aco.ExperimentACOJoint`, `java -DalphaT=0.99 -Dtag=_a099 -cp out
sa.ExperimentSAJoint` or `java -Dpc=0.5 -Dtag=_pc05 -Dmethod=GA -cp out ga.ExperimentGAJoint`;
`python python/analyze_joint.py results` prints the tests.
