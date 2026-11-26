// ExperimentARRJSA.java
package sa;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * ARR-JSA (adaptive room-reduction joint simulated annealing, see RecuitSimuleARRConjoint).
 * Same protocol as the other methods of the paper: seeds 1..NB_RUNS, one warm-up run with seed 0
 * (not recorded).
 * Usage: java -cp out sa.ExperimentARRJSA [-Druns=30] groups/G1.txt ...
 *   -Dtbi=false : closure probability fixed at 0.20 ; -Dans=false : fixed operator proportions.
 * Ablation (paper, Table 8), one component removed at a time:
 *   -Dreuse=false      without dynamic seat reuse (a student occupies a seat for the whole session)
 *   -Daggregate=false  without profile aggregation (one sub-profile per student)
 *   -Dexclusive=false  without program exclusivity (the programs of the slot are merged into one,
 *                      with the same number of iterations, so that two programs may share a room)
 * Sensitivity: -DalphaT=0.99 (cooling rate).
 * Output: results/results_ARR-JSA[_noreuse][_noaggregate][_noexclusive]<tag>.csv, with an
 * independent check of every solution and the share of each operator (C closure, S swap,
 * E room exchange, R minimum seat increase, D displacement).
 */
public class ExperimentARRJSA {

    private static final int     NB_RUNS   = Integer.getInteger("runs", 30);
    private static final int     WARMUP    = Integer.getInteger("warmup", 1);
    private static final boolean TBI       = Boolean.parseBoolean(System.getProperty("tbi", "true"));
    private static final boolean ANS       = Boolean.parseBoolean(System.getProperty("ans", "true"));
    private static final boolean REUSE     = Boolean.parseBoolean(System.getProperty("reuse", "true"));
    private static final boolean AGGREGATE = Boolean.parseBoolean(System.getProperty("aggregate", "true"));
    private static final boolean EXCLUSIVE = Boolean.parseBoolean(System.getProperty("exclusive", "true"));

    public static void main(String[] args) throws IOException {
        String[] groupFiles = (args.length > 0) ? args
                : new String[]{"groups/G1.txt", "groups/G2.txt", "groups/G3.txt", "groups/G4.txt"};
        int tailleMaxGroupe = Arrays.stream(RoomConfig.CAPACITES).min().getAsInt();
        Group.reutilisationDesPlaces = REUSE;
        String name = System.getProperty("name", "ARR-JSA" + (TBI ? "" : "_noTBI") + (ANS ? "" : "_noANS")
                + (REUSE ? "" : "_noreuse") + (AGGREGATE ? "" : "_noaggregate") + (EXCLUSIVE ? "" : "_noexclusive"));
        try (PrintWriter csv = new PrintWriter(new FileWriter("results/results_" + name + System.getProperty("tag", "") + ".csv"))) {
            csv.println("group,algorithm,seed,rooms,time_s,capacity_violations,unassigned,rooms_summed,shared_rooms,"
                    + "use_C,use_S,use_E,use_R,use_D,w_S,w_E,w_R,w_D");
            boolean warm = WARMUP == 0;
            for (String gf : groupFiles) {
                String label = Paths.get(gf).getFileName().toString().replaceFirst("\\.txt$", "");
                List<String> programs = new ArrayList<>();
                for (String line : Files.readAllLines(Paths.get(gf))) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) programs.add(line.split("\\s+")[0]);
                }
                List<ArrayList<Group>> filieres = new ArrayList<>();
                for (String file : programs)
                    filieres.add(AGGREGATE ? ExecutableRecuit.lireFichier(file, tailleMaxGroupe, 0)
                                           : ExperimentSA.lireEtudiants(file));
                List<ArrayList<Group>> recherche = filieres;
                if (!EXCLUSIVE) {
                    ArrayList<Group> tous = new ArrayList<>();
                    for (ArrayList<Group> f : filieres) tous.addAll(f);
                    recherche = List.of(tous);
                }

                int first = warm ? 1 : 1 - WARMUP;
                warm = true;
                for (int seed = first; seed <= NB_RUNS; seed++) {
                    Random random = new Random(seed);
                    RecuitSimuleARRConjoint algo = new RecuitSimuleARRConjoint(recherche, random, TBI, ANS);
                    if (!EXCLUSIVE) algo.setNombreFilieresPourIterations(filieres.size());
                    algo.executer();
                    double time = algo.getTempsMs() / 1000.0;
                    List<int[]> sol = algo.getMeilleureAffectationParFiliere();
                    if (!EXCLUSIVE) sol = decouper(sol.get(0), filieres);
                    int[] check = ExperimentSAJoint.check(sol, filieres);
                    if (seed < 1) {
                        System.out.printf(Locale.US, "%s  warm-up run (seed %d, not recorded)  time = %.1f s%n", label, seed, time);
                        continue;
                    }
                    long total = Arrays.stream(algo.nbUtilisations).sum();
                    csv.printf(Locale.US, "%s,%s,%d,%d,%.2f,%d,%d,%d,%d", label, name, seed, check[0], time,
                            check[1], check[2], check[3], check[4]);
                    for (long u : algo.nbUtilisations) csv.printf(Locale.US, ",%.4f", (double) u / total);
                    for (int k = 1; k < 5; k++) csv.printf(Locale.US, ",%.4f", algo.poids[k]);
                    csv.println();
                    csv.flush();
                    System.out.printf(Locale.US, "%s  %s  seed %2d  rooms = %d  time = %.1f s%s%n", label, name, seed, check[0], time,
                            (check[1] + check[2] + check[4] > 0) ? "  INFEASIBLE" : "");
                }
            }
        }
    }

    /** Splits the assignment of the merged program into the assignments of the original programs. */
    private static List<int[]> decouper(int[] a, List<ArrayList<Group>> filieres) {
        List<int[]> res = new ArrayList<>();
        int i = 0;
        for (ArrayList<Group> f : filieres) {
            int[] b = new int[f.size()];
            for (int j = 0; j < b.length; j++) b[j] = a[i++];
            res.add(b);
        }
        return res;
    }
}
