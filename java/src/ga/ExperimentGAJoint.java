// ExperimentGAJoint.java
package ga;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * Joint experiment: all the programs of a time slot are solved together in a single search.
 * Same protocol as the paper: seeds 1..NB_RUNS (one warm-up run with seed 0, not recorded).
 * Usage: java -cp out ga.ExperimentGAJoint [-Dmethod=GA|GAHC] [-Druns=30] groups/G1.txt ...
 * Output: results/results_<method>_joint<tag>.csv, with an independent check of every solution
 * (capacity at every module, rooms shared by two programs, unassigned sub-profiles).
 */
public class ExperimentGAJoint {

    private static final int    NB_RUNS = Integer.getInteger("runs", 30);
    private static final int    WARMUP  = Integer.getInteger("warmup", 1);
    public static void main(String[] args) throws IOException {
        run(args, System.getProperty("method", "GA"));
    }

    /** method = "GA" or "GAHC". */
    public static void run(String[] args, String METHOD) throws IOException {
        String[] groupFiles = (args.length > 0) ? args
                : new String[]{"groups/G1.txt", "groups/G2.txt", "groups/G3.txt", "groups/G4.txt"};
        int tailleMaxGroupe = Arrays.stream(RoomConfig.CAPACITES).min().getAsInt();
        String name = METHOD + "_joint";
        try (PrintWriter csv = new PrintWriter(new FileWriter("results/results_" + name + System.getProperty("tag", "") + ".csv"))) {
            csv.println("group,algorithm,seed,rooms,time_s,capacity_violations,unassigned,shared_rooms");
            boolean warm = WARMUP == 0;
            for (String gf : groupFiles) {
                String label = Paths.get(gf).getFileName().toString().replaceFirst("\\.txt$", "");
                List<String> programs = new ArrayList<>();
                for (String line : Files.readAllLines(Paths.get(gf))) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) programs.add(line.split("\\s+")[0]);
                }
                ArrayList<Group> groups = new ArrayList<>();
                ArrayList<Integer> progList = new ArrayList<>();
                for (int k = 0; k < programs.size(); k++) {
                    for (Group g : ExecutableGA.lireFichier(programs.get(k), tailleMaxGroupe, k * 10_000)) {
                        groups.add(g); progList.add(k);
                    }
                }
                int[] prog = progList.stream().mapToInt(Integer::intValue).toArray();
                int K = programs.size();

                int first = warm ? 1 : 1 - WARMUP;
                warm = true;
                for (int seed = first; seed <= NB_RUNS; seed++) {
                    Random random = new Random(seed);
                    GAConjoint algo = new GAConjoint(groups, prog, K, METHOD.equals("GAHC"), random);
                    algo.executer();
                    int[] sol = algo.getMeilleureAffectation();
                    double time = algo.getTempsMs() / 1000.0;
                    int[] check = check(sol, groups, prog);
                    if (seed < 1) {
                        System.out.printf(Locale.US, "%s  warm-up run (seed %d, not recorded)  time = %.1f s%n", label, seed, time);
                        continue;
                    }
                    csv.printf(Locale.US, "%s,%s,%d,%d,%.2f,%d,%d,%d%n", label, name, seed, check[0], time, check[1], check[2], check[3]);
                    csv.flush();
                    System.out.printf(Locale.US, "%s  %s  seed %2d  rooms = %d  time = %.1f s%s%n", label, name, seed, check[0], time,
                            (check[1] + check[2] + check[3] > 0) ? "  INFEASIBLE" : "");
                }
            }
        }
    }

    /** {rooms used, (module, room) pairs over capacity, unassigned sub-profiles, rooms shared by several programs}. */
    static int[] check(int[] a, ArrayList<Group> groups, int[] prog) {
        int[][] load = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        int[] owner = new int[RoomConfig.NBRE_SALLES];
        Arrays.fill(owner, -1);
        Set<Integer> shared = new HashSet<>(), used = new HashSet<>();
        int unassigned = 0;
        for (int g = 0; g < groups.size(); g++) {
            int s = a[g];
            if (s == -1) { unassigned++; continue; }
            used.add(s);
            if (owner[s] == -1) owner[s] = prog[g]; else if (owner[s] != prog[g]) shared.add(s);
            for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
                if (groups.get(g).hasModule(m)) load[m][s] += groups.get(g).size;
        }
        int violations = 0;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++)
                if (load[m][s] > RoomConfig.CAPACITES[s]) violations++;
        return new int[]{used.size(), violations, unassigned, shared.size()};
    }
}
