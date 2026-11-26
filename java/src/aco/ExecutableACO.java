package aco;

import java.io.*;
import java.util.*;

public class ExecutableACO {



   
    private static final String[] FICHIERS_FILIERES = {
    		"data/LG_SM03.txt",
    		"data/LB_SM03.txt",
    		"data/LPC_P_SM05.txt",
//    		"data/LPC_c_SM03.txt",
    		"data/LPC_C_SM01.txt",
    		"data/LMI_I_SM01.txt"
    		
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
    		
//    		"data/LMI_M_SM01.txt",
//    		"data/LPC_P_SM01.txt",
//    		"data/LIA_SM03.txt",
//    		"data/LPC_c_SM03.txt",
//    		"data/LB_SM05.txt",
//    		"data/LG_SM05.txt"
    		 		
    };

    // Noms courts pour les rapports (même ordre que FICHIERS_FILIERES)
    private static final String[] NOMS_FILIERES = {
            "LG_SM03",
            "LB_SM03",
//            "LIA_SM03.txt",
            "LPC_P_SM05",
            "LPC_C_SM01",
            "LMI_1_SM01"    		
    		
//        "LG_SM01",
//        "LMI_I_SM05",
////       "LIA_SM03.txt",
//        "LIA_SM01",
//        "LPC_C_SM03",
//        "LMI_M_SM05"
    		
//        "LB_SM01",
//        "LPC_C_SM05",
////        "LIA_SM03.txt",
//        "LIA_SM05",
//        "LMI_I_SM03",
//        "LMI_M_SM03"
        
//        "LMI_M_SM01",
//        "LPC_P_SM01",
//        "LIA_SM03.txt",
//        "LPC_c_SM03",
//        "LB_SM05",
//        "LG_SM05"
//        
    };

    public static void main(String[] args) {

        // Permet aussi de passer les fichiers via la ligne de commande
        String[] fichiers = (args.length > 0) ? args : FICHIERS_FILIERES;
        String[] noms     = new String[fichiers.length];
        for (int i = 0; i < fichiers.length; i++) {
            noms[i] = (i < NOMS_FILIERES.length) ? NOMS_FILIERES[i] : "Filière " + (i + 1);
        }

        // Taille maximale d'un groupe = plus petite salle disponible
        int tailleMaxGroupe = Arrays.stream(RoomConfig.CAPACITES).min().getAsInt();

        // Ensemble global des salles déjà occupées — mis à jour après chaque filière
        Set<Integer> sallesGlobalementOccupees = new HashSet<>();

        int totalSallesUtilisees = 0;

        // -----------------------------------------------------------------------
        // Boucle principale : une filière à la fois
        // -----------------------------------------------------------------------
        for (int f = 0; f < fichiers.length; f++) {
            String nomFiliere = noms[f];
            String fichier    = fichiers[f];

            System.out.println("  FILIÈRE : " + nomFiliere + "  (" + fichier + ")");
       
            // --- Lecture du fichier ---
            ArrayList<Group> groupes = lireFichier(fichier, tailleMaxGroupe, f * 10_000);
            if (groupes == null) continue;   // erreur de lecture, on passe à la suivante

//            System.out.println("Nombre de groupes : " + groupes.size());

            // --- Lancement ACO avec les salles bloquées par les filières précédentes ---
            // On passe une COPIE défensive du Set pour que l'ACO ne puisse pas le modifier
            ACO aco = new ACO(
                groupes,
                Collections.unmodifiableSet(new HashSet<>(sallesGlobalementOccupees))
            );
            aco.executer();

            // --- Affichage de la solution ---
            int[] meilleureAffectation = aco.getMeilleureAffectation();
            UtilACO.afficherSolution(meilleureAffectation, groupes, "Affectation — " + nomFiliere);

            // --- Mise à jour de l'état global ---
            Set<Integer> nouvellesSalles = aco.getSallesUtilisees();
          
            sallesGlobalementOccupees.addAll(nouvellesSalles);

            System.out.printf("  Salles utilisées par %s : %d%n", nomFiliere, nouvellesSalles.size());
         

            totalSallesUtilisees = sallesGlobalementOccupees.size();
        }

        // -----------------------------------------------------------------------
        // Rapport global final
        // -----------------------------------------------------------------------
        System.out.println("\n" + "=".repeat(70));
        System.out.println("  RAPPORT GLOBAL");
        System.out.println("\n" + "=".repeat(70));
        System.out.printf("  Filières traitées         : %d%n", fichiers.length);
        System.out.printf("  Salles totales disponibles : %d%n", RoomConfig.NBRE_SALLES);
        System.out.printf("  Salles utilisées au total  : %d%n", totalSallesUtilisees);
        System.out.println("  Détail des salles occupées : " + sallesGlobalementOccupees);
        System.out.println("\n" + "=".repeat(70));
    }

    // -------------------------------------------------------------------------
    // Lecture d'un fichier de filière
    // -------------------------------------------------------------------------


    static ArrayList<Group> lireFichier(String fichier,
                                                 int tailleMaxGroupe,
                                                 int offsetIdGroupe) {
        Map<String, ArrayList<Integer>> mapCombinaisons = new HashMap<>();

        try (BufferedReader lecteur = new BufferedReader(new FileReader(fichier))) {
            String ligne;
            int    idEtudiant = 1;
            while ((ligne = lecteur.readLine()) != null) {
                ligne = ligne.trim();
                if (ligne.length() >= RoomConfig.NBRE_MODULES) {
                    String combinaison = ligne.substring(0, RoomConfig.NBRE_MODULES);
                    mapCombinaisons
                        .computeIfAbsent(combinaison, _ -> new ArrayList<>())
                        .add(idEtudiant++);
                }
            }
        } catch (IOException e) {
            System.err.println("Erreur de lecture du fichier \"" + fichier + "\" : " + e.getMessage());
            return null;
        }

        ArrayList<Group> groupes  = new ArrayList<>();
        int              idGroupe = offsetIdGroupe;

        for (Map.Entry<String, ArrayList<Integer>> entree : mapCombinaisons.entrySet()) {
            String             combinaison = entree.getKey();
            ArrayList<Integer> etudiants   = entree.getValue();
            int                restant     = etudiants.size();
            int                index       = 0;

            while (restant > 0) {
                int taille = Math.min(restant, tailleMaxGroupe);
                groupes.add(new Group(
                    idGroupe++,
                    combinaison,
                    new ArrayList<>(etudiants.subList(index, index + taille))
                ));
                index   += taille;
                restant -= taille;
            }
        }

        return groupes;
    }
}