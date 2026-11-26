package ga;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Group {

    public final int    id;
    public final String combinaison;
    public final int    size;

    private final ArrayList<Integer> studentIds;
    private final boolean[]          modules;

    public Group(int id, String combinaison, ArrayList<Integer> studentIds) {
        this.id         = id;
        this.combinaison = combinaison;
        this.studentIds = studentIds;
        this.size       = studentIds.size();

        this.modules = new boolean[RoomConfig.NBRE_MODULES];
        for (int m = 0; m < RoomConfig.NBRE_MODULES; m++) {
            this.modules[m] = (combinaison.charAt(m) == '1');
        }
    }

    public boolean hasModule(int m) {
        return modules[m];
    }

    /**
     * Vue non modifiable — protège l'état interne du groupe.
     */
    public List<Integer> getStudentIds() {
        return Collections.unmodifiableList(studentIds);
    }
}

