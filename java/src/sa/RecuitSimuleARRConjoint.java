// RecuitSimuleARRConjoint.java
package sa;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * ARR-JSA : hybride de JSA et d'ARR-SA.
 *  - De JSA : la recherche conjointe (toutes les filières du créneau dans une seule recherche, une
 *    salle par filière), la solution initiale, le coût, le refroidissement et les cinq voisinages
 *    (fermeture, échange, échange de salles, augmentation minimale de places, déplacement).
 *  - D'ARR-SA : (TBI) la probabilité de la fermeture de salle augmente quand la température baisse,
 *    P_C = q(T) = qmin + (qmax - qmin)(1 - T/T0) ; (ANS) les quatre autres voisinages se partagent
 *    1 - q(T) selon des poids adaptatifs w_k (initialisés à 1), mis à jour après chaque usage par
 *    w_k <- max(wmin, (1 - lr) w_k + lr r_k), avec r_k = 3 (nouvelle meilleure solution),
 *    2 (solution courante améliorée), 1 (accepté sans amélioration), 0 (refusé ou solution inchangée).
 *  - tbi = false : P_C = 0.20 comme JSA ; ans = false : les quatre autres voisinages gardent les
 *    proportions de JSA (0.30, 0.10, 0.20, 0.20). Avec tbi = ans = false, on retrouve JSA.
 * Paramètres (propriétés système) : -Dlr=0.1 -Dqmin=0.20 -Dqmax=0.50 -Dwmin=0.01 -DidentReward=0
 *
 * Recuit simulé conjoint (JSA) : toutes les filières d'un même créneau sont affectées
 * simultanément, chaque salle ne pouvant accueillir qu'une seule filière (modèle conjoint).
 *
 * Coût : nombre de salles ouvertes, plus une forte pénalité par sous-profil que la solution initiale
 * n'a pas pu placer (cela n'arrive que dans des instances très serrées). Tous les voisinages
 * conservent la faisabilité (capacité par module et exclusivité des salles).
 * Les charges par module et par salle sont mises à jour de façon incrémentale.
 *
 * Voisinages :
 *   - fermeture de salle  (20 %) : vider la salle la moins occupée d'une filière qui en a au moins deux ;
 *   - échange (swap)      (30 %) : deux sous-profils d'une même filière placés dans deux salles différentes ;
 *   - échange de salles   (10 %) : échanger le contenu de deux salles de filières différentes
 *                                  (ou transférer le contenu d'une salle vers une salle vide) ;
 *   - réutilisation       (20 %) : placer un sous-profil dans la salle ouverte de sa filière où il
 *                                  augmente le moins le nombre de places nécessaires (charge de pointe) ;
 *   - déplacement         (20 %) : déplacement aléatoire classique.
 */
public class RecuitSimuleARRConjoint {

    private final double temperatureInitiale = 500;
    private final double temperatureMinimale = 0.01;
    private final double alpha               = Double.parseDouble(System.getProperty("alphaT", "0.993"));   // sensitivity: -DalphaT
    private final int    iterationsParPalier = 1000;   // multiplié par le nombre de filières

    // Probabilités de JSA : fermeture 0.20 ; échange, échange de salles, augmentation minimale de places,
    // déplacement 0.30, 0.10, 0.20, 0.20.
    private static final double   P_FERMETURE = 0.20;
    private static final double[] P_JSA       = {0.0, 0.30, 0.10, 0.20, 0.20};

    // Mécanismes d'ARR-SA
    private final boolean tbi;    // Temperature-Based Intensification de la fermeture
    private final boolean ans;    // Adaptive Neighborhood Selection des quatre autres voisinages
    public static double LR           = Double.parseDouble(System.getProperty("lr", "0.1"));
    public static double QMIN         = Double.parseDouble(System.getProperty("qmin", "0.20"));
    public static double QMAX         = Double.parseDouble(System.getProperty("qmax", "0.50"));
    public static double WMIN         = Double.parseDouble(System.getProperty("wmin", "0.01"));
    public static int    IDENT_REWARD = Integer.getInteger("identReward", 0);
    // Ablation: -Dexchange=false removes the room exchange, -Dmove=false the minimum-seat-increase move
    // (with ANS, the operator is no longer selected; without ANS, its share goes to the displacement).
    public static boolean AVEC_ECHANGE      = Boolean.parseBoolean(System.getProperty("exchange", "true"));
    public static boolean AVEC_REUTILISATION = Boolean.parseBoolean(System.getProperty("move", "true"));

    /** Statistiques de la dernière exécution : usages et poids finaux des opérateurs C, S, E, R, D. */
    public final long[]   nbUtilisations = new long[5];
    public final double[] poids          = {1.0, 1.0, 1.0, 1.0, 1.0};

    private final List<ArrayList<Group>> filieres;
    private int nbFilieresIterations = 0;   // > 0 : nombre de filières utilisé pour le nombre d'itérations

    /** Ablation sans exclusivité : les filières sont fusionnées en une seule, mais le nombre d'itérations
     *  reste 1000 x (nombre de filières d'origine). */
    public void setNombreFilieresPourIterations(int k) { this.nbFilieresIterations = k; }
    private final Random random;

    private int     n;            // nombre total de sous-profils du créneau
    private Group[] groupes;      // sous-profils, filière par filière
    private int[]   filiere;      // filière de chaque sous-profil
    private int[]   affectation;  // salle de chaque sous-profil (-1 : non affecté)
    private int[][] charges;      // charges[m][s]
    private int[]   nbOccupants;  // nombre de sous-profils par salle
    private int[]   proprietaire; // filière qui occupe la salle (-1 : salle vide)
    private int     nbSallesOuvertes;
    private int     nbNonAffectes;     // sous-profils que la solution initiale n'a pas pu placer
    private static final int PENALITE = 1000;

    // journal des déplacements du voisin courant (pour l'annuler s'il est refusé)
    private int[] journalGroupe, journalSalle;
    private int   tailleJournal;

    private int[]  meilleureAffectation;
    private int    meilleurCout = Integer.MAX_VALUE;
    private double tempsMs;

    public RecuitSimuleARRConjoint(List<ArrayList<Group>> filieres, Random random) {
        this(filieres, random, true, true);
    }

    /** tbi = false : sans intensification de la fermeture ; ans = false : sans sélection adaptative. */
    public RecuitSimuleARRConjoint(List<ArrayList<Group>> filieres, Random random, boolean tbi, boolean ans) {
        this.filieres = filieres;
        this.random   = random;
        this.tbi      = tbi;
        this.ans      = ans;
    }

    public void executer() {
        long debut = System.nanoTime();

        int K = filieres.size();
        n = 0;
        for (ArrayList<Group> f : filieres) n += f.size();
        groupes = new Group[n];
        filiere = new int[n];
        int i = 0;
        for (int k = 0; k < K; k++) {
            for (Group g : filieres.get(k)) { groupes[i] = g; filiere[i] = k; i++; }
        }
        journalGroupe = new int[2 * n + 8];
        journalSalle  = new int[2 * n + 8];
        affectation   = new int[n];
        Arrays.fill(affectation, -1);
        charges       = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        nbOccupants   = new int[RoomConfig.NBRE_SALLES];
        proprietaire  = new int[RoomConfig.NBRE_SALLES];
        Arrays.fill(proprietaire, -1);
        nbSallesOuvertes = 0;

        genererSolutionInitiale();
        nbNonAffectes = 0;
        for (int x : affectation) if (x < 0) nbNonAffectes++;
        meilleureAffectation = affectation.clone();
        meilleurCout         = cout();

        // opérateurs actifs (ablation) et proportions fixes (sans ANS)
        boolean[] actif = {true, true, AVEC_ECHANGE, AVEC_REUTILISATION, true};
        double[] base = P_JSA.clone();
        if (!AVEC_ECHANGE)       { base[4] += base[2]; base[2] = 0.0; }
        if (!AVEC_REUTILISATION) { base[4] += base[3]; base[3] = 0.0; }

        double T = temperatureInitiale;
        int iterations = iterationsParPalier * (nbFilieresIterations > 0 ? nbFilieresIterations : K);

        while (T > temperatureMinimale) {
            // TBI : probabilité de la fermeture
            double q = tbi ? QMIN + (QMAX - QMIN) * (1.0 - T / temperatureInitiale) : P_FERMETURE;
            for (int it = 0; it < iterations; it++) {
                // ANS : les quatre autres voisinages se partagent 1 - q selon leurs poids
                double somme = 0.0;
                for (int k = 1; k < 5; k++) somme += ans ? (actif[k] ? poids[k] : 0.0) : base[k];
                double r = random.nextDouble();
                int k = 0;
                double cumul = q;
                if (r >= cumul) {
                    k = 4;                                      // déplacement (le reste)
                    for (int j = 1; j < 4; j++) {
                        cumul += (1.0 - q) * (ans ? (actif[j] ? poids[j] : 0.0) : base[j]) / somme;
                        if (r < cumul) { k = j; break; }
                    }
                }
                nbUtilisations[k]++;

                int coutAvant = cout();
                tailleJournal = 0;
                switch (k) {
                    case 0  -> voisinFermetureSalle();
                    case 1  -> voisinSwap();
                    case 2  -> voisinEchangeSalles();
                    case 3  -> voisinReutilisation();
                    default -> voisinDeplacement();
                }
                boolean identique = true;
                for (int x = 0; x < tailleJournal && identique; x++)
                    if (affectation[journalGroupe[x]] != journalSalle[x]) identique = false;

                int delta = cout() - coutAvant;
                int recompense;
                if (delta <= 0 || random.nextDouble() < Math.exp(-delta / T)) {
                    if (cout() < meilleurCout) {
                        meilleurCout         = cout();
                        meilleureAffectation = affectation.clone();
                        recompense = 3;                                   // nouvelle meilleure solution
                    } else if (delta < 0) {
                        recompense = 2;                                   // solution courante améliorée
                    } else {
                        recompense = identique ? IDENT_REWARD : 1;        // accepté sans amélioration
                    }
                } else {
                    annuler();
                    recompense = 0;                                       // refusé
                }
                poids[k] = Math.max(WMIN, (1.0 - LR) * poids[k] + LR * recompense);
            }
            T *= alpha;
        }

        tempsMs = (System.nanoTime() - debut) / 1_000_000.0;
    }

    // =========================================================================
    // Solution initiale : premier ajustement, ordre aléatoire des salles
    // =========================================================================

    private void genererSolutionInitiale() {
        for (int i = 0; i < n; i++) {
            Integer[] ordre = ordreAleatoire(RoomConfig.NBRE_SALLES);
            int choix = -1;
            for (int s : ordre) if (proprietaire[s] == filiere[i] && peutPlacer(i, s)) { choix = s; break; }
            if (choix < 0) for (int s : ordre) if (proprietaire[s] == -1 && peutPlacer(i, s)) { choix = s; break; }
            if (choix >= 0) placer(i, choix);
        }
    }

    // =========================================================================
    // Voisinages
    // =========================================================================

    /** Vide la salle la moins occupée d'une filière tirée au hasard parmi celles qui ont au moins deux salles. */
    private void voisinFermetureSalle() {
        int K = filieres.size();
        int[] nbSalles = new int[K];
        for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) if (nbOccupants[s] > 0) nbSalles[proprietaire[s]]++;
        int k = -1, c = 0;
        for (int q = 0; q < K; q++) if (nbSalles[q] >= 2 && random.nextInt(++c) == 0) k = q;
        if (k < 0) return;

        int cible = -1, min = Integer.MAX_VALUE, egalites = 0;
        for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
            if (nbOccupants[s] > 0 && proprietaire[s] == k) {
                if (nbOccupants[s] < min) { min = nbOccupants[s]; cible = s; egalites = 1; }
                else if (nbOccupants[s] == min && random.nextInt(++egalites) == 0) cible = s;
            }
        }
        if (cible < 0) return;

        List<Integer> aDeplacer = new ArrayList<>();
        for (int i = 0; i < n; i++) if (affectation[i] == cible) aDeplacer.add(i);
        Collections.shuffle(aDeplacer, random);

        for (int i : aDeplacer) {
            Group g = groupes[i];
            int meilleureSalle = -1; double meilleurScore = -1.0;
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                if (s == cible || !peutPlacer(i, s)) continue;
                int chargeMax = 0;
                for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
                    if (g.hasModule(m)) chargeMax = Math.max(chargeMax, charges[m][s]);
                // même score que la fermeture du recuit séquentiel : salles déjà ouvertes et bien remplies
                double score = nbOccupants[s] > 0 ? 10.0 + 90.0 * chargeMax / RoomConfig.CAPACITES[s] : 0.1;
                if (score > meilleurScore) { meilleurScore = score; meilleureSalle = s; }
            }
            if (meilleureSalle >= 0) deplacer(i, meilleureSalle);
        }
    }

    /** Échange deux sous-profils d'une même filière placés dans des salles différentes. */
    private void voisinSwap() {
        int i = random.nextInt(n), j = -1;
        if (affectation[i] < 0) return;
        for (int t = 0; t < 20; t++) {
            int x = random.nextInt(n);
            if (x != i && filiere[x] == filiere[i] && affectation[x] != affectation[i] && affectation[x] >= 0) { j = x; break; }
        }
        if (j < 0) return;
        int si = affectation[i], sj = affectation[j];
        Group gi = groupes[i], gj = groupes[j];
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            int ci = charges[m][si] - (gi.hasModule(m) ? gi.size : 0) + (gj.hasModule(m) ? gj.size : 0);
            int cj = charges[m][sj] - (gj.hasModule(m) ? gj.size : 0) + (gi.hasModule(m) ? gi.size : 0);
            if (ci > RoomConfig.CAPACITES[si] || cj > RoomConfig.CAPACITES[sj]) return;
        }
        noter(i, si); noter(j, sj);
        retirer(i); retirer(j); placer(i, sj); placer(j, si);
    }

    /**
     * Échange de salles entre filières : le contenu de la salle r1 passe dans r2 et celui de r2 dans r1,
     * si les charges de chaque module tiennent dans l'autre salle (r2 peut être vide).
     */
    private void voisinEchangeSalles() {
        int r1 = random.nextInt(RoomConfig.NBRE_SALLES);
        if (nbOccupants[r1] == 0) return;
        int r2 = random.nextInt(RoomConfig.NBRE_SALLES);
        if (r2 == r1 || proprietaire[r2] == proprietaire[r1]) return;
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            if (charges[m][r1] > RoomConfig.CAPACITES[r2] || charges[m][r2] > RoomConfig.CAPACITES[r1]) return;
        }
        List<Integer> contenu1 = new ArrayList<>(), contenu2 = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (affectation[i] == r1) contenu1.add(i);
            else if (affectation[i] == r2) contenu2.add(i);
        }
        for (int i : contenu1) { noter(i, r1); retirer(i); }
        for (int i : contenu2) { noter(i, r2); retirer(i); }
        for (int i : contenu1) placer(i, r2);
        for (int i : contenu2) placer(i, r1);
    }

    /**
     * Réutilisation des places : le sous-profil est placé dans la salle ouverte de sa filière où
     * l'augmentation de la charge de pointe (max des charges sur les modules) est la plus faible ;
     * une augmentation nulle signifie qu'il n'occupe que des places déjà nécessaires pour un autre module.
     * Égalités : salle dont la charge de pointe est la plus proche de la capacité.
     */
    private void voisinReutilisation() {
        int i = random.nextInt(n);
        Group g = groupes[i];
        int meilleureSalle = -1, meilleureAugmentation = Integer.MAX_VALUE, egalites = 0;
        double meilleurTaux = -1;
        for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
            if (nbOccupants[s] == 0 || !peutPlacer(i, s)) continue;
            int pointe = 0;
            for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) pointe = Math.max(pointe, charges[m][s]);
            int nouvellePointe = pointe;
            for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
                if (g.hasModule(m)) nouvellePointe = Math.max(nouvellePointe, charges[m][s] + g.size);
            int augmentation = nouvellePointe - pointe;
            double taux = (double) pointe / RoomConfig.CAPACITES[s];
            if (augmentation < meilleureAugmentation || (augmentation == meilleureAugmentation && taux > meilleurTaux + 1e-12)) {
                meilleureAugmentation = augmentation; meilleurTaux = taux; meilleureSalle = s; egalites = 1;
            } else if (augmentation == meilleureAugmentation && Math.abs(taux - meilleurTaux) <= 1e-12
                       && random.nextInt(++egalites) == 0) {
                meilleureSalle = s;
            }
        }
        if (meilleureSalle >= 0) deplacer(i, meilleureSalle);
    }

    /** Déplacement aléatoire d'un sous-profil vers une salle valide (salle de sa filière ou salle vide). */
    private void voisinDeplacement() {
        int i = random.nextInt(n);
        int c = 0, choix = -1;
        for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
            if (peutPlacer(i, s)) { c++; if (random.nextInt(c) == 0) choix = s; }
        }
        if (choix >= 0) deplacer(i, choix);
    }

    // =========================================================================
    // Mises à jour incrémentales
    // =========================================================================

    /** Le sous-profil i peut-il aller dans la salle s (capacité par module et exclusivité) ? */
    private boolean peutPlacer(int i, int s) {
        if (s == affectation[i] || (proprietaire[s] != -1 && proprietaire[s] != filiere[i])) return false;
        Group g = groupes[i];
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
            if (g.hasModule(m) && charges[m][s] + g.size > RoomConfig.CAPACITES[s]) return false;
        return true;
    }

    /** Coût : nombre de salles ouvertes + pénalité par sous-profil non affecté. */
    private int cout() {
        return nbSallesOuvertes + PENALITE * nbNonAffectes;
    }

    private void placer(int i, int s) {
        if (s < 0) { affectation[i] = -1; nbNonAffectes++; return; }   // retour à l'état non affecté (annulation)
        Group g = groupes[i];
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) if (g.hasModule(m)) charges[m][s] += g.size;
        if (nbOccupants[s]++ == 0) { proprietaire[s] = filiere[i]; nbSallesOuvertes++; }
        affectation[i] = s;
    }

    private void retirer(int i) {
        int s = affectation[i];
        if (s < 0) { nbNonAffectes--; return; }                        // sous-profil non affecté qu'on va placer
        Group g = groupes[i];
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) if (g.hasModule(m)) charges[m][s] -= g.size;
        if (--nbOccupants[s] == 0) { proprietaire[s] = -1; nbSallesOuvertes--; }
        affectation[i] = -1;
    }

    private void noter(int i, int salleAvant) {
        journalGroupe[tailleJournal] = i;
        journalSalle[tailleJournal]  = salleAvant;
        tailleJournal++;
    }

    private void deplacer(int i, int s) {
        noter(i, affectation[i]);
        retirer(i);
        placer(i, s);
    }

    private void annuler() {
        for (int q = tailleJournal - 1; q >= 0; q--) {
            int i = journalGroupe[q];
            retirer(i);
            placer(i, journalSalle[q]);
        }
        tailleJournal = 0;
    }

    private Integer[] ordreAleatoire(int taille) {
        Integer[] ordre = new Integer[taille];
        for (int i = 0; i < taille; i++) ordre[i] = i;
        Collections.shuffle(Arrays.asList(ordre), random);
        return ordre;
    }

    // =========================================================================
    // Résultats
    // =========================================================================

    /** Affectation de la meilleure solution, filière par filière (même ordre que la liste des filières). */
    public List<int[]> getMeilleureAffectationParFiliere() {
        if (meilleureAffectation == null) {
            throw new IllegalStateException("Aucune solution — appelez executer() avant d'accéder au résultat.");
        }
        List<int[]> resultat = new ArrayList<>();
        int i = 0;
        for (ArrayList<Group> f : filieres) {
            int[] a = new int[f.size()];
            for (int j = 0; j < a.length; j++) a[j] = meilleureAffectation[i++];
            resultat.add(a);
        }
        return resultat;
    }

    /** Coût de la meilleure solution (nombre de salles si tous les sous-profils sont placés). */
    public int getMeilleurCout() { return meilleurCout; }

    public double getTempsMs() { return tempsMs; }
}
