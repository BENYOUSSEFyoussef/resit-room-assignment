package ga;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Opérateurs actifs par défaut :
 *   Sélection  — roulette wheel
 *   Croisement — uniform crossover (croisementUniforme)
 *   Mutation   — random reset
 *
 * Paramètre supplémentaire :
 *   sallesBloquees — salles déjà utilisées par les filières précédentes.
 *                    Exclues dès l'initialisation de la population et
 *                    dans toutes les opérations qui choisissent une salle.
 */
public class GeneticAlgorithm {

    private final ArrayList<Group> groups;
    private final int    populationSize = 80;
    private final int    maxGenerations = 1000;
    private final double tauxCroisement = 0.7;
    private final double tauxMutation   = 0.01;
    private final Random random;
    private double tempsMs;

    private final Set<Integer> sallesBloquees;

    private int[] meilleureAffectation;

    public GeneticAlgorithm(ArrayList<Group> groups, Set<Integer> sallesBloquees) {
        this(groups, sallesBloquees, new Random());
    }

    public GeneticAlgorithm(ArrayList<Group> groups, Set<Integer> sallesBloquees, Random random) {
        this.random        = random;
        this.groups        = groups;
        this.sallesBloquees = sallesBloquees;
    }

    public void executer() {
        long debut = System.nanoTime();

        ArrayList<int[]> population    = initialiserPopulation();
        int[]            meilleur      = trouverMeilleur(population);
        int              coutMeilleur  = calculerCout(meilleur, groups);

        for (int gen = 0; gen < maxGenerations; gen++) {
            ArrayList<int[]> nouvellePopulation = new ArrayList<>();
            nouvellePopulation.add(meilleur.clone());   // élitisme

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

            population = nouvellePopulation;

            int[] courantMeilleur = trouverMeilleur(population);
            int   courantCout     = calculerCout(courantMeilleur, groups);

            if (courantCout < coutMeilleur) {
                meilleur     = courantMeilleur.clone();
                coutMeilleur = courantCout;
            }
        }

        long   fin     = System.nanoTime();
        tempsMs = (fin - debut) / 1_000_000.0;

        meilleureAffectation = meilleur;
    }

    private ArrayList<int[]> initialiserPopulation() {
        ArrayList<int[]> pop = new ArrayList<>();

        for (int i = 0; i < populationSize; i++) {
            int[]   individu = new int[groups.size()];
            Arrays.fill(individu, -1);
            int[][] charges  = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];

            Integer[] ordreSalles = ordreAleatoire(RoomConfig.NBRE_SALLES);

            for (int g = 0; g < groups.size(); g++) {
                Group group = groups.get(g);
                for (int s : ordreSalles) {
                    if (peutAffecterGroupe(group, s, charges)) {
                        individu[g] = s;
                        mettreAJourCharges(group, s, charges);
                        break;
                    }
                }
            }
            pop.add(individu);
        }
        return pop;
    }

    // =========================================================================
    // Sélection
    // =========================================================================

//     Méthode de sélection par Roulette Wheel (version classique avec qi cumulatifs)
  private int[] selectionRoulette(ArrayList<int[]> population) {
      
      int n = population.size();
      double[] fitness = new double[n];
      double totalFitness = 0.0;

      // Étape 1 : Calculer le fitness de chaque individu
      for (int i = 0; i < n; i++) {
          fitness[i] = 1.0 / (1.0 + calculerCout(population.get(i), groups)); // inverse du coût
          totalFitness += fitness[i];
      }

      // Étape 2 : Calculer les probabilités pi = f(vi) / F
      double[] pi = new double[n];
      for (int i = 0; i < n; i++) {
          pi[i] = fitness[i] / totalFitness;
      }

      // Étape 3 : Calculer les probabilités cumulatives qi
      double[] qi = new double[n];
      qi[0] = pi[0];
      for (int i = 1; i < n; i++) {
          qi[i] = qi[i-1] + pi[i];
      }

      // Étape 4 : Tirer un nombre aléatoire r entre 0 et 1
      double r = random.nextDouble();

      // Étape 5 : Trouver le plus petit j tel que r ≤ qj
      for (int j = 0; j < n; j++) {
          if (r <= qi[j]) {
              return population.get(j);
          }
      }

      // Par sécurité (ne devrait jamais arriver)
      return population.get(n - 1);
  }

    // --- Alternatives disponibles (non utilisées par défaut) ---

    @SuppressWarnings("unused")
    private int[] selectionTournament(ArrayList<int[]> population) {
        int tournamentSize = 6;
        int[] meilleur     = null;
        int   meilleurCout = Integer.MAX_VALUE;
        for (int i = 0; i < tournamentSize; i++) {
            int[] candidat = population.get(random.nextInt(population.size()));
            int   cout     = calculerCout(candidat, groups);
            if (cout < meilleurCout) { meilleurCout = cout; meilleur = candidat; }
        }
        return meilleur;
    }

    @SuppressWarnings("unused")
    private int[] selectionRank(ArrayList<int[]> population) {
        ArrayList<int[]> sorted = new ArrayList<>(population);
        sorted.sort((a, b) -> Integer.compare(calculerCout(a, groups), calculerCout(b, groups)));
        int    n         = sorted.size();
        double totalRank = n * (n + 1) / 2.0;
        double r         = random.nextDouble() * totalRank;
        double cumul     = 0.0;
        for (int i = 0; i < n; i++) {
            cumul += (n - i);
            if (r <= cumul) return sorted.get(i);
        }
        return sorted.get(0);
    }

    @SuppressWarnings("unused")
    private int[] selectionSUS(ArrayList<int[]> population) {
        double[] fitnesses = new double[population.size()];
        double   somme     = 0.0;
        for (int i = 0; i < population.size(); i++) {
            fitnesses[i] = 1.0 / (1.0 + calculerCout(population.get(i), groups));
            somme += fitnesses[i];
        }
        double step    = somme / 2.0;
        double pointer = random.nextDouble() * step;
        for (int i = 0; i < population.size(); i++) {
            pointer += step;
            if (pointer >= somme) pointer -= somme;
            double cumul = 0.0;
            for (int j = 0; j < population.size(); j++) {
                cumul += fitnesses[j];
                if (pointer <= cumul) return population.get(j);
            }
        }
        return population.get(0);
    }

    // =========================================================================
    // Croisement
    // =========================================================================

    private int[][] croisementUniforme(int[] p1, int[] p2) {
        int      n       = groups.size();
        int[]    enfant1 = p1.clone();
        int[]    enfant2 = p2.clone();
        Integer[] indices = ordreAleatoire(n);
        for (int i : indices) {
            if (random.nextDouble() < 0.5) {
                int t = enfant1[i]; enfant1[i] = enfant2[i]; enfant2[i] = t;
            }
        }
        return new int[][]{enfant1, enfant2};
    }

    @SuppressWarnings("unused")
    private int[][] croisementUnPoint(int[] p1, int[] p2) {
        int n = groups.size(); int rnd = random.nextInt(n);
        int[] e1 = p1.clone(); int[] e2 = p2.clone();
        for (int i = rnd; i < n; i++) { int t = e1[i]; e1[i] = e2[i]; e2[i] = t; }
        return new int[][]{e1, e2};
    }

    @SuppressWarnings("unused")
    private int[][] croisementDeuxPoints(int[] p1, int[] p2) {
        int n = groups.size();
        if (n < 2) return new int[][]{p1.clone(), p2.clone()};
        int pt1 = random.nextInt(n); int pt2 = random.nextInt(n);
        if (pt1 > pt2) { int t = pt1; pt1 = pt2; pt2 = t; }
        int[] e1 = p1.clone(); int[] e2 = p2.clone();
        for (int i = pt1; i <= pt2; i++) { int t = e1[i]; e1[i] = e2[i]; e2[i] = t; }
        return new int[][]{e1, e2};
    }

    

    @SuppressWarnings("unused")
    private int[][] croisementMultiPoints(int[] p1, int[] p2, int maxPoints) {
        int n = groups.size(); int[] e1 = p1.clone(); int[] e2 = p2.clone();
        int nbPts = 3 + random.nextInt(maxPoints);
        int[] points = new int[nbPts];
        for (int i = 0; i < nbPts; i++) points[i] = random.nextInt(n);
        Arrays.sort(points);
        boolean swap = true; int start = 0;
        for (int pt : points) {
            if (swap) for (int i = start; i < pt; i++) { int t = e1[i]; e1[i] = e2[i]; e2[i] = t; }
            swap = !swap; start = pt;
        }
        if (swap) for (int i = start; i < n; i++) { int t = e1[i]; e1[i] = e2[i]; e2[i] = t; }
        return new int[][]{e1, e2};
    }

    @SuppressWarnings("unused")
    private int[][] croisementHalfUniform(int[] p1, int[] p2) {
        int n = groups.size(); int[] e1 = p1.clone(); int[] e2 = p2.clone();
        ArrayList<Integer> indices = new ArrayList<>();
        for (int i = 0; i < n; i++) indices.add(i);
        Collections.shuffle(indices, random);
        for (int i = 0; i < n / 2; i++) {
            int pos = indices.get(i); int t = e1[pos]; e1[pos] = e2[pos]; e2[pos] = t;
        }
        return new int[][]{e1, e2};
    }

    // =========================================================================
    // Mutation
    // =========================================================================


    private void mutationRandomReset(int[] individu) {
        if (random.nextDouble() > tauxMutation) return;

        int   g     = random.nextInt(groups.size());
        Group group = groups.get(g);
        int[][] chargesSansG = calculerChargesSans(individu, g);

        Integer[] ordreSalles = ordreAleatoire(RoomConfig.NBRE_SALLES);
        for (int s : ordreSalles) {
            if (s == individu[g]) continue;
            if (peutAffecterGroupe(group, s, chargesSansG)) {
                individu[g] = s;
                return;
            }
        }
    }

    @SuppressWarnings("unused")
    private void mutationSwap(int[] individu) {
        if (random.nextDouble() > tauxMutation) return;
        int g1 = random.nextInt(groups.size());
        int g2 = random.nextInt(groups.size());
        while (g1 == g2) g2 = random.nextInt(groups.size());
        int t = individu[g1]; individu[g1] = individu[g2]; individu[g2] = t;
    }

    // =========================================================================
    // Fitness et coût
    // =========================================================================

    public static int calculerCout(int[] assignGroup, ArrayList<Group> groups) {
        boolean[] utilisee = new boolean[RoomConfig.NBRE_SALLES];
        int nbSalles = 0;
        int penalite = 0;

        for (int s : assignGroup) {
            if (s != -1 && !utilisee[s]) {
                utilisee[s] = true;
                nbSalles++;
            }
        }

        int[][] charges = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        for (int g = 0; g < groups.size(); g++) {
            Group group = groups.get(g);
            int salle = assignGroup[g];
            if (salle == -1) continue;
            for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
                if (group.hasModule(m)) charges[m][salle] += group.size;
            }
        }

        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (charges[m][s] > RoomConfig.CAPACITES[s]) {
                    penalite += (charges[m][s] - RoomConfig.CAPACITES[s]) * 3000;
                }
            }
        }
        return nbSalles + penalite;
    }


    // =========================================================================
    // Méthodes auxiliaires
    // =========================================================================

    private int[] trouverMeilleur(ArrayList<int[]> population) {
        int[] meilleur   = population.get(0);
        int   minFitness = calculerCout(meilleur,groups);
        for (int[] ind : population) {
            int f = calculerCout(ind, groups);
            if (f < minFitness) { minFitness = f; meilleur = ind; }
        }
        return meilleur;
    }

    /**
     * Une salle est invalide si elle figure dans sallesBloquees (réservée
     * par une filière précédente) ou si elle dépasse la capacité pour un module actif.
     */
    private boolean peutAffecterGroupe(Group group, int s, int[][] charges) {
        if (sallesBloquees.contains(s)) return false;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            if (group.hasModule(m) && charges[m][s] + group.size > RoomConfig.CAPACITES[s]) {
                return false;
            }
        }
        return true;
    }

    private void mettreAJourCharges(Group group, int s, int[][] charges) {
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            if (group.hasModule(m)) charges[m][s] += group.size;
        }
    }

    private int[][] calculerChargesSans(int[] assign, int excludeG) {
        int[][] charges = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        for (int g = 0; g < groups.size(); g++) {
            if (g == excludeG || assign[g] == -1) continue;
            mettreAJourCharges(groups.get(g), assign[g], charges);
        }
        return charges;
    }

    private Integer[] ordreAleatoire(int n) {
        Integer[] ordre = new Integer[n];
        for (int i = 0; i < n; i++) ordre[i] = i;
        Collections.shuffle(Arrays.asList(ordre), random);
        return ordre;
    }

    /**
     * Retourne les indices des salles utilisées dans la meilleure affectation.
     * Appelé par ExecutableGA pour alimenter le Set global après chaque filière.
     */
    public double getTempsMs() { return tempsMs; }

    public Set<Integer> getSallesUtilisees() {
        Set<Integer> utilisees = new HashSet<>();
        if (meilleureAffectation != null) {
            for (int s : meilleureAffectation) {
                if (s != -1) utilisees.add(s);
            }
        }
        return utilisees;
    }

    /**
     * @throws IllegalStateException si executer() n'a pas encore été appelé.
     */
    public int[] getMeilleureAffectation() {
        if (meilleureAffectation == null) {
            throw new IllegalStateException(
                "Aucune solution disponible — appelez executer() avant d'accéder au résultat.");
        }
        return meilleureAffectation.clone();
    }
}