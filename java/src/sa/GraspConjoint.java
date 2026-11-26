// GraspConjoint.java
package sa;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Algorithme glouton et GRASP de Lemos et al. (2019), adaptés au modèle conjoint, pour la comparaison
 * avec les méthodes existantes d'affectation des salles. Comme pour JSA, toutes les filières d'un même
 * créneau sont traitées ensemble, chaque salle ne pouvant accueillir qu'une seule filière.
 *
 * Glouton : à chaque étape, le sous-profil non affecté de plus faible coût est placé. Le coût d'un
 * sous-profil est le nombre de salles que son placement ouvre (0 si une salle ouverte de sa filière peut
 * l'accueillir, 1 sinon) ; à coût égal, le sous-profil qui occupe le plus de places-modules
 * (effectif x nombre de modules) passe en premier. Il est placé dans la salle ouverte de sa filière qu'il
 * remplit le mieux (plus petite marge restante), sinon dans la plus grande salle libre, c'est-à-dire
 * celle qui peut asseoir le plus d'étudiants.
 *
 * GRASP : le sous-profil est tiré au hasard dans une liste restreinte formée des meilleurs candidats
 * (60 % des candidats, réglage retenu par Lemos et al.), puis chaque solution construite est améliorée par
 * une recherche locale : déplacements et échanges (swaps) de sous-profils entre salles d'une même
 * filière, acceptés s'ils ferment une salle ou s'ils augmentent la somme des carrés des taux de
 * remplissage des salles (places-modules occupées / capacité), ce qui concentre les étudiants.
 * La meilleure solution des nbIterations constructions est conservée (1000 itérations, comme
 * dans Lemos et al.).
 */
public class GraspConjoint {

    private final double  tauxListeRestreinte;   // 0 : glouton pur ; 0.6 : GRASP
    private final int     nbIterations;          // 1 : glouton ; 1000 : GRASP
    private final boolean avecRechercheLocale;   // false : glouton ; true : GRASP

    private final List<ArrayList<Group>> filieres;
    private final Random random;

    private int     n;            // nombre total de sous-profils du créneau
    private Group[] groupes;      // sous-profils, filière par filière
    private int[]   filiere;      // filière de chaque sous-profil
    private int[]   poids;        // places-modules : effectif x nombre de modules
    private int[]   ordre;        // sous-profils par poids décroissant, puis effectif décroissant
    private Integer[] sallesParCapacite;   // salles par capacité décroissante
    private int[]   affectation;  // salle de chaque sous-profil (-1 : non affecté)
    private int[][] charges;      // charges[m][s]
    private int[]   nbOccupants;  // nombre de sous-profils par salle
    private int[]   proprietaire; // filière qui occupe la salle (-1 : salle libre)
    private int[]   places;       // places-modules occupées dans chaque salle
    private List<List<Integer>> sallesDeLaFiliere;   // salles ouvertes de chaque filière
    private int     nbSallesOuvertes;

    private int[]  meilleureAffectation;
    private int    meilleurCout = Integer.MAX_VALUE;
    private double tempsMs;

    /** GRASP avec les réglages de Lemos et al. (liste restreinte de 60 %, 1000 itérations). */
    public GraspConjoint(List<ArrayList<Group>> filieres, Random random) {
        this(filieres, random, 0.6, 1000, true);
    }

    /** Glouton : new GraspConjoint(filieres, random, 0, 1, false). */
    public GraspConjoint(List<ArrayList<Group>> filieres, Random random,
                         double tauxListeRestreinte, int nbIterations, boolean avecRechercheLocale) {
        this.filieres            = filieres;
        this.random              = random;
        this.tauxListeRestreinte = tauxListeRestreinte;
        this.nbIterations        = nbIterations;
        this.avecRechercheLocale = avecRechercheLocale;
    }

    public void executer() {
        long debut = System.nanoTime();

        int K = filieres.size();
        n = 0;
        for (ArrayList<Group> f : filieres) n += f.size();
        groupes = new Group[n];
        filiere = new int[n];
        poids   = new int[n];
        int i = 0;
        for (int k = 0; k < K; k++) {
            for (Group g : filieres.get(k)) {
                int nbModules = 0;
                for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) if (g.hasModule(m)) nbModules++;
                groupes[i] = g; filiere[i] = k; poids[i] = g.size * nbModules; i++;
            }
        }
        Integer[] o = new Integer[n];
        for (i = 0; i < n; i++) o[i] = i;
        Arrays.sort(o, (x, y) -> poids[x] != poids[y] ? Integer.compare(poids[y], poids[x])
                : groupes[x].size != groupes[y].size ? Integer.compare(groupes[y].size, groupes[x].size)
                : Integer.compare(x, y));
        ordre = new int[n];
        for (i = 0; i < n; i++) ordre[i] = o[i];
        sallesParCapacite = new Integer[RoomConfig.NBRE_SALLES];
        for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) sallesParCapacite[s] = s;
        Arrays.sort(sallesParCapacite, (x, y) -> RoomConfig.CAPACITES[y] != RoomConfig.CAPACITES[x]
                ? Integer.compare(RoomConfig.CAPACITES[y], RoomConfig.CAPACITES[x]) : Integer.compare(x, y));

        for (int it = 0; it < nbIterations; it++) {
            construire();
            if (avecRechercheLocale) rechercheLocale();
            int nonAffectes = 0;
            for (int x : affectation) if (x < 0) nonAffectes++;
            int cout = nbSallesOuvertes + 1000 * nonAffectes;
            if (cout < meilleurCout) {
                meilleurCout         = cout;
                meilleureAffectation = affectation.clone();
            }
        }

        tempsMs = (System.nanoTime() - debut) / 1_000_000.0;
    }

    // =========================================================================
    // Construction gloutonne (aléatoire pour le GRASP)
    // =========================================================================

    private void construire() {
        affectation  = new int[n];
        Arrays.fill(affectation, -1);
        charges      = new int[RoomConfig.NBRE_MODULES][RoomConfig.NBRE_SALLES];
        nbOccupants  = new int[RoomConfig.NBRE_SALLES];
        proprietaire = new int[RoomConfig.NBRE_SALLES];
        Arrays.fill(proprietaire, -1);
        places       = new int[RoomConfig.NBRE_SALLES];
        nbSallesOuvertes = 0;
        sallesDeLaFiliere = new ArrayList<>();
        for (int k = 0; k < filieres.size(); k++) sallesDeLaFiliere.add(new ArrayList<>());

        boolean[] place     = new boolean[n];
        int[]     salle     = new int[n];             // meilleure salle ouverte du candidat (-1 : aucune)
        boolean[] aRecalculer = new boolean[filieres.size()];
        Arrays.fill(aRecalculer, true);
        int restants = n;

        while (restants > 0) {
            int salleLibre = plusGrandeSalleLibre();
            int nb0 = 0, nb1 = 0;                     // candidats de coût 0 et de coût 1
            for (int i : ordre) {
                if (place[i]) continue;
                if (aRecalculer[filiere[i]]) salle[i] = meilleureSalleOuverte(i);
                if (salle[i] >= 0) nb0++; else if (salleLibre >= 0) nb1++;
            }
            Arrays.fill(aRecalculer, false);
            int nbCandidats = nb0 + nb1;
            if (nbCandidats == 0) break;              // plus de salle libre : le reste n'est pas affecté

            // liste restreinte : les q meilleurs candidats (coût, puis poids décroissant)
            int q = tauxListeRestreinte <= 0 ? 1 : Math.max(1, (int) Math.ceil(tauxListeRestreinte * nbCandidats));
            int j = (q == 1) ? 0 : random.nextInt(q);
            int choisi = -1;
            if (j < nb0) {
                for (int i : ordre) if (!place[i] && salle[i] >= 0 && j-- == 0) { choisi = i; break; }
            } else {
                j -= nb0;
                for (int i : ordre) if (!place[i] && salle[i] < 0 && j-- == 0) { choisi = i; break; }
            }
            int s = (salle[choisi] >= 0) ? salle[choisi] : salleLibre;
            place[choisi] = true;
            restants--;
            placer(choisi, s);
            aRecalculer[filiere[choisi]] = true;
        }
    }

    /** Salle ouverte de la filière du sous-profil i qu'il remplit le mieux (plus petite marge), -1 si aucune. */
    private int meilleureSalleOuverte(int i) {
        Group g = groupes[i];
        int choix = -1, meilleureMarge = Integer.MAX_VALUE;
        for (int s : sallesParCapacite) {
            if (nbOccupants[s] == 0 || proprietaire[s] != filiere[i] || !peutPlacer(i, s)) continue;
            int chargeMax = 0;
            for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
                if (g.hasModule(m)) chargeMax = Math.max(chargeMax, charges[m][s]);
            int marge = RoomConfig.CAPACITES[s] - chargeMax - g.size;
            if (marge < meilleureMarge) { meilleureMarge = marge; choix = s; }
        }
        return choix;
    }

    /** Plus grande salle libre (celle qui peut asseoir le plus d'étudiants), -1 s'il n'y en a plus. */
    private int plusGrandeSalleLibre() {
        for (int s : sallesParCapacite) if (nbOccupants[s] == 0) return s;
        return -1;
    }

    // =========================================================================
    // Recherche locale : déplacements et échanges au sein d'une filière
    // =========================================================================

    private void rechercheLocale() {
        boolean amelioration = true;
        while (amelioration) {
            amelioration = false;

            // déplacements : vider une salle améliore toujours ; sinon, concentration des étudiants
            for (int i : ordreAleatoire(n)) {
                if (affectation[i] < 0) continue;
                int r1 = affectation[i];
                for (int r2 : new ArrayList<>(sallesDeLaFiliere.get(filiere[i]))) {
                    if (r2 == r1 || !peutPlacer(i, r2)) continue;
                    boolean fermeture = nbOccupants[r1] == 1;
                    double gain = carreTaux(r1, places[r1] - poids[i]) + carreTaux(r2, places[r2] + poids[i])
                                - carreTaux(r1, places[r1]) - carreTaux(r2, places[r2]);
                    if (fermeture || gain > 1e-12) {
                        retirer(i); placer(i, r2);
                        amelioration = true;
                        break;
                    }
                }
            }

            // échanges de deux sous-profils d'une même filière placés dans des salles différentes
            for (int i : ordreAleatoire(n)) {
                if (affectation[i] < 0) continue;
                for (int j = 0; j < n; j++) {
                    if (j == i || filiere[j] != filiere[i] || affectation[j] < 0
                            || affectation[j] == affectation[i] || poids[j] == poids[i]) continue;
                    int si = affectation[i], sj = affectation[j];
                    Group gi = groupes[i], gj = groupes[j];
                    boolean possible = true;
                    for (int m = 0; m < RoomConfig.NBRE_MODULES && possible; m++) {
                        int ci = charges[m][si] - (gi.hasModule(m) ? gi.size : 0) + (gj.hasModule(m) ? gj.size : 0);
                        int cj = charges[m][sj] - (gj.hasModule(m) ? gj.size : 0) + (gi.hasModule(m) ? gi.size : 0);
                        if (ci > RoomConfig.CAPACITES[si] || cj > RoomConfig.CAPACITES[sj]) possible = false;
                    }
                    if (!possible) continue;
                    double gain = carreTaux(si, places[si] - poids[i] + poids[j]) + carreTaux(sj, places[sj] - poids[j] + poids[i])
                                - carreTaux(si, places[si]) - carreTaux(sj, places[sj]);
                    if (gain > 1e-12) {
                        retirer(i); retirer(j); placer(i, sj); placer(j, si);
                        amelioration = true;
                        break;
                    }
                }
            }
        }
    }

    /** Carré du taux de remplissage de la salle s (places-modules / capacité). */
    private double carreTaux(int s, int nbPlaces) {
        double taux = (double) nbPlaces / RoomConfig.CAPACITES[s];
        return taux * taux;
    }

    // =========================================================================
    // Mises à jour
    // =========================================================================

    /** Le sous-profil i peut-il aller dans la salle s (capacité par module et exclusivité) ? */
    private boolean peutPlacer(int i, int s) {
        if (proprietaire[s] != -1 && proprietaire[s] != filiere[i]) return false;
        Group g = groupes[i];
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++)
            if (g.hasModule(m) && charges[m][s] + g.size > RoomConfig.CAPACITES[s]) return false;
        return true;
    }

    private void placer(int i, int s) {
        Group g = groupes[i];
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) if (g.hasModule(m)) charges[m][s] += g.size;
        if (nbOccupants[s]++ == 0) {
            proprietaire[s] = filiere[i];
            nbSallesOuvertes++;
            sallesDeLaFiliere.get(filiere[i]).add(s);
        }
        places[s] += poids[i];
        affectation[i] = s;
    }

    private void retirer(int i) {
        int s = affectation[i];
        Group g = groupes[i];
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) if (g.hasModule(m)) charges[m][s] -= g.size;
        if (--nbOccupants[s] == 0) {
            sallesDeLaFiliere.get(proprietaire[s]).remove(Integer.valueOf(s));
            proprietaire[s] = -1;
            nbSallesOuvertes--;
        }
        places[s] -= poids[i];
        affectation[i] = -1;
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
