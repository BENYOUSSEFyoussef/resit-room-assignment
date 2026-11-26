package aco;

import java.util.ArrayList;

public class UtilACO {

    
    public static void afficherSolution(int[] assignGroup, ArrayList<Group> groups, String titre) {
        
        System.out.println("=== " + titre + " ===");

        // 1. Affichage détaillé des groupes
        for (int g = 0; g < groups.size(); g++) {
            Group group = groups.get(g);
            int salle = assignGroup[g];

            System.out.printf("Groupe %2d | Combinaison %s | %3d étudiants → Salle %2d | Étudiants : %s%n",
                    group.id, group.combinaison, group.size, salle, group.getStudentIds());
        }

        // 2. Nombre de salles utilisées

        

        // 3. Tableau des charges par module et par salle
        System.out.println("\nCharge par salle pour chaque module :");
        
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            int[] charge = new int[RoomConfig.NBRE_SALLES];

            // Calcul des charges
            for (int g = 0; g < groups.size(); g++) {
                Group group = groups.get(g);
                int salle = assignGroup[g];
                if (salle != -1 && group.hasModule(m)) {
                    charge[salle] += group.size;
                }
            }

            // Affichage de la ligne du module
            System.out.printf("Module %d : ", m);
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                String statut = (charge[s] > RoomConfig.CAPACITES[s]) ? " (DÉPASSE !)" : "";
                System.out.printf("Salle %2d: %3d/%-3d%s   ", 
                        s, charge[s],RoomConfig.CAPACITES[s], statut);
            }
            System.out.println();
        }

        System.out.println("\n" + "=".repeat(90));
    }
}