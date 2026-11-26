package sa;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Experiment of the paper for the joint SA (JSA): NB_RUNS runs (seeds 1..NB_RUNS) on each time-slot group.
 * All the programs of a group are solved at once by RecuitSimuleConjoint (no sequential framework).
 *
 * Usage:  java -cp out sa.ExperimentJSA [groupFile ...]
 *   groupFile : text file listing the program files of one time-slot group, one per line
 *               (first token of each line = path). Default: groups/G1.txt ... groups/G4.txt
 *   -Druns=N  : number of runs per group (default 30).
 *   -Dwarmup=W: number of warm-up runs made before the measured runs, on the first group, with the
 *               seeds 1-W..0; their results and times are not recorded, so that the reported times
 *               exclude the JIT compilation of the Java virtual machine (default 1; 0: no warm-up).
 *   Time of a run: time of the search measured with System.nanoTime(), summed over the programs
 *               of the group; the reading of the data files is not included.
 *   -Dpexch=0 / -Dpreuse=0 : disable the room exchange / the minimum-seat-increase move (ablation study),
 *               together with -Dname=... to name the variant (default JSA).
 *   -Dreuse=false : without dynamic seat reuse, e.g. with -Dname=JSA_noseatreuse.
 *   -Dsplit=N : splitting threshold (default C_min, the capacity of the smallest room); -Dsplit=14 gives the
 *               sub-profiles of at most 14 students, e.g. with -Dname=JSA_split14.
 * Output: results/results_<name>.csv, one line per run (group, algorithm, seed, rooms, time in s,
 *         capacity violations, unassigned sub-profiles, rooms shared by two programs; these last
 *         three must be 0), followed by two secondary criteria of the solution (limitations paragraph of the Conclusion): the total
 *         capacity of the opened rooms (seats) and the number of examinations to invigilate, i.e. of
 *         (module, room) pairs with at least one student (exams).
 */
public class ExperimentJSA {

    private static final int    NB_RUNS = Integer.getInteger("runs", 30);
    private static final int WARMUP = Integer.getInteger("warmup", 1);   // discarded runs before the measured ones (JIT compilation)
    private static final String NAME    = System.getProperty("name", "JSA");   // e.g. -Dname=JSA_noexch -Dpexch=0
    private static final double P_EXCH  = Double.parseDouble(System.getProperty("pexch", "0.10"));
    private static final double P_REUSE = Double.parseDouble(System.getProperty("preuse", "0.20"));

    public static void main(String[] args) throws IOException {
        String[] groupFiles = (args.length > 0) ? args
                : new String[]{"groups/G1.txt", "groups/G2.txt", "groups/G3.txt", "groups/G4.txt"};
        int tailleMaxGroupe = Integer.getInteger("split",
                Arrays.stream(RoomConfig.CAPACITES).min().getAsInt());              // C_min (splitting threshold)
        Group.reutilisationDesPlaces = Boolean.parseBoolean(System.getProperty("reuse", "true"));

        try (PrintWriter csv = new PrintWriter(new FileWriter("results/results_" + NAME + System.getProperty("tag", "") + ".csv"))) {
            csv.println("group,algorithm,seed,rooms,time_s,capacity_violations,unassigned,shared_rooms,seats,exams");

            boolean warm = WARMUP == 0;                 // warm-up runs are made once, on the first group
            for (String gf : groupFiles) {
                String label = Paths.get(gf).getFileName().toString().replaceFirst("\\.txt$", "");
                List<String> programs = new ArrayList<>();
                for (String line : Files.readAllLines(Paths.get(gf))) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) programs.add(line.split("\\s+")[0]);
                }
                List<ArrayList<Group>> filieres = new ArrayList<>();
                for (String file : programs) filieres.add(ExecutableRecuit.lireFichier(file, tailleMaxGroupe, 0));

                int first = warm ? 1 : 1 - WARMUP;          // seeds 1-WARMUP..0: warm-up runs, not recorded
                warm = true;
                for (int seed = first; seed <= NB_RUNS; seed++) {
                    Random random = new Random(seed);            // one generator per run
                    RecuitSimuleConjoint algo = new RecuitSimuleConjoint(filieres, random, P_EXCH, P_REUSE);
                    algo.executer();
                    List<int[]> sol = algo.getMeilleureAffectationParFiliere();

                    int[] check = check(sol, filieres);
                    if (seed < 1) {
                        System.out.printf(Locale.US, "%s  warm-up run (seed %d, not recorded)  time = %.1f s%n", label, seed, algo.getTempsMs() / 1000.0);
                        continue;
                    }
                    csv.printf(Locale.US, "%s,%s,%d,%d,%.2f,%d,%d,%d,%d,%d%n",
                            label, NAME, seed, check[0], algo.getTempsMs() / 1000.0, check[1], check[2], check[3],
                            check[4], check[5]);
                    csv.flush();
                    System.out.printf(Locale.US, "%s  seed %2d  rooms = %d  time = %.1f s%n",
                            label, seed, check[0], algo.getTempsMs() / 1000.0);
                }
            }
        }
    }

    /**
     * Independent check of a joint solution: {rooms used, (module, room) pairs whose capacity is
     * exceeded, unassigned sub-profiles, rooms used by more than one program, seats of the opened
     * rooms, (module, room) pairs with at least one student}.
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
        int violations = 0, exams = 0, seats = 0;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (load[m][s] > RoomConfig.CAPACITES[s]) violations++;
                if (load[m][s] > 0) exams++;
            }
        for (int s : used) seats += RoomConfig.CAPACITES[s];
        return new int[]{used.size(), violations, unassigned, shared.size(), seats, exams};
    }
}
