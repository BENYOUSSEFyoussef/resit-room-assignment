// ACOConjoint.java
package aco;

import java.util.ArrayList;
import java.util.Random;

/**
 * Joint version of ACO: all the sub-profiles of a time slot (all its programs) are assigned in a
 * single search, instead of one program after the other. Same parameters, pheromone model,
 * heuristic information and update rule as ACO.java; the only differences are
 *  - a room may host the sub-profiles of one program only (exclusivity, owner of the room),
 *    instead of the rooms blocked by the previous programs;
 *  - the cost counts the rooms used plus 1000 per sub-profile left without a room.
 */
public class ACOConjoint {

    private final ArrayList<Group> groupes;   // sub-profiles of the time slot, program by program
    private final int[]            prog;      // program of each sub-profile
    private final int              nbGroupes;
    private final double[][]       pheromones;
    private static final int    nombreFourmis = 80;
    private static final double alpha         = Double.parseDouble(System.getProperty("alpha", "1"));   // sensitivity: -Dalpha
    private static final double beta          = Double.parseDouble(System.getProperty("beta", "2"));    // sensitivity: -Dbeta
    private static final double rho           = 0.3;
    private static final double Q             = 100.0;
    private final int           maxIterations = 1000;
    private static final int    PENALITE      = 1000;

    private final Random random;
    private double tempsMs;
    private int[]  meilleureAffectation;
    private int    meilleurCout = Integer.MAX_VALUE;

    public ACOConjoint(ArrayList<Group> groupes, int[] prog, Random random) {
        this.groupes    = groupes;
        this.prog       = prog;
        this.nbGroupes  = groupes.size();
        this.random     = random;
        this.pheromones = new double[nbGroupes][RoomConfig.NBRE_SALLES];
        for (double[] row : pheromones) java.util.Arrays.fill(row, 0.1);
    }

    public void executer() {
        long debut = System.nanoTime();
        for (int iter = 0; iter < maxIterations; iter++) {
            ArrayList<int[]>   solutions = new ArrayList<>();
            ArrayList<Integer> couts     = new ArrayList<>();
            for (int f = 0; f < nombreFourmis; f++) {
                int[] affectation = construireSolution();
                int   cout        = calculerCout(affectation);
                solutions.add(affectation);
                couts.add(cout);
                if (cout < meilleurCout) { meilleureAffectation = affectation.clone(); meilleurCout = cout; }
            }
            mettreAJourPheromones(solutions, couts);
        }
        tempsMs = (System.nanoTime() - debut) / 1_000_000.0;
    }

    private int[] construireSolution() {
        int[] affectation = new int[nbGroupes];
        java.util.Arrays.fill(affectation, -1);
        int[][] charges = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        int[]   owner   = new int[RoomConfig.NBRE_SALLES];
        java.util.Arrays.fill(owner, -1);

        for (int g = 0; g < nbGroupes; g++) {
            Group groupe = groupes.get(g);
            double[] probs = new double[RoomConfig.NBRE_SALLES];
            double   somme = 0.0;
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (peutAffecterGroupe(g, s, charges, owner)) {
                    double tau = alpha == 1.0 ? pheromones[g][s] : Math.pow(pheromones[g][s], alpha);   // pow(x, 1) = x
                    double eta = heuristique(groupe, s, charges);
                    probs[s]   = tau * (beta == 1.0 ? eta : Math.pow(eta, beta));
                    somme     += probs[s];
                }
            }
            if (somme == 0.0) continue;
            double r = random.nextDouble() * somme, cumul = 0.0;
            int choix = -1;
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (probs[s] == 0.0) continue;
                cumul += probs[s];
                choix  = s;
                if (r <= cumul) break;
            }
            if (choix != -1) {
                affectation[g] = choix;
                for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
                    if (groupe.hasModule(m)) charges[m][choix] += groupe.size;
                if (owner[choix] == -1) owner[choix] = prog[g];
            }
        }
        return affectation;
    }

    /** Capacity at every module of the sub-profile, and the room is unused or owned by its program. */
    private boolean peutAffecterGroupe(int g, int s, int[][] charges, int[] owner) {
        if (owner[s] != -1 && owner[s] != prog[g]) return false;
        Group groupe = groupes.get(g);
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
            if (groupe.hasModule(m) && charges[m][s] + groupe.size > RoomConfig.CAPACITES[s]) return false;
        return true;
    }

    /** Same heuristic information as ACO.java. */
    private double heuristique(Group groupe, int s, int[][] charges) {
        int cap = RoomConfig.CAPACITES[s];
        int chargeActuelle = 0;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
            if (groupe.hasModule(m)) chargeActuelle = Math.max(chargeActuelle, charges[m][s]);
        double tauxRemplissage = (double) chargeActuelle / cap;
        return chargeActuelle > 0 ? 10.0 + tauxRemplissage * 90.0 : 0.1;
    }

    private void mettreAJourPheromones(ArrayList<int[]> solutions, ArrayList<Integer> couts) {
        for (int g = 0; g < nbGroupes; g++)
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) pheromones[g][s] *= (1.0 - rho);
        int nbMeilleures = Math.min(10, nombreFourmis);
        for (int k = 0; k < nbMeilleures; k++) {
            int idx = -1, min = Integer.MAX_VALUE;
            for (int i = 0; i < couts.size(); i++) if (couts.get(i) < min) { min = couts.get(i); idx = i; }
            int[] sol = solutions.get(idx);
            for (int g = 0; g < nbGroupes; g++) if (sol[g] != -1) pheromones[g][sol[g]] += Q / min;
            couts.set(idx, Integer.MAX_VALUE);
        }
    }

    private int calculerCout(int[] affectation) {
        boolean[] utilisee = new boolean[RoomConfig.NBRE_SALLES];
        int count = 0, nonAffectes = 0;
        for (int s : affectation) {
            if (s == -1) { nonAffectes++; continue; }
            if (!utilisee[s]) { utilisee[s] = true; count++; }
        }
        return count + PENALITE * nonAffectes;
    }

    public int[]  getMeilleureAffectation() { return meilleureAffectation; }
    public double getTempsMs()              { return tempsMs; }
}
