package gahc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Configuration des salles partagée entre GeneticAlgorithm, Group, UtilGA et ExecutableGA.
 * Centralise les constantes pour éviter le couplage via GeneticAlgorithm.
 *
 * Other instances: -Drooms=file replaces the 36 rooms of Table 1 by the capacities listed in the file
 * (one integer per room, separated by spaces or line breaks), and -Dmodules=M sets the number of
 * modules of the time slot (default 7).
 */
public class RoomConfig {

    public static final int[] CAPACITES = capacites();
    public static final int NBRE_SALLES  = CAPACITES.length;
    public static final int NBRE_MODULES = Integer.getInteger("modules", 7);

    private static int[] capacites() {
        String fichier = System.getProperty("rooms");
        if (fichier == null) {
            return new int[]{
                 50,  40,  36,  36,  36,  36,  36,  36,
                 36,  36, 100,  90,  70,  50,  50,  36,
                 36,  36,  36,  65,  65,  65,  36,  36,
                 36,  36,  36,  36,  36,  36,  36,  36,
                 36,  36,  32,  28
            };
        }
        try {
            return Arrays.stream(Files.readString(Path.of(fichier)).trim().split("\\s+"))
                         .mapToInt(Integer::parseInt).toArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private RoomConfig() {}
}
