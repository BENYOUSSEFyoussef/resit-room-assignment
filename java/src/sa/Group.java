package sa;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Représente un groupe d'étudiants partageant une combinaison de modules.
 */
public class Group {

    public final int    id;
    public final String combinaison;
    public final int    size;

    private final ArrayList<Integer> studentIds;
    private final boolean[]          modules;

    public Group(int id, String combinaison, ArrayList<Integer> studentIds) {
        this.id          = id;
        this.combinaison = combinaison;
        this.studentIds  = studentIds;
        this.size        = studentIds.size();

        this.modules = new boolean[RoomConfig.NBRE_MODULES];
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            this.modules[m] = (combinaison.charAt(m) == '1');
        }
    }

    /**
     * Étude d'ablation : sans réutilisation des places (-Dreuse=false), un étudiant occupe sa place
     * pendant toute la session, comme s'il passait tous les modules.
     */
    public static boolean reutilisationDesPlaces = true;

    public boolean hasModule(int m) {
        return !reutilisationDesPlaces || modules[m];
    }
    

    /** Vue non modifiable — protège l'état interne du groupe. */
    public List<Integer> getStudentIds() {
        return Collections.unmodifiableList(studentIds);
    }
}
