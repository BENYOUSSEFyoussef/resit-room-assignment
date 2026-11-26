package gahc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;


public class GeneticHillClimbing {

    private final ArrayList<Group> groups;
 
    private final int nbreModules;
    
    // Plus cohérent avec les autres algorithmes et plus lisible.
    private final Set<Integer> sallesBloquees;

    private final Random random;
    private double tempsMs;

    // ---- Paramètres GA -------------------------------------------------------
    private final int    populationSize = 80;
    private final int    maxGenerations = 1000;
    private final double tauxCroisement = 0.7;
    private final double tauxMutation   = 0.01;

    // ---- Paramètres Hill Climbing --------------------------------------------
    /** Déclencher le HC tous les freqLocalSearch générations. */
    private final int freqLocalSearch = 5;

 
    /** Passes max sans amélioration avant arrêt du HC (sur individus intermédiaires). */
    private final int maxIterHC       = 10;

    private int[] meilleureAffectation;

    // =========================================================================
    // Constructeurs
    // =========================================================================

    /** Constructeur filière unique (aucune salle bloquée). */
    public GeneticHillClimbing(ArrayList<Group> groups) {
        this(groups, Collections.emptySet());
    }

    /** Constructeur multi-filières : exclut les salles déjà occupées. */
    public GeneticHillClimbing(ArrayList<Group> groups, Set<Integer> sallesBloquees) {
        this(groups, sallesBloquees, new Random());
    }

    public GeneticHillClimbing(ArrayList<Group> groups, Set<Integer> sallesBloquees, Random random) {
        this.random         = random;
        this.groups         = groups;
        this.sallesBloquees = sallesBloquees;

        // Détection automatique du nombre de modules depuis le premier groupe
        this.nbreModules = groups.isEmpty() ? 6 : groups.get(0).getNbreModules();
        
    }

    // =========================================================================
    // Boucle principale
    // =========================================================================

    public void executer() {
        long debut = System.nanoTime();

        ArrayList<int[]> population   = initialiserPopulation();
        int[]            meilleur     = trouverMeilleur(population);
        int              coutMeilleur = calculerCout(meilleur, groups);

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

            // Hill Climbing périodique sur les meilleurs individus
            if (gen % freqLocalSearch == 0 || gen == maxGenerations - 1) {
                int[] improved = hillClimbing(meilleur.clone(), maxIterHC);
                int improvedCout = calculerCout(improved, groups);
                if (improvedCout < coutMeilleur) {
                    meilleur = improved;
                    coutMeilleur = improvedCout;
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

    private int[] hillClimbing(int[] individu, int maxIter) {
        int coutCourant   = calculerCout(individu, groups);
        int passeSansGain = 0;

        while (passeSansGain < maxIter) {
            boolean amelioration = false;

            // Ordre aléatoire pour éviter les biais positionnels
            Integer[] ordreGroupes = ordreAleatoire(groups.size());

            for (int g : ordreGroupes) {
                Group   group         = groups.get(g);
                int     salleActuelle = individu[g];

                // Charges sans la contribution du groupe g — calculées UNE SEULE FOIS
                int[][] chargesSansG  = calculerChargesSans(individu, g);

                int meilleureSalle = salleActuelle;
                int meilleurCout   = coutCourant;

                // Évaluer toutes les salles disponibles pour ce groupe
                for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                    if (s == salleActuelle) continue;
                    if (!peutAffecterGroupe(group, s, chargesSansG)) continue;

                    // Tester le déplacement sans modifier définitivement l'individu
                    individu[g]   = s;
                    int coutEssai = calculerCout(individu, groups);
                    individu[g]   = salleActuelle;   // restaurer avant de comparer

                    if (coutEssai < meilleurCout) {
                        meilleurCout   = coutEssai;
                        meilleureSalle = s;
                    }
                }

                // Appliquer le meilleur déplacement trouvé pour ce groupe
                if (meilleureSalle != salleActuelle) {
                    individu[g] = meilleureSalle;
                    coutCourant = meilleurCout;
                    amelioration = true;
                }
            }

            passeSansGain = amelioration ? 0 : passeSansGain + 1;
        }

        return individu;
    }


    // =========================================================================
    // Initialisation de la population
    // =========================================================================

    private ArrayList<int[]> initialiserPopulation() {
        ArrayList<int[]> pop = new ArrayList<>();

        for (int i = 0; i < populationSize; i++) {
            int[]   individu = new int[groups.size()];
            Arrays.fill(individu, -1);
            int[][] charges  = new int[nbreModules][RoomConfig.NBRE_SALLES];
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

    private int[] selectionRoulette(ArrayList<int[]> population) {
        double[] fitnesses = new double[population.size()];
        double   somme     = 0.0;

        for (int i = 0; i < population.size(); i++) {
            fitnesses[i] = 1.0 / (1.0 + calculerCout(population.get(i), groups));
            somme += fitnesses[i];
        }

        double r     = random.nextDouble() * somme;
        double cumul = 0.0;
        for (int i = 0; i < population.size(); i++) {
            cumul += fitnesses[i];
            if (r <= cumul) return population.get(i);
        }
        return population.get(population.size() - 1);
    }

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

    // =========================================================================
    // Mutation
    // =========================================================================

    /**
     * BUG MUTATION CORRIGÉ : les charges sont calculées sans le groupe g,
     * évitant le biais dans la vérification de capacité.
     */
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
        int   minFitness = calculerCout(meilleur, groups);
        for (int[] ind : population) {
            int f = calculerCout(ind, groups);
            if (f < minFitness) { minFitness = f; meilleur = ind; }
        }
        return meilleur;
    }

    /**
     * Une salle est invalide si elle est bloquée par une filière précédente
     * ou si elle dépasse la capacité pour un module actif du groupe.
     */
    private boolean peutAffecterGroupe(Group group, int s, int[][] charges) {
        if (sallesBloquees.contains(s)) return false;
        for (int m = 0; m < nbreModules; m++) {
            if (group.hasModule(m) && charges[m][s] + group.size > RoomConfig.CAPACITES[s]) {
                return false;
            }
        }
        return true;
    }

    private void mettreAJourCharges(Group group, int s, int[][] charges) {
        for (int m = 0; m < nbreModules; m++) {
            if (group.hasModule(m)) charges[m][s] += group.size;
        }
    }

    /** Charges sans la contribution du groupe excludeG — pour HC et mutation. */
    private int[][] calculerChargesSans(int[] assign, int excludeG) {
        int[][] charges = new int[nbreModules][RoomConfig.NBRE_SALLES];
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
     * Retourne les salles utilisées dans la meilleure affectation.
     * Appelé par ExecutableMultiFiliereGALS pour mettre à jour le pool global.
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

    /** Expose nbreModules pour que UtilGA puisse afficher correctement. */
    public int getNbreModules() {
        return nbreModules;
    }

    public int[] getMeilleureAffectation() {
        if (meilleureAffectation == null) {
            throw new IllegalStateException(
                "Aucune solution disponible — appelez executer() avant d'accéder au résultat.");
        }
        return meilleureAffectation.clone();
    }
}