// RecuitSimuleConjoint.java
package sa;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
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
public class RecuitSimuleConjoint {

    private final double temperatureInitiale = 500;
    private final double temperatureMinimale = 0.01;
    private final double alpha               = Double.parseDouble(System.getProperty("alphaT", "0.993"));   // sensitivity: -DalphaT
    private final int    iterationsParPalier = 1000;   // multiplié par le nombre de filières

    // Probabilités des voisinages (le reste : déplacement aléatoire). Les deux opérateurs spécifiques
    // peuvent être désactivés (probabilité 0) pour l'étude d'ablation.
    private final double pFermeture = 0.20;
    private final double pSwap;             // 0.30 par défaut (0.40 pour le SA conjoint)
    private final double pEchangeSalle;     // 0.10 par défaut
    private final double pReutilisation;    // 0.20 par défaut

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

    public RecuitSimuleConjoint(List<ArrayList<Group>> filieres, Random random) {
        this(filieres, random, 0.10, 0.20);
    }

    /** pEchangeSalle = 0 : sans échange de salles ; pReutilisation = 0 : sans réutilisation (ablation). */
    public RecuitSimuleConjoint(List<ArrayList<Group>> filieres, Random random,
                                double pEchangeSalle, double pReutilisation) {
        this(filieres, random, 0.30, pEchangeSalle, pReutilisation);
    }

    /**
     * pSwap = 0.40, pEchangeSalle = 0, pReutilisation = 0 : SA conjoint, avec les voisinages du SA
     * séquentiel (fermeture 0.20, échange 0.40, déplacement 0.40) et l'exclusivité des salles.
     */
    public RecuitSimuleConjoint(List<ArrayList<Group>> filieres, Random random, double pSwap,
                                double pEchangeSalle, double pReutilisation) {
        this.filieres       = filieres;
        this.random         = random;
        this.pSwap          = pSwap;
        this.pEchangeSalle  = pEchangeSalle;
        this.pReutilisation = pReutilisation;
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

        double T = temperatureInitiale;
        int iterations = iterationsParPalier * (nbFilieresIterations > 0 ? nbFilieresIterations : K);

        while (T > temperatureMinimale) {
            for (int it = 0; it < iterations; it++) {
                double r = random.nextDouble();
                int coutAvant = cout();
                tailleJournal = 0;

                if (r < pFermeture)                                              voisinFermetureSalle();
                else if (r < pFermeture + pSwap)                                 voisinSwap();
                else if (r < pFermeture + pSwap + pEchangeSalle)                 voisinEchangeSalles();
                else if (r < pFermeture + pSwap + pEchangeSalle + pReutilisation) voisinReutilisation();
                else                                                             voisinDeplacement();

                int delta = cout() - coutAvant;
                if (delta <= 0 || random.nextDouble() < Math.exp(-delta / T)) {
                    if (cout() < meilleurCout) {
                        meilleurCout         = cout();
                        meilleureAffectation = affectation.clone();
                    }
                } else {
                    annuler();
                }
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
