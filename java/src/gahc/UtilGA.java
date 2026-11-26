package gahc;

import java.util.ArrayList;

public class UtilGA {

    public static void afficherSolution(int[] assignGroup, ArrayList<Group> groups, String titre, int nbreModules) {
        System.out.println("=== " + titre + " ===");

        for (int g = 0; g < groups.size(); g++) {
            Group group = groups.get(g);
            int   salle = assignGroup[g];
            System.out.printf(
                "Groupe %2d | Combinaison %s | %3d étudiants → Salle %2d | Étudiants : %s%n",
                group.id, group.combinaison, group.size, salle, group.getStudentIds()
            );
        }

        // BUG 5 CORRIGÉ : compterSallesUtilisees() au lieu de calculerCoutAvecPenalite()
        int nbSalles = GeneticHillClimbing.calculerCout(assignGroup, groups);

        System.out.println("\nNombre de salles utilisées : " + nbSalles);

        System.out.println("\nCharge par salle pour chaque module :");
        for (int m = 0; m < nbreModules; m++) {
            int[] charge = new int[RoomConfig.NBRE_SALLES];

            for (int g = 0; g < groups.size(); g++) {
                Group group = groups.get(g);
                int   salle = assignGroup[g];
                if (salle != -1 && group.hasModule(m)) charge[salle] += group.size;
            }

            System.out.printf("Module %d : ", m);
            for (int s = 0; s < RoomConfig.NBRE_SALLES; s++) {
                String alerte = (charge[s] > RoomConfig.CAPACITES[s]) ? " (DÉPASSE !)" : "";
                System.out.printf("Salle %2d: %3d/%-3d%s   ",
                    s, charge[s], RoomConfig.CAPACITES[s], alerte);
            }
            System.out.println();
        }

        System.out.println("\n" + "=".repeat(90));
    }
}