package aco;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Experiment of the paper for ACO: NB_RUNS runs (seeds 1..NB_RUNS) on each time-slot group.
 *
 * Usage:  java -cp out aco.ExperimentACO [groupFile ...]
 *   groupFile : text file listing the program files of one time-slot group, one per line,
 *               in the order in which the programs are solved (first token of each line = path).
 *               Default: groups/G1.txt groups/G2.txt groups/G3.txt groups/G4.txt
 *   -Druns=N  : number of runs per group (default 30).
 *   -Dwarmup=W: number of warm-up runs made before the measured runs, on the first group, with the
 *               seeds 1-W..0; their results and times are not recorded, so that the reported times
 *               exclude the JIT compilation of the Java virtual machine (default 1; 0: no warm-up).
 *   Time of a run: time of the search measured with System.nanoTime(), summed over the programs
 *               of the group; the reading of the data files is not included.
 *   -Dheuristic=false : without the heuristic information (eta = 1).
 * Output: results_ACO.csv, one line per run (group, algorithm, seed, rooms, time in s, capacity
 *         violations, unassigned sub-profiles; the last two must be 0).
 */
public class ExperimentACO {

    private static final int NB_RUNS = Integer.getInteger("runs", 30);
    private static final int WARMUP = Integer.getInteger("warmup", 1);   // discarded runs before the measured ones (JIT compilation)
    private static final boolean HEURISTIC = Boolean.parseBoolean(System.getProperty("heuristic", "true"));

    public static void main(String[] args) throws IOException {
        String[] groupFiles = (args.length > 0) ? args
                : new String[]{"groups/G1.txt", "groups/G2.txt", "groups/G3.txt", "groups/G4.txt"};
        int tailleMaxGroupe = Arrays.stream(RoomConfig.CAPACITES).min().getAsInt();   // C_min (splitting threshold)
        ACO.avecHeuristique = HEURISTIC;
        String variant = HEURISTIC ? "" : "_noheuristic";

        try (PrintWriter csv = new PrintWriter(new FileWriter("results/results_ACO" + variant + System.getProperty("tag", "") + ".csv"))) {
            csv.println("group,algorithm,seed,rooms,time_s,capacity_violations,unassigned");

            boolean warm = WARMUP == 0;                 // warm-up runs are made once, on the first group
            for (String gf : groupFiles) {
                String label = Paths.get(gf).getFileName().toString().replaceFirst("\\.txt$", "");
                List<String> programs = new ArrayList<>();
                for (String line : Files.readAllLines(Paths.get(gf))) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) programs.add(line.split("\\s+")[0]);
                }

                int first = warm ? 1 : 1 - WARMUP;          // seeds 1-WARMUP..0: warm-up runs, not recorded
                warm = true;
                for (int seed = first; seed <= NB_RUNS; seed++) {
                    Random random = new Random(seed);           // one generator per run, shared by the programs
                    Set<Integer> blocked = new HashSet<>();     // rooms already opened in this time slot
                    double totalTime = 0;
                    int violations = 0, unassigned = 0;

                    for (String file : programs) {
                        ArrayList<Group> groups = ExecutableACO.lireFichier(file, tailleMaxGroupe, 0);
                        ACO algo = new ACO(groups, Collections.unmodifiableSet(new HashSet<>(blocked)), random);
                        algo.executer();

                        int[] assignment = algo.getMeilleureAffectation();
                        totalTime  += algo.getTempsMs() / 1000.0;
                        violations += checkCapacities(assignment, groups);
                        for (int s : assignment) if (s == -1) unassigned++;
                        blocked.addAll(algo.getSallesUtilisees());
                    }

                    if (seed < 1) {
                        System.out.printf(Locale.US, "%s  warm-up run (seed %d, not recorded)  time = %.1f s%n", label, seed, totalTime);
                        continue;
                    }
                    csv.printf(Locale.US, "%s,ACO%s,%d,%d,%.2f,%d,%d%n",
                            label, variant, seed, blocked.size(), totalTime, violations, unassigned);
                    csv.flush();
                    System.out.printf(Locale.US, "%s  seed %2d  rooms = %d  time = %.1f s%n",
                            label, seed, blocked.size(), totalTime);
                }
            }
        }
    }

    /** Independent check: number of (module, room) pairs whose capacity is exceeded. */
    private static int checkCapacities(int[] assignment, ArrayList<Group> groups) {
        int[][] load = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        for (int g = 0; g < groups.size(); g++) {
            int s = assignment[g];
            if (s == -1) continue;
            for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
                if (groups.get(g).hasModule(m)) load[m][s] += groups.get(g).size;
        }
        int n = 0;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++)
                if (load[m][s] > RoomConfig.CAPACITES[s]) n++;
        return n;
    }
}
