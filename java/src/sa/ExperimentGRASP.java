package sa;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Additional comparison with existing room assignment methods (not reported in the paper): greedy algorithm and GRASP of
 * Lemos et al. (2019), adapted to the joint model (GraspConjoint), on each time-slot group.
 *
 * Usage:  java -cp out sa.ExperimentGRASP [groupFile ...]
 *   groupFile : text file listing the program files of one time-slot group, one per line
 *               (first token of each line = path). Default: groups/G1.txt ... groups/G4.txt
 *   -Druns=N    : number of runs per group, seeds 1..N (default 30).
 *   -Diters=N   : number of GRASP iterations (default 1000, as in Lemos et al.; 3000 gives about the
 *                 running time of JSA).
 *   -Drcl=x     : size of the restricted candidate list, as a fraction of the candidates (default 0.6).
 *   -Dname=...  : name of the variant in the results file (default GRASP).
 *   Greedy algorithm:  -Dname=Greedy -Drcl=0 -Diters=1 -Dls=false -Druns=1  (deterministic).
 * Output: results/results_<name>.csv, one line per run, with the same columns as ExperimentJSA
 *         (the last three must be 0).
 */
public class ExperimentGRASP {

    private static final int     NB_RUNS = Integer.getInteger("runs", 30);
    private static final String  NAME    = System.getProperty("name", "GRASP");
    private static final int     ITERS   = Integer.getInteger("iters", 1000);
    private static final double  RCL     = Double.parseDouble(System.getProperty("rcl", "0.6"));
    private static final boolean LS      = Boolean.parseBoolean(System.getProperty("ls", "true"));

    public static void main(String[] args) throws IOException {
        String[] groupFiles = (args.length > 0) ? args
                : new String[]{"groups/G1.txt", "groups/G2.txt", "groups/G3.txt", "groups/G4.txt"};
        int tailleMaxGroupe = Arrays.stream(RoomConfig.CAPACITES).min().getAsInt();   // C_min (splitting threshold)

        try (PrintWriter csv = new PrintWriter(new FileWriter("results/results_" + NAME + System.getProperty("tag", "") + ".csv"))) {
            csv.println("group,algorithm,seed,rooms,time_s,capacity_violations,unassigned,shared_rooms");

            for (String gf : groupFiles) {
                String label = Paths.get(gf).getFileName().toString().replaceFirst("\\.txt$", "");
                List<String> programs = new ArrayList<>();
                for (String line : Files.readAllLines(Paths.get(gf))) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) programs.add(line.split("\\s+")[0]);
                }
                List<ArrayList<Group>> filieres = new ArrayList<>();
                for (String file : programs) filieres.add(ExecutableRecuit.lireFichier(file, tailleMaxGroupe, 0));

                for (int seed = 1; seed <= NB_RUNS; seed++) {
                    Random random = new Random(seed);            // one generator per run
                    GraspConjoint algo = new GraspConjoint(filieres, random, RCL, ITERS, LS);
                    algo.executer();
                    List<int[]> sol = algo.getMeilleureAffectationParFiliere();

                    int[] check = check(sol, filieres);
                    csv.printf(Locale.US, "%s,%s,%d,%d,%.2f,%d,%d,%d%n",
                            label, NAME, seed, check[0], algo.getTempsMs() / 1000.0, check[1], check[2], check[3]);
                    csv.flush();
                    System.out.printf(Locale.US, "%s  seed %2d  rooms = %d  time = %.1f s%n",
                            label, seed, check[0], algo.getTempsMs() / 1000.0);
                }
            }
        }
    }

    /**
     * Independent check of a joint solution: {rooms used, (module, room) pairs whose capacity is
     * exceeded, unassigned sub-profiles, rooms used by more than one program}.
     */
    private static int[] check(List<int[]> sol, List<ArrayList<Group>> filieres) {
        int[][] load = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        int[] owner = new int[RoomConfig.NBRE_SALLES];
        Arrays.fill(owner, -1);
        Set<Integer> shared = new HashSet<>(), used = new HashSet<>();
        int unassigned = 0;
        for (int k = 0; k < filieres.size(); k++) {
            ArrayList<Group> groups = filieres.get(k);
            int[] a = sol.get(k);
            for (int g = 0; g < groups.size(); g++) {
                int s = a[g];
                if (s == -1) { unassigned++; continue; }
                used.add(s);
                if (owner[s] == -1) owner[s] = k; else if (owner[s] != k) shared.add(s);
                for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
                    if (groups.get(g).hasModule(m)) load[m][s] += groups.get(g).size;
            }
        }
        int violations = 0;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++)
                if (load[m][s] > RoomConfig.CAPACITES[s]) violations++;
        return new int[]{used.size(), violations, unassigned, shared.size()};
    }
}
