package sa;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Experiment of the paper for SA: NB_RUNS runs (seeds 1..NB_RUNS) on each time-slot group.
 *
 * Usage:  java -cp out sa.ExperimentSA [groupFile ...]
 *   groupFile : text file listing the program files of one time-slot group, one per line,
 *               in the order in which the programs are solved (first token of each line = path).
 *               Default: groups/G1.txt groups/G2.txt groups/G3.txt groups/G4.txt
 *   -Druns=N  : number of runs per group (default 30).
 *   -Dwarmup=W: number of warm-up runs made before the measured runs, on the first group, with the
 *               seeds 1-W..0; their results and times are not recorded, so that the reported times
 *               exclude the JIT compilation of the Java virtual machine (default 1; 0: no warm-up).
 *   Time of a run: time of the search measured with System.nanoTime(), summed over the programs
 *               of the group; the reading of the data files is not included.
 *   Ablation of the sequential version (first revision; the paper now uses ExperimentARRJSA):
 *   -Dreuse=false     : without dynamic seat reuse (a student occupies a seat for the whole session);
 *   -Daggregate=false : without profile aggregation (one item per student, in file order);
 *   -Dblock=false     : without the blocked-room mechanism (each program solved with all the rooms;
 *                       the solutions are then infeasible, see the column shared_rooms);
 *   -Dclosure=false   : without the room-closure move of SA (its probability goes to the swap).
 *   -Dpermute=P       : programs solved in a random order, drawn with the seed P (effect of the program
 *                       order, limitations paragraph of the Conclusion); the order is printed, and the results file gets the suffix _orderP.
 * Output: results/results_SA<variant>.csv, one line per run (group, algorithm, seed, rooms, time in s,
 *         capacity violations, unassigned sub-profiles, rooms summed over the programs, rooms given to
 *         several programs; violations, unassigned and shared rooms must be 0 for a feasible solution).
 */
public class ExperimentSA {

    private static final int NB_RUNS = Integer.getInteger("runs", 30);
    private static final int WARMUP = Integer.getInteger("warmup", 1);   // discarded runs before the measured ones (JIT compilation)
    private static final boolean REUSE     = Boolean.parseBoolean(System.getProperty("reuse", "true"));
    private static final boolean AGGREGATE = Boolean.parseBoolean(System.getProperty("aggregate", "true"));
    private static final boolean BLOCK     = Boolean.parseBoolean(System.getProperty("block", "true"));
    private static final boolean CLOSURE   = Boolean.parseBoolean(System.getProperty("closure", "true"));
    private static final Long    PERMUTE   = Long.getLong("permute");     // null: order of the group file

    public static void main(String[] args) throws IOException {
        String[] groupFiles = (args.length > 0) ? args
                : new String[]{"groups/G1.txt", "groups/G2.txt", "groups/G3.txt", "groups/G4.txt"};
        int tailleMaxGroupe = Arrays.stream(RoomConfig.CAPACITES).min().getAsInt();   // C_min (splitting threshold)
        Group.reutilisationDesPlaces = REUSE;
        RecuitSimule.avecFermeture   = CLOSURE;
        String variant = (REUSE ? "" : "_noreuse") + (AGGREGATE ? "" : "_noaggregate") + (BLOCK ? "" : "_noblock")
                       + (CLOSURE ? "" : "_noclosure") + (PERMUTE == null ? "" : "_order" + PERMUTE);

        try (PrintWriter csv = new PrintWriter(new FileWriter("results/results_SA" + variant + System.getProperty("tag", "") + ".csv"))) {
            csv.println("group,algorithm,seed,rooms,time_s,capacity_violations,unassigned,rooms_summed,shared_rooms");

            boolean warm = WARMUP == 0;                 // warm-up runs are made once, on the first group
            for (String gf : groupFiles) {
                String label = Paths.get(gf).getFileName().toString().replaceFirst("\\.txt$", "");
                List<String> programs = new ArrayList<>();
                for (String line : Files.readAllLines(Paths.get(gf))) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) programs.add(line.split("\\s+")[0]);
                }
                if (PERMUTE != null) {
                    Collections.shuffle(programs, new Random(PERMUTE));
                    System.out.println(label + "  order: " + programs);
                }

                int first = warm ? 1 : 1 - WARMUP;          // seeds 1-WARMUP..0: warm-up runs, not recorded
                warm = true;
                for (int seed = first; seed <= NB_RUNS; seed++) {
                    Random random = new Random(seed);           // one generator per run, shared by the programs
                    Set<Integer> blocked = new HashSet<>();     // rooms already opened in this time slot
                    Set<Integer> used = new HashSet<>(), shared = new HashSet<>();
                    int summed = 0;                             // rooms summed over the programs
                    double totalTime = 0;
                    int violations = 0, unassigned = 0;

                    for (String file : programs) {
                        ArrayList<Group> groups = AGGREGATE ? ExecutableRecuit.lireFichier(file, tailleMaxGroupe, 0)
                                                            : lireEtudiants(file);
                        RecuitSimule algo = new RecuitSimule(groups, Collections.unmodifiableSet(new HashSet<>(blocked)), random);
                        algo.executer();

                        int[] assignment = algo.getMeilleureAffectation();
                        totalTime  += algo.getTempsMs() / 1000.0;
                        violations += checkCapacities(assignment, groups);
                        for (int s : assignment) if (s == -1) unassigned++;
                        Set<Integer> rooms = algo.getSallesUtilisees();
                        summed += rooms.size();
                        for (int s : rooms) if (!used.add(s)) shared.add(s);
                        if (BLOCK) blocked.addAll(rooms);
                    }

                    if (seed < 1) {
                        System.out.printf(Locale.US, "%s  warm-up run (seed %d, not recorded)  time = %.1f s%n", label, seed, totalTime);
                        continue;
                    }
                    csv.printf(Locale.US, "%s,SA%s,%d,%d,%.2f,%d,%d,%d,%d%n",
                            label, variant, seed, used.size(), totalTime, violations, unassigned, summed, shared.size());
                    csv.flush();
                    System.out.printf(Locale.US, "%s  seed %2d  rooms = %d  time = %.1f s%s%n",
                            label, seed, used.size(), totalTime,
                            shared.isEmpty() ? "" : "  (" + shared.size() + " rooms given to several programs)");
                }
            }
        }
    }

    /** Ablation without profile aggregation: one sub-profile per student, in the order of the file. */
    static ArrayList<Group> lireEtudiants(String fichier) throws IOException {
        ArrayList<Group> groups = new ArrayList<>();
        int id = 0;
        for (String ligne : Files.readAllLines(Paths.get(fichier))) {
            ligne = ligne.trim();
            if (ligne.length() >= RoomConfig.NBRE_MODULES) {
                groups.add(new Group(id, ligne.substring(0, RoomConfig.NBRE_MODULES), new ArrayList<>(List.of(id + 1))));
                id++;
            }
        }
        return groups;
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
