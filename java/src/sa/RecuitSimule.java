// RecuitSimule.java
package sa;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public class RecuitSimule {

    private final ArrayList<Group> groups;
    private final Set<Integer>     sallesBloquees;
    private final Random           random;
    private double                 tempsMs;

    private final double temperatureInitiale = 500;
    private final double temperatureMinimale = 0.01;
    private final double alpha               = 0.993;
    private final int    iterationsParPalier = 1000;

    private int[] meilleureAffectation;
    private int   meilleurCout = Integer.MAX_VALUE;

    /** Étude d'ablation (-Dclosure=false) : sans fermeture de salle, ses 20 % vont à l'échange (swap). */
    public static boolean avecFermeture = true;

    public RecuitSimule(ArrayList<Group> groups, Set<Integer> sallesBloquees) {
        this(groups, sallesBloquees, new Random());
    }

    public RecuitSimule(ArrayList<Group> groups, Set<Integer> sallesBloquees, Random random) {
        this.groups         = groups;
        this.sallesBloquees = sallesBloquees;
        this.random         = random;
    }

    public void executer() {
        long debut = System.nanoTime();

        int[] courant     = genererSolutionInitiale();
        int   coutCourant = calculerCoutAvecPenalite(courant, groups);

        meilleureAffectation = courant.clone();
        meilleurCout         = coutCourant;

        double T = temperatureInitiale;

        while (T > temperatureMinimale) {
            for (int i = 0; i < iterationsParPalier; i++) {

         
                int[] voisin;
                double r = random.nextDouble();

                if (avecFermeture && r < 0.20) {
                    // 20% : fermeture de salle — stratégie la plus ambitieuse
                    voisin = genererVoisinFermetureSalle(courant);
                //} else if (T > 50 && r < 0.60) {
                } else if (r < 0.60) {
                    // 40% en haute T : échange entre groupes
                    voisin = genererVoisinSwap(courant);
                } else  {
                    // 40% en haute T : déplacement aléatoire classique
                    voisin = genererVoisinDeplacement(courant);
                } 


                int coutVoisin = calculerCoutAvecPenalite(voisin, groups);
                int delta      = coutVoisin - coutCourant;

                if (delta < 0 || random.nextDouble() < Math.exp(-delta / T)) {
                    courant     = voisin;
                    coutCourant = coutVoisin;

                    if (coutCourant < meilleurCout) {
                        meilleureAffectation = courant.clone();
                        meilleurCout         = coutCourant;
                    }
                }
            }
            T *= alpha;
        }

        long   fin     = System.nanoTime();
        tempsMs = (fin - debut) / 1_000_000.0;
    }

    private int[] genererVoisinDeplacement(int[] courant) {
        int[] voisin = courant.clone();
        int   g      = random.nextInt(groups.size());
        Group group  = groups.get(g);

        int[][] chargesSansG = calculerChargesSans(courant, g);

        ArrayList<Integer> sallesValides = new ArrayList<>();
        for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
            if (s != courant[g] && peutAffecterGroupe(group, s, chargesSansG)) {
                sallesValides.add(s);
            }
        }

        if (!sallesValides.isEmpty()) {
            voisin[g] = sallesValides.get(random.nextInt(sallesValides.size()));
        }
        return voisin;
    }

    private int[] genererVoisinSwap(int[] courant) {
        int[] voisin = courant.clone();
        if (groups.size() < 2) return voisin;

        // Choisir deux groupes aléatoires dans des salles différentes
        int g1 = random.nextInt(groups.size());
        int g2;
        int tentatives = 0;
        do {
            g2 = random.nextInt(groups.size());
            tentatives++;
        } while ((g2 == g1 || courant[g1] == courant[g2]) && tentatives < 20);

        if (g2 == g1 || courant[g1] == courant[g2]) return voisin;

        int salleG1 = courant[g1];
        int salleG2 = courant[g2];

        // Charges sans g1 ET sans g2
        int[][] chargesSansLes2 = calculerChargesSans2(courant, g1, g2);

        Group group1 = groups.get(g1);
        Group group2 = groups.get(g2);

        // Vérifier que g1 peut aller dans salleG2 et g2 dans salleG1
        boolean g1DansG2 = peutAffecterGroupe(group1, salleG2, chargesSansLes2);
        boolean g2DansG1 = peutAffecterGroupe(group2, salleG1, chargesSansLes2);

        if (g1DansG2 && g2DansG1) {
            voisin[g1] = salleG2;
            voisin[g2] = salleG1;
        }
        return voisin;
    }

    /**
     * Tente de vider complètement la salle la moins occupée.
     *
     * C'est la stratégie la plus directement alignée avec l'objectif
     * "minimiser le nombre de salles" :
     *   1. Identifier la salle avec le moins de groupes
     *   2. Pour chaque groupe dans cette salle, trouver une salle de remplacement
     *   3. Si TOUS les groupes peuvent être replacés → appliquer la fermeture
     *   4. Sinon → retourner le voisin non modifié (le recuit peut l'accepter quand même)
     *
     * Quand T est élevée, même un échec partiel peut être accepté.
     * Quand T est basse, seule une vraie fermeture sera acceptée.
     */
    private int[] genererVoisinFermetureSalle(int[] courant) {
        int[] voisin = courant.clone();

        // Trouver la salle la moins occupée (en nombre de groupes)
        int[] nbGroupesParSalle = new int[RoomConfig.NBRE_SALLES];
        for (int s : courant) if (s != -1) nbGroupesParSalle[s]++;

        int salleCible    = -1;
        int minOccupation = Integer.MAX_VALUE;

        for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
            if (nbGroupesParSalle[s] > 0
                    && nbGroupesParSalle[s] < minOccupation
                    && !sallesBloquees.contains(s)) {
                minOccupation = nbGroupesParSalle[s];
                salleCible    = s;
            }
        }

        if (salleCible == -1) return voisin;

        // Collecter les groupes à déplacer
        ArrayList<Integer> groupesADeplacer = new ArrayList<>();
        for (int g = 0; g < groups.size(); g++) {
            if (courant[g] == salleCible) groupesADeplacer.add(g);
        }

        // Tenter de replacer chaque groupe — dans un ordre aléatoire
        Collections.shuffle(groupesADeplacer, random);

        for (int g : groupesADeplacer) {
            Group   group        = groups.get(g);
            int[][] chargesSansG = calculerChargesSansSolution(voisin, g);

            // Chercher la meilleure salle de remplacement
            // Priorité : salles déjà ouvertes, puis la plus remplie
            int    meilleureSalle     = -1;
            double meilleurScore      = -1.0;

            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (s == salleCible) continue;
                if (!peutAffecterGroupe(group, s, chargesSansG)) continue;

                // Score : favoriser les salles déjà ouvertes et bien remplies
                boolean dejaOuverte = nbGroupesParSalle[s] > 0;
                int chargeMax = 0;
                for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
                    if (group.hasModule(m)) {
                        chargeMax = Math.max(chargeMax, chargesSansG[m][s]);
                    }
                }
                double taux  = (double) chargeMax / RoomConfig.CAPACITES[s];
                double score = dejaOuverte ? (10.0 + taux * 90.0) : 0.1;

                if (score > meilleurScore) {
                    meilleurScore  = score;
                    meilleureSalle = s;
                }
            }

            if (meilleureSalle != -1) {
                voisin[g] = meilleureSalle;
                // Mettre à jour le compte pour les décisions suivantes
                nbGroupesParSalle[salleCible]--;
                nbGroupesParSalle[meilleureSalle]++;
            }
        }

        return voisin;
    }

    private int[] genererSolutionInitiale() {
        int[]   assign  = new int[groups.size()];
        Arrays.fill(assign, -1);
        int[][] charges = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];

        Integer[] ordreSalles = ordreAleatoire(RoomConfig.NBRE_SALLES);

        for (int g = 0; g < groups.size(); g++) {
            Group group = groups.get(g);
            for (int s : ordreSalles) {
                if (peutAffecterGroupe(group, s, charges)) {
                    assign[g] = s;
                    mettreAJourCharges(group, s, charges);
                    break;
                }
            }
        }
        return assign;
    }

    // =========================================================================
    // Coût
    // =========================================================================

    public static int calculerCoutAvecPenalite(int[] assignGroup,
                                                ArrayList<Group> groups) {
        return compterSallesUtilisees(assignGroup)
             + calculerPenalite(assignGroup, groups);
    }

    public static int compterSallesUtilisees(int[] assignGroup) {
        boolean[] utilisee = new boolean[RoomConfig.NBRE_SALLES];
        int count = 0;
        for (int s : assignGroup) {
            if (s != -1 && !utilisee[s]) { utilisee[s] = true; count++; }
        }
        return count;
    }

    public static int calculerPenalite(int[] assignGroup,
                                        ArrayList<Group> groups) {
        int[][] charges = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        for (int g = 0; g < groups.size(); g++) {
            Group group = groups.get(g);
            int   salle = assignGroup[g];
            if (salle == -1) continue;
            for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
                if (group.hasModule(m)) charges[m][salle] += group.size;
            }
        }
        int penalite = 0;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (charges[m][s] > RoomConfig.CAPACITES[s]) {
                    penalite += (charges[m][s] - RoomConfig.CAPACITES[s]) * 3000;
                }
            }
        }
        return penalite;
    }

    // =========================================================================
    // Méthodes auxiliaires
    // =========================================================================

    private boolean peutAffecterGroupe(Group group, int s, int[][] charges) {
        if (sallesBloquees.contains(s)) return false;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            if (group.hasModule(m)
                    && charges[m][s] + group.size > RoomConfig.CAPACITES[s]) {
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
    /** Charges sans la contribution du groupe excludeG. */
    private int[][] calculerChargesSans(int[] assign, int excludeG) {
        int[][] charges = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        for (int g = 0; g < groups.size(); g++) {
            if (g == excludeG || assign[g] == -1) continue;
            mettreAJourCharges(groups.get(g), assign[g], charges);
        }
        return charges;
    }

    /**
     * Charges sans les contributions de g1 ET g2 — pour le swap.
     * Nécessaire pour vérifier que l'échange est valide des deux côtés.
     */
    private int[][] calculerChargesSans2(int[] assign, int exG1, int exG2) {
        int[][] charges = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        for (int g = 0; g < groups.size(); g++) {
            if (g == exG1 || g == exG2 || assign[g] == -1) continue;
            mettreAJourCharges(groups.get(g), assign[g], charges);
        }
        return charges;
    }

    /**
     * Charges d'une solution voisin en cours de construction (fermeture de salle).
     * Différent de calculerChargesSans() car la solution voisin est partiellement modifiée.
     */
    private int[][] calculerChargesSansSolution(int[] voisin, int excludeG) {
        int[][] charges = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        for (int g = 0; g < groups.size(); g++) {
            if (g == excludeG || voisin[g] == -1) continue;
            mettreAJourCharges(groups.get(g), voisin[g], charges);
        }
        return charges;
    }

    private Integer[] ordreAleatoire(int n) {
        Integer[] ordre = new Integer[n];
        for (int i = 0; i < n; i++) ordre[i] = i;
        Collections.shuffle(Arrays.asList(ordre), random);
        return ordre;
    }

    public Set<Integer> getSallesUtilisees() {
        Set<Integer> utilisees = new HashSet<>();
        if (meilleureAffectation != null) {
            for (int s : meilleureAffectation) {
                if (s != -1) utilisees.add(s);
            }
        }
        return utilisees;
    }

    public int[] getMeilleureAffectation() {
        if (meilleureAffectation == null) {
            throw new IllegalStateException(
                "Aucune solution — appelez executer() avant d'accéder au résultat.");
        }
        return meilleureAffectation.clone();
    }

    public int getMeilleurCout() { return meilleurCout; }

    public double getTempsMs() { return tempsMs; }
}