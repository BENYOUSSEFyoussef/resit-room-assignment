package gahc;

import java.io.*;
import java.util.*;

/**
 * Point d'entrée principal — GA + Hill Climbing multi-filières.
 *
 * Traite les filières séquentiellement. Chaque filière reçoit son propre algorithme
 * indépendant. Les salles utilisées par les filières précédentes sont transmises
 * comme sallesBloquees — convention uniforme avec ACO, GA et RecuitSimulé.
 */
public class ExecutableMultiFiliereGALS {

    private static final String[] FICHIERS_FILIERES = {
//    		"data/LG_SM03.txt",
//    		"data/LB_SM03.txt",
//    		"data/LPC_P_SM05.txt",
////    		"data/LPC_c_SM03.txt",
//    		"data/LPC_C_SM01.txt",
//    		"data/LMI_I_SM01.txt"
    		
//    		"data/LG_SM01.txt",
//    		"data/LMI_I_SM05.txt",
//    		"data/LIA_SM01.txt",
////    		"data/LPC_c_SM03.txt",
//    		"data/LPC_P_SM03.txt",
//    		"data/LMI_M_SM05.txt"
    		   		
//    		"data/LB_SM01.txt",
//    		"data/LPC_C_SM05.txt",
//    		"data/LIA_SM05.txt",
////    		"data/LPC_c_SM03.txt",
//    		"data/LMI_I_SM03.txt",
//    		"data/LMI_M_SM03.txt"
    		
    		"data/LMI_M_SM01.txt",
    		"data/LPC_P_SM01.txt",
    		"data/LIA_SM03.txt",
    		"data/LPC_c_SM03.txt",
    		"data/LB_SM05.txt",
    		"data/LG_SM05.txt"
    		
    		
    };

    // Noms courts pour les rapports (même ordre que FICHIERS_FILIERES)
    private static final String[] NOMS_FILIERES = {
//            "LG_SM03",
//            "LB_SM03",
////            "LIA_SM03.txt",
//            "LPC_P_SM05",
//            "LPC_C_SM01",
//            "LMI_1_SM01"    		
    		
//        "LG_SM01",
//        "LMI_I_SM05",
////            "LIA_SM03.txt",
//        "LIA_SM01",
//        "LPC_C_SM03",
//        "LMI_M_SM05"
    		
//        "LB_SM01",
//        "LPC_C_SM05",
////        "LIA_SM03.txt",
//        "LIA_SM05",
//        "LMI_I_SM03",
//        "LMI_M_SM03"
        
        "LMI_M_SM01",
        "LPC_P_SM01",
        "LIA_SM03.txt",
        "LPC_c_SM03",
        "LB_SM05",
        "LG_SM05"
        
    };

    public static void main(String[] args) {

        String[] fichiers = (args.length > 0) ? args : FICHIERS_FILIERES;
        String[] noms     = new String[fichiers.length];
        for (int i = 0; i < fichiers.length; i++) {
            noms[i] = (i < NOMS_FILIERES.length) ? NOMS_FILIERES[i] : "Filière " + (i + 1);
        }

        int tailleMaxGroupe = Arrays.stream(RoomConfig.CAPACITES).min().getAsInt();

        // BUG 4 CORRIGÉ : on suit les salles BLOQUÉES (déjà utilisées),
        // pas les salles autorisées — convention cohérente avec tous les autres algos.
        Set<Integer> sallesGlobalementOccupees = new HashSet<>();
        int          totalSallesUtilisees      = 0;

        // -----------------------------------------------------------------------
        // Boucle principale : une filière à la fois
        // -----------------------------------------------------------------------
        for (int f = 0; f < fichiers.length; f++) {
            String nomFiliere = noms[f];
            String fichier    = fichiers[f];

//            System.out.println("\n" + "=".repeat(70));
            System.out.println("  FILIÈRE : " + nomFiliere + "  (" + fichier + ")");
           
//            System.out.println("=".repeat(70));

            ArrayList<Group> groups = chargerEtFractionner(fichier, tailleMaxGroupe, f * 10_000);
            if (groups == null || groups.isEmpty()) {
                System.err.println("Aucun groupe chargé pour " + fichier + " — filière ignorée.");
                continue;
            }

//            System.out.println("Nombre de groupes : " + groups.size());

            // Copie défensive transmise à l'algorithme
            GeneticHillClimbing ga = new GeneticHillClimbing(
                groups,
                Collections.unmodifiableSet(new HashSet<>(sallesGlobalementOccupees))
            );
            ga.executer();

            int[] meilleureAffectation = ga.getMeilleureAffectation();
            UtilGA.afficherSolution(meilleureAffectation, groups,
                                    "Affectation — " + nomFiliere,
                                    ga.getNbreModules());

            // Mise à jour du pool global
            Set<Integer> nouvellesSalles = ga.getSallesUtilisees();
       
            sallesGlobalementOccupees.addAll(nouvellesSalles);

            System.out.printf("  Salles utilisées par %s : %d%n", nomFiliere, nouvellesSalles.size());


            totalSallesUtilisees = sallesGlobalementOccupees.size();
        }

        // -----------------------------------------------------------------------
        // Rapport global final
        // -----------------------------------------------------------------------
        System.out.println("\n" + "=".repeat(70));
        System.out.println("  RAPPORT GLOBAL");
        System.out.println("=".repeat(70));
        System.out.printf("  Filières traitées          : %d%n", fichiers.length);
        System.out.printf("  Salles totales disponibles : %d%n", RoomConfig.NBRE_SALLES);
        System.out.printf("  Salles utilisées au total  : %d%n", totalSallesUtilisees);
//        System.out.printf("  Salles encore libres       : %d%n",
//                          RoomConfig.NBRE_SALLES - totalSallesUtilisees);
        System.out.println("  Détail des salles occupées : " + sallesGlobalementOccupees);
        System.out.println("=".repeat(70));
    }

    // -------------------------------------------------------------------------
    // Chargement et fractionnement d'un fichier de filière
    // -------------------------------------------------------------------------

    /**
     * Lit le fichier, regroupe par combinaison, découpe si > tailleMaxGroupe.
     * La combinaison est extraite des caractères 0/1 uniquement (robuste aux
     * espaces ou séparateurs dans le fichier source).
     */
    static ArrayList<Group> chargerEtFractionner(String fichier,
                                                           int tailleMaxGroupe,
                                                           int offsetIdGroupe) {
        Map<String, ArrayList<Integer>> mapCombinaisons = new HashMap<>();

        try (BufferedReader lecteur = new BufferedReader(new FileReader(fichier))) {
            String ligne;
            int    idEtudiant = 1;
            while ((ligne = lecteur.readLine()) != null) {
                ligne = ligne.trim();
                // Extraction robuste : ne garder que les caractères 0 et 1
                String combinaison = ligne.replaceAll("[^01]", "");
                if (combinaison.length() >= RoomConfig.NBRE_MODULES) {
                    mapCombinaisons
                        .computeIfAbsent(combinaison, k -> new ArrayList<>())
                        .add(idEtudiant++);
                }
            }
        } catch (IOException e) {
            System.err.println("Erreur de lecture du fichier \"" + fichier + "\" : " + e.getMessage());
            return null;
        }

        ArrayList<Group> groups  = new ArrayList<>();
        int              groupId = offsetIdGroupe;

        for (Map.Entry<String, ArrayList<Integer>> entree : mapCombinaisons.entrySet()) {
            String             combinaison = entree.getKey();
            ArrayList<Integer> etudiants   = entree.getValue();
            int                restant     = etudiants.size();
            int                index       = 0;

            while (restant > 0) {
                int taille = Math.min(restant, tailleMaxGroupe);
                groups.add(new Group(
                    groupId++,
                    combinaison,
                    new ArrayList<>(etudiants.subList(index, index + taille))
                ));
                index   += taille;
                restant -= taille;
            }
        }

        return groups;
    }
}