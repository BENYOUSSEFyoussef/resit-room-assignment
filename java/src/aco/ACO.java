package aco;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Algorithme de Colonie de Fourmis (ACO) pour l'affectation de groupes aux salles.
 *
 * Paramètres :
 *   alpha          — importance des phéromones (exploitation)
 *   beta           — importance de l'heuristique (exploration)
 *   rho            — taux d'évaporation (0 < rho < 1)
 *   Q              — constante de dépôt de phéromones
 *   maxIterations  — nombre d'itérations
 *   sallesBloquees — salles déjà occupées par les filières précédentes (exclues dès le départ)
 */
public class ACO {

    private final ArrayList<Group> groupes;
    private final int              nbGroupes;

    private final double[][] pheromones;   // [groupe][salle]
    private static final int   nombreFourmis =80;
    private static final double alpha      = 1;
    private static final double beta       = 2.0;
    private static final double rho        = 0.3;
    private static final double Q          = 100.0;
    private final int maxIterations   = 1000;

    /**
     * Salles interdites à cette filière car déjà utilisées par une filière précédente.
     * Transmis par ExecutableACO et consulté dans peutAffecterGroupe().
     */
    private final Set<Integer> sallesBloquees;

    private final Random random;
    private double tempsMs;

    private int[] meilleureAffectation;
    private int   meilleurCout = Integer.MAX_VALUE;

    /** Étude d'ablation (-Dheuristic=false) : sans information heuristique (eta = 1), seules les phéromones guident les fourmis. */
    public static boolean avecHeuristique = true;

    // -------------------------------------------------------------------------
    // Constructeur
    // -------------------------------------------------------------------------

    public ACO(ArrayList<Group> groupes, Set<Integer> sallesBloquees) {
        this(groupes, sallesBloquees, new Random());
    }

    public ACO(ArrayList<Group> groupes, Set<Integer> sallesBloquees, Random random) {
        this.random         = random;
        this.groupes        = groupes;
        this.nbGroupes      = groupes.size();          // CORRECTION 1
        this.sallesBloquees = sallesBloquees;          // CORRECTION 2
        this.pheromones     = new double[nbGroupes][RoomConfig.NBRE_SALLES]; // CORRECTION 3
        initialiserPheromones();
    }
    // -------------------------------------------------------------------------
    // Initialisation
    // -------------------------------------------------------------------------

    private void initialiserPheromones() {
        for (int g = 0; g < nbGroupes; g++) {
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                // Les salles bloquées reçoivent 0 : aucune fourmi ne les explorera
                pheromones[g][s] = sallesBloquees.contains(s) ? 0.0 : 0.1;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Boucle principale
    // -------------------------------------------------------------------------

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

                if (cout < meilleurCout) {
                    meilleureAffectation = affectation.clone();
                    meilleurCout         = cout;
                }
            }

            mettreAJourPheromones(solutions, couts);
        }

        long   fin     = System.nanoTime();
        tempsMs = (fin - debut) / 1_000_000.0;
    }

    // -------------------------------------------------------------------------
    // Construction d'une solution
    // -------------------------------------------------------------------------

    private int[] construireSolution() {
        int[] affectation = new int[nbGroupes];
        for (int g = 0; g < nbGroupes; g++) affectation[g] = -1;

        int[][] charges = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];

        for (int g = 0; g < nbGroupes; g++) {
            Group groupe = groupes.get(g);

            double[] probs = new double[RoomConfig.NBRE_SALLES];
            double   somme = 0.0;

            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (peutAffecterGroupe(g, s, charges)) {
                    double tau = Math.pow(pheromones[g][s], alpha);
                    double eta = heuristique(groupe, s,charges);
                    probs[s]   = tau * Math.pow(eta, beta);
                    somme     += probs[s];
                }
            }

            if (somme == 0.0) continue;   // aucune salle valide disponible

            // Sélection par roulette avec filet de sécurité contre les arrondis flottants
            double r     = random.nextDouble() * somme;
            double cumul = 0.0;
            int    choix = -1;

            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (probs[s] == 0.0) continue;
                cumul += probs[s];
                choix  = s;
                if (r <= cumul) break;
            }

            if (choix != -1) {
                affectation[g] = choix;
                mettreAJourCharges(g, choix, charges);
            }
        }

        return affectation;
    }

    // -------------------------------------------------------------------------
    // Fonctions auxiliaires
    // -------------------------------------------------------------------------

    /**
     * Une salle est invalide si elle est bloquée par une filière précédente,
     * ou si l'ajout du groupe dépasse sa capacité pour un module actif.
     */
    private boolean peutAffecterGroupe(int g, int s, int[][] charges) {
        if (sallesBloquees.contains(s)) return false;

        Group groupe = groupes.get(g);
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            if (groupe.hasModule(m) && charges[m][s] + groupe.size > RoomConfig.CAPACITES[s]) {
                return false;
            }
        }
        return true;
    }

    private double heuristique(Group groupe, int s, int[][] charges) {
        if (!avecHeuristique) return 1.0;

        // ---------------------------------------------------------------
        // Taux de remplissage actuel de la salle (avant d'y mettre le groupe)
        // On prend le maximum sur tous les modules actifs du groupe
        // car c'est le module le plus chargé qui limite la capacité
        // ---------------------------------------------------------------
        int cap        = RoomConfig.CAPACITES[s];
        int chargeActuelle = 0;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            if (groupe.hasModule(m)) {
                chargeActuelle = Math.max(chargeActuelle, charges[m][s]);
            }
        }

        // Taux de remplissage entre 0.0 et 1.0
        double tauxRemplissage = (double) chargeActuelle / cap;

        // ---------------------------------------------------------------
        // Bonus fort si la salle est déjà ouverte
        // Une salle avec 1 étudiant est infiniment mieux qu'une salle vide
        // car ouvrir une nouvelle salle coûte +1 à l'objectif
        // ---------------------------------------------------------------
        boolean dejaOuverte = chargeActuelle > 0;

        if (dejaOuverte) {
            // Plus la salle est remplie, mieux c'est
            // tauxRemplissage proche de 1.0 → score proche de 100
            return 10.0 + (tauxRemplissage * 90.0);  // entre 10 et 100
        } else {
            // Salle vierge : score très faible
            // On ne l'utilise que si aucune salle ouverte ne peut accueillir ce groupe
            return 0.1;
        }
    }


    private void mettreAJourCharges(int g, int s, int[][] charges) {
        Group groupe = groupes.get(g);
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            if (groupe.hasModule(m)) charges[m][s] += groupe.size;
        }
    }

    // -------------------------------------------------------------------------
    // Mise à jour des phéromones
    // -------------------------------------------------------------------------

    private void mettreAJourPheromones(ArrayList<int[]> solutions, ArrayList<Integer> couts) {
        // Évaporation sur les salles non bloquées uniquement
        for (int g = 0; g < nbGroupes; g++) {
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (!sallesBloquees.contains(s)) {
                    pheromones[g][s] *= (1.0 - rho);
                }
            }
        }

        // Renforcement des meilleures solutions
        int nbMeilleures = Math.min(10, nombreFourmis);
        for (int k = 0; k < nbMeilleures; k++) {
            int   idx  = indiceMeilleureSolution(couts);
            int[] sol  = solutions.get(idx);
            int   cout = couts.get(idx);

            for (int g = 0; g < nbGroupes; g++) {
                int s = sol[g];
                if (s != -1 && !sallesBloquees.contains(s)) {
                    pheromones[g][s] += Q / cout;
                }
            }
            couts.set(idx, Integer.MAX_VALUE);
        }
    }

    private int indiceMeilleureSolution(ArrayList<Integer> couts) {
        int min = Integer.MAX_VALUE;
        int idx = -1;
        for (int i = 0; i < couts.size(); i++) {
            if (couts.get(i) < min) {
                min = couts.get(i);
                idx = i;
            }
        }
        return idx;
    }

    // -------------------------------------------------------------------------
    // Calcul du coût
    // -------------------------------------------------------------------------

    public static int calculerCout(int[] affectation) {
        boolean[] utilisee = new boolean[RoomConfig.NBRE_SALLES];
        int count = 0;
        for (int s : affectation) {
            if (s != -1 && !utilisee[s]) {
                utilisee[s] = true;
                count++;
            }
        }
        return count;
    }

    // -------------------------------------------------------------------------
    // Accesseurs
    // -------------------------------------------------------------------------

    /**
     * Retourne les indices des salles utilisées dans la meilleure affectation.
     * À appeler après executer() pour alimenter le Set global dans ExecutableACO.
     */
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

    public double getTempsMs() { return tempsMs; }

    public int getMeilleurCout() {
        return meilleurCout;
    }
}