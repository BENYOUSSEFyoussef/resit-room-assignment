package aco;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Représente un groupe d'étudiants partageant une combinaison de modules.
 * Supporte des combinaisons de longueur variable (6 ou 7 modules).
 */
public class Group {

    public final int    id;
    public final String combinaison;
    public final int    size;

    private final ArrayList<Integer> studentIds;
    private final boolean[]          modules;
    private final int                nbreModules;

    public Group(int id, String combinaison, ArrayList<Integer> studentIds) {
        this.id          = id;
        this.combinaison = combinaison.trim();
        this.studentIds  = studentIds;
        this.size        = studentIds.size();

        // Détection automatique de la longueur de combinaison (6 ou 7 modules)
        this.nbreModules = this.combinaison.length();
        this.modules     = new boolean[nbreModules];
        for (int m = 0; m < nbreModules; m++) {
            this.modules[m] = (combinaison.charAt(m) == '1');
        }
    }

    public boolean hasModule(int m) {
        return m < modules.length && modules[m];
    }

    public int getNbreModules() {
        return nbreModules;
    }

    /** Vue non modifiable — protège l'état interne du groupe. */
    public List<Integer> getStudentIds() {
        return Collections.unmodifiableList(studentIds);
    }
}