package runall;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Runs the SEQUENTIAL versions of the methods one after the other in the same Java virtual machine
 * (programs solved one after the other with blocked rooms; first revision, not used in the paper,
 * whose experiments are run by RunAllJoint): SA, ACO, GA, GA+HC and JSA, 30 runs per group with the seeds 1..30,
 * on the groups G1 to G4, after one discarded warm-up run per method (see -Dwarmup in the
 * Experiment programs). Results: results/results_SA.csv, results_ACO.csv, results_GA.csv,
 * results_GAHC.csv and results_JSA.csv (group, algorithm, seed, rooms, time in s, ...).
 *
 * Usage:  java -cp out runall.RunAll [SA] [ACO] [GA] [GAHC] [JSA]      (default: all five)
 *   -Dgroups=groups/G1.txt,groups/G2.txt  : other group files (default: groups/G1.txt to G4.txt)
 *   -Druns=N, -Dwarmup=W                  : as in the Experiment programs.
 * In Eclipse: Run As > Java Application; the working directory must be the folder that contains
 * groups/ and data/ (the project folder by default).
 */
public class RunAll {

    public static void main(String[] args) throws Exception {
        List<String> methods = args.length > 0 ? List.of(args) : List.of("SA", "ACO", "GA", "GAHC", "JSA");
        String[] groups = System.getProperty("groups", "groups/G1.txt,groups/G2.txt,groups/G3.txt,groups/G4.txt").split(",");
        Files.createDirectories(Path.of("results"));
        for (String g : groups) {
            if (!Files.exists(Path.of(g))) throw new IllegalStateException("group file not found: " + Path.of(g).toAbsolutePath());
        }
        for (String m : methods) {
            long t0 = System.nanoTime();
            System.out.println("=== " + m + " ===");
            switch (m) {
                case "SA"   -> sa.ExperimentSA.main(groups);
                case "ACO"  -> aco.ExperimentACO.main(groups);
                case "GA"   -> ga.ExperimentGA.main(groups);
                case "GAHC" -> gahc.ExperimentGAHC.main(groups);
                case "JSA"  -> sa.ExperimentJSA.main(groups);
                default     -> throw new IllegalArgumentException("unknown method " + m + " (SA, ACO, GA, GAHC or JSA)");
            }
            System.out.printf("=== %s done in %.1f min ===%n", m, (System.nanoTime() - t0) / 6e10);
        }
    }
}
