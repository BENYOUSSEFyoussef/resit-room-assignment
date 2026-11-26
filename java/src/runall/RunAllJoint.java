package runall;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Runs the main experiments of the paper (Table 4) one after the other in the same Java virtual
 * machine, all the methods solving the programs of a time slot jointly: SA, ACO, GA, GA+HC and ARR-JSA,
 * 30 runs per group with the seeds 1..30, on the groups G1 to G4, after one discarded warm-up run
 * per method. Results: results/results_SA_joint.csv, results_ACO_joint.csv, results_GA_joint.csv,
 * results_GAHC_joint.csv and results_ARR-JSA.csv (group, algorithm, seed, rooms, time in s, checks).
 *
 * Usage:  java -cp out runall.RunAllJoint [SA] [ACO] [GA] [GAHC] [ARRJSA]      (default: all five)
 *   -Dgroups=groups/G1.txt,groups/G2.txt  : other group files (default: groups/G1.txt to G4.txt)
 *   -Druns=N, -Dwarmup=W                  : as in the Experiment programs.
 * In Eclipse: Run As > Java Application; the working directory must be the folder that contains
 * groups/ and data/ (the project folder by default).
 */
public class RunAllJoint {

    public static void main(String[] args) throws Exception {
        List<String> methods = args.length > 0 ? List.of(args) : List.of("SA", "ACO", "GA", "GAHC", "ARRJSA");
        String[] groups = System.getProperty("groups", "groups/G1.txt,groups/G2.txt,groups/G3.txt,groups/G4.txt").split(",");
        Files.createDirectories(Path.of("results"));
        for (String g : groups) {
            if (!Files.exists(Path.of(g))) throw new IllegalStateException("group file not found: " + Path.of(g).toAbsolutePath());
        }
        for (String m : methods) {
            long t0 = System.nanoTime();
            System.out.println("=== " + m + " (joint) ===");
            switch (m) {
                case "SA"   -> sa.ExperimentSAJoint.main(groups);
                case "ACO"  -> aco.ExperimentACOJoint.main(groups);
                case "GA"   -> ga.ExperimentGAJoint.run(groups, "GA");
                case "GAHC" -> ga.ExperimentGAJoint.run(groups, "GAHC");
                case "ARRJSA" -> sa.ExperimentARRJSA.main(groups);
                default     -> throw new IllegalArgumentException("unknown method " + m + " (SA, ACO, GA, GAHC or ARRJSA)");
            }
            System.out.printf("=== %s done in %.1f min ===%n", m, (System.nanoTime() - t0) / 6e10);
        }
    }
}
