// ExperimentSAJoint.java
package sa;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * Joint SA: all the programs of a time slot are solved together in a single search. It is
 * RecuitSimuleConjoint with the neighbourhoods of SA only (room closure 0.20, swap 0.40,
 * displacement 0.40): the room exchange and the minimum-seat-increase moves of JSA are switched
 * off. Same protocol as the paper: seeds 1..NB_RUNS (one warm-up run with seed 0, not recorded).
 *
 * Usage: java -cp out sa.ExperimentSAJoint [-Druns=30] groups/G1.txt ...
 * Ablation (paper, Table 8), one component removed at a time:
 *   -Dreuse=false      without dynamic seat reuse (a student occupies a seat for the whole session)
 *   -Daggregate=false  without profile aggregation (one sub-profile per student)
 *   -Dexclusive=false  without program exclusivity (the programs of the slot are merged into one,
 *                      with the same number of iterations, so that two programs may share a room)
 * Sensitivity: -DalphaT=0.99 (cooling rate).
 * Output: results/results_SA_joint[_noreuse][_noaggregate][_noexclusive]<tag>.csv, with an
 * independent check of every solution (capacity at every module, unassigned sub-profiles,
 * rooms summed over the programs and rooms shared by several programs).
 */
public class ExperimentSAJoint {

    private static final int     NB_RUNS   = Integer.getInteger("runs", 30);
    private static final int     WARMUP    = Integer.getInteger("warmup", 1);
    private static final boolean REUSE     = Boolean.parseBoolean(System.getProperty("reuse", "true"));
    private static final boolean AGGREGATE = Boolean.parseBoolean(System.getProperty("aggregate", "true"));
    private static final boolean EXCLUSIVE = Boolean.parseBoolean(System.getProperty("exclusive", "true"));

    public static void main(String[] args) throws IOException {
        String[] groupFiles = (args.length > 0) ? args
                : new String[]{"groups/G1.txt", "groups/G2.txt", "groups/G3.txt", "groups/G4.txt"};
        int tailleMaxGroupe = Arrays.stream(RoomConfig.CAPACITES).min().getAsInt();
        Group.reutilisationDesPlaces = REUSE;
        String name = "SA_joint" + (REUSE ? "" : "_noreuse") + (AGGREGATE ? "" : "_noaggregate")
                    + (EXCLUSIVE ? "" : "_noexclusive");
        try (PrintWriter csv = new PrintWriter(new FileWriter("results/results_" + name + System.getProperty("tag", "") + ".csv"))) {
            csv.println("group,algorithm,seed,rooms,time_s,capacity_violations,unassigned,rooms_summed,shared_rooms");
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
                // without exclusivity: one merged program for the search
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
                    RecuitSimuleConjoint algo = new RecuitSimuleConjoint(recherche, random, 0.40, 0.0, 0.0);
                    if (!EXCLUSIVE) algo.setNombreFilieresPourIterations(filieres.size());
                    algo.executer();
                    double time = algo.getTempsMs() / 1000.0;
                    List<int[]> sol = algo.getMeilleureAffectationParFiliere();
                    if (!EXCLUSIVE) sol = decouper(sol.get(0), filieres);
                    int[] check = check(sol, filieres);
                    if (seed < 1) {
                        System.out.printf(Locale.US, "%s  warm-up run (seed %d, not recorded)  time = %.1f s%n", label, seed, time);
                        continue;
                    }
                    csv.printf(Locale.US, "%s,%s,%d,%d,%.2f,%d,%d,%d,%d%n", label, name, seed, check[0], time,
                            check[1], check[2], check[3], check[4]);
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

    /**
     * {distinct rooms used, (module, room) pairs over capacity, unassigned sub-profiles,
     *  rooms summed over the programs, rooms shared by several programs}.
     * The capacity is checked with Group.hasModule, that is, without seat reuse when -Dreuse=false.
     */
    static int[] check(List<int[]> sol, List<ArrayList<Group>> filieres) {
        int[][] load = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        int[] owner = new int[RoomConfig.NBRE_SALLES];
        Arrays.fill(owner, -1);
        Set<Integer> shared = new HashSet<>(), used = new HashSet<>();
        int unassigned = 0, summed = 0;
        for (int k = 0; k < filieres.size(); k++) {
            ArrayList<Group> groups = filieres.get(k);
            int[] a = sol.get(k);
            Set<Integer> rooms = new HashSet<>();
            for (int g = 0; g < groups.size(); g++) {
                int s = a[g];
                if (s == -1) { unassigned++; continue; }
                used.add(s);
                rooms.add(s);
                if (owner[s] == -1) owner[s] = k; else if (owner[s] != k) shared.add(s);
                for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
                    if (groups.get(g).hasModule(m)) load[m][s] += groups.get(g).size;
            }
            summed += rooms.size();
        }
        int violations = 0;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++)
                if (load[m][s] > RoomConfig.CAPACITES[s]) violations++;
        return new int[]{used.size(), violations, unassigned, summed, shared.size()};
    }
}
