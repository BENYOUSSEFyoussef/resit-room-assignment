// GAConjoint.java
package ga;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

/**
 * Joint version of GA and GA+HC: all the sub-profiles of a time slot (all its programs) are
 * assigned in a single search, instead of one program after the other. Same parameters,
 * initialization, roulette-wheel selection, uniform crossover, random-reset mutation, elitism and,
 * for GA+HC (avecHC = true), the same Hill Climbing as GeneticHillClimbing.java. The only
 * differences are
 *  - a room may host the sub-profiles of one program only (exclusivity), checked like the
 *    capacity in the initialization, the mutation and the Hill Climbing, instead of the rooms
 *    blocked by the previous programs;
 *  - the cost adds, to the rooms used and to the capacity penalty of GA (3000 per extra seat),
 *    a penalty of 3000 per additional program in a room (crossover may mix programs) and of 1000
 *    per sub-profile left without a room.
 */
public class GAConjoint {

    private final ArrayList<Group> groups;   // sub-profiles of the time slot, program by program
    private final int[]  prog;               // program of each sub-profile
    private final int    K;                  // number of programs
    private final boolean avecHC;
    private final int    M = RoomConfig.NBRE_MODULES, S = RoomConfig.NBRE_SALLES;

    private final int    populationSize  = 80;
    private final int    maxGenerations  = 1000;
    private final double tauxCroisement  = Double.parseDouble(System.getProperty("pc", "0.7"));   // sensitivity: -Dpc
    private final double tauxMutation    = 0.01;
    private final int    freqLocalSearch = 5;    // GA+HC
    private final int    maxIterHC       = 10;   // GA+HC

    private final Random random;
    private double tempsMs;
    private int[]  meilleureAffectation;

    public GAConjoint(ArrayList<Group> groups, int[] prog, int K, boolean avecHC, Random random) {
        this.groups = groups; this.prog = prog; this.K = K; this.avecHC = avecHC; this.random = random;
    }

    public void executer() {
        long debut = System.nanoTime();
        ArrayList<int[]> population = initialiserPopulation();
        int[] meilleur     = trouverMeilleur(population);
        int   coutMeilleur = calculerCout(meilleur);

        for (int gen = 0; gen < maxGenerations; gen++) {
            ArrayList<int[]> nouvellePopulation = new ArrayList<>();
            nouvellePopulation.add(meilleur.clone());   // elitism
            while (nouvellePopulation.size() < populationSize) {
                int[] parent1 = selectionRoulette(population);
                int[] parent2 = selectionRoulette(population);
                if (random.nextDouble() < tauxCroisement) {
                    int[][] enfants = croisementUniforme(parent1, parent2);
                    mutationRandomReset(enfants[0]);
                    mutationRandomReset(enfants[1]);
                    nouvellePopulation.add(enfants[0]);
                    nouvellePopulation.add(enfants[1]);
                } else {
                    nouvellePopulation.add(parent1.clone());
                    nouvellePopulation.add(parent2.clone());
                }
            }
            if (avecHC && (gen % freqLocalSearch == 0 || gen == maxGenerations - 1)) {
                int[] improved = hillClimbing(meilleur.clone(), maxIterHC);
                int improvedCout = calculerCout(improved);
                if (improvedCout < coutMeilleur) { meilleur = improved; coutMeilleur = improvedCout; }
            }
            population = nouvellePopulation;
            int[] courantMeilleur = trouverMeilleur(population);
            int   courantCout     = calculerCout(courantMeilleur);
            if (courantCout < coutMeilleur) { meilleur = courantMeilleur.clone(); coutMeilleur = courantCout; }
        }
        tempsMs = (System.nanoTime() - debut) / 1_000_000.0;
        meilleureAffectation = meilleur;
    }

    /** Same Hill Climbing as GeneticHillClimbing.java. */
    private int[] hillClimbing(int[] individu, int maxIter) {
        int coutCourant = calculerCout(individu);
        int passeSansGain = 0;
        while (passeSansGain < maxIter) {
            boolean amelioration = false;
            Integer[] ordreGroupes = ordreAleatoire(groups.size());
            for (int g : ordreGroupes) {
                int salleActuelle = individu[g];
                int[][] chargesSansG = calculerChargesSans(individu, g);
                int meilleureSalle = salleActuelle, meilleurCout = coutCourant;
                for (int s = 0; s < S; s++) {
                    if (s == salleActuelle) continue;
                    if (!peutAffecterGroupe(g, s, chargesSansG)) continue;
                    individu[g] = s;
                    int coutEssai = calculerCout(individu);
                    individu[g] = salleActuelle;
                    if (coutEssai < meilleurCout) { meilleurCout = coutEssai; meilleureSalle = s; }
                }
                if (meilleureSalle != salleActuelle) {
                    individu[g] = meilleureSalle; coutCourant = meilleurCout; amelioration = true;
                }
            }
            passeSansGain = amelioration ? 0 : passeSansGain + 1;
        }
        return individu;
    }

    private ArrayList<int[]> initialiserPopulation() {
        ArrayList<int[]> pop = new ArrayList<>();
        for (int i = 0; i < populationSize; i++) {
            int[] individu = new int[groups.size()];
            Arrays.fill(individu, -1);
            int[][] charges = new int[M + K][S];
            Integer[] ordreSalles = ordreAleatoire(S);
            for (int g = 0; g < groups.size(); g++) {
                for (int s : ordreSalles) {
                    if (peutAffecterGroupe(g, s, charges)) {
                        individu[g] = s;
                        mettreAJourCharges(g, s, charges);
                        break;
                    }
                }
            }
            pop.add(individu);
        }
        return pop;
    }

    /** Same roulette wheel as GeneticAlgorithm.java. */
    private int[] selectionRoulette(ArrayList<int[]> population) {
        int n = population.size();
        double[] fitness = new double[n];
        double total = 0.0;
        for (int i = 0; i < n; i++) { fitness[i] = 1.0 / (1.0 + calculerCout(population.get(i))); total += fitness[i]; }
        double[] qi = new double[n];
        qi[0] = fitness[0] / total;
        for (int i = 1; i < n; i++) qi[i] = qi[i - 1] + fitness[i] / total;
        double r = random.nextDouble();
        for (int j = 0; j < n; j++) if (r <= qi[j]) return population.get(j);
        return population.get(n - 1);
    }

    private int[][] croisementUniforme(int[] p1, int[] p2) {
        int[] e1 = p1.clone(), e2 = p2.clone();
        for (int i : ordreAleatoire(groups.size())) {
            if (random.nextDouble() < 0.5) { int t = e1[i]; e1[i] = e2[i]; e2[i] = t; }
        }
        return new int[][]{e1, e2};
    }

    private void mutationRandomReset(int[] individu) {
        if (random.nextDouble() > tauxMutation) return;
        int g = random.nextInt(groups.size());
        int[][] chargesSansG = calculerChargesSans(individu, g);
        for (int s : ordreAleatoire(S)) {
            if (s == individu[g]) continue;
            if (peutAffecterGroupe(g, s, chargesSansG)) { individu[g] = s; return; }
        }
    }

    /** Rooms used + 3000 per extra seat + 3000 per additional program in a room + 1000 per unassigned sub-profile. */
    public int calculerCout(int[] a) {
        int[][] charges = new int[M][S];
        int[][] presence = new int[K][S];
        boolean[] utilisee = new boolean[S];
        int nbSalles = 0, nonAffectes = 0, penalite = 0;
        for (int g = 0; g < groups.size(); g++) {
            int s = a[g];
            if (s == -1) { nonAffectes++; continue; }
            if (!utilisee[s]) { utilisee[s] = true; nbSalles++; }
            presence[prog[g]][s] = 1;
            Group group = groups.get(g);
            for (int m = 0; m < M; m++) if (group.hasModule(m)) charges[m][s] += group.size;
        }
        for (int m = 0; m < M; m++)
            for (int s = 0; s < S; s++)
                if (charges[m][s] > RoomConfig.CAPACITES[s]) penalite += (charges[m][s] - RoomConfig.CAPACITES[s]) * 3000;
        for (int s = 0; s < S; s++) {
            int programmes = 0;
            for (int k = 0; k < K; k++) programmes += presence[k][s];
            if (programmes > 1) penalite += (programmes - 1) * 3000;
        }
        return nbSalles + penalite + 1000 * nonAffectes;
    }

    private int[] trouverMeilleur(ArrayList<int[]> population) {
        int[] meilleur = population.get(0);
        int min = calculerCout(meilleur);
        for (int[] ind : population) { int f = calculerCout(ind); if (f < min) { min = f; meilleur = ind; } }
        return meilleur;
    }

    /** Rows 0..M-1: loads of the modules; rows M..M+K-1: number of sub-profiles of each program in the room. */
    private boolean peutAffecterGroupe(int g, int s, int[][] charges) {
        for (int k = 0; k < K; k++) if (k != prog[g] && charges[M + k][s] > 0) return false;
        Group group = groups.get(g);
        for (int m = 0; m < M; m++)
            if (group.hasModule(m) && charges[m][s] + group.size > RoomConfig.CAPACITES[s]) return false;
        return true;
    }

    private void mettreAJourCharges(int g, int s, int[][] charges) {
        Group group = groups.get(g);
        for (int m = 0; m < M; m++) if (group.hasModule(m)) charges[m][s] += group.size;
        charges[M + prog[g]][s]++;
    }

    private int[][] calculerChargesSans(int[] assign, int excludeG) {
        int[][] charges = new int[M + K][S];
        for (int g = 0; g < groups.size(); g++) {
            if (g == excludeG || assign[g] == -1) continue;
            mettreAJourCharges(g, assign[g], charges);
        }
        return charges;
    }

    private Integer[] ordreAleatoire(int n) {
        Integer[] ordre = new Integer[n];
        for (int i = 0; i < n; i++) ordre[i] = i;
        Collections.shuffle(Arrays.asList(ordre), random);
        return ordre;
    }

    public int[]  getMeilleureAffectation() { return meilleureAffectation; }
    public double getTempsMs()              { return tempsMs; }
}
