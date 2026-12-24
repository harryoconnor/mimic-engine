package mimicengine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Mod-support layer (Route 2): detect the render-adjacent mods a user has
 * installed alongside Not-A-Mimic-Engine so the launcher can log what the engine
 * is coexisting with (and so future handoff features — e.g. letting Iris /
 * Colorwheel take over when the engine exits with code 2 — have a single
 * source of truth).
 *
 * <p>Scans {@code <gameDir>/mods} for jars whose names match the known set.
 * Logging happens once per game dir (static guard), from {@link Launch#run}.
 */
public final class ModCompat {

    /** Mods we know about and what the engine does when they are present. */
    private static final Pattern[] WATCHED = {
            Pattern.compile("^(iris)[-_ ]?([0-9][\\w.+\\-]*)?", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(sodium)[-_ ]?([0-9][\\w.+\\-]*)?", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(colorwheel)[-_ ]?([0-9][\\w.+\\-]*)?", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(flywheel)[-_ ]?([0-9][\\w.+\\-]*)?", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(oculus)[-_ ]?([0-9][\\w.+\\-]*)?", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(embeddium)[-_ ]?([0-9][\\w.+\\-]*)?", Pattern.CASE_INSENSITIVE),
            Pattern.compile("^(canvas)[-_ ]?([0-9][\\w.+\\-]*)?", Pattern.CASE_INSENSITIVE),
    };

    /** The system-support mods: the bridges that let mods from ANOTHER loader system run in this profile. Sinytra Connector runs Fabric
     *  mods on NeoForge/Forge, Forgified Fabric API is its fabric-API twin, Connector Extras its QoL suite, Launchpad a Fabric-loader
     *  stand-in, Kilt/Patchwork/Sail the reverse direction (Forge mods on Fabric). The engine reads what they enable: a Fabric mod's
     *  render choices become Iris/Colorwheel configs these bridges make readable, so the shader translation and the exit-2 handover
     *  cover the whole mixed pipeline - not only the profile's native half. Order matters: the specific names before the generic
     *  "connector", so ConnectorExtras is not logged as Connector. */
    private static final String[] SYSTEM_NAMES = {"connector-extras", "connectorextras", "forgified-fabric-api", "forgifiedfabricapi",
                                                  "forgified", "connector", "launchpad", "kilt", "patchwork", "sail"};
    private static final Pattern[] SYSTEM = systemPatterns();

    private static Pattern[] systemPatterns() {
        Pattern[] out = new Pattern[SYSTEM_NAMES.length];
        for (int i = 0; i < SYSTEM_NAMES.length; ++i)
            out[i] = Pattern.compile("^" + Pattern.quote(SYSTEM_NAMES[i]) + "[-_ ]?([0-9][\\w.+\\-]*)?", Pattern.CASE_INSENSITIVE);
        return out;
    }

    private static boolean logged = false;

    private ModCompat() {}

    /** One detected mod. */
    public record Detected(String name, String version, Path jar) {
        @Override public String toString() {
            return name + (version == null ? "" : " " + version);
        }
    }

    /**
     * Scan the mods directory for watched render mods. Returns the detected
     * list (may be empty). Safe to call repeatedly; only logs the summary
     * the first time per JVM.
     */
    public static List<Detected> scan(Path gameDir) {
        List<Detected> found = new ArrayList<>();
        if (gameDir == null) return found;
        Path mods = gameDir.resolve("mods");
        if (!Files.isDirectory(mods)) return found;
        try (Stream<Path> st = Files.list(mods)) {
            st.filter(p -> {
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                return n.endsWith(".jar");
            }).forEach(p -> {
                String n = p.getFileName().toString();
                for (Pattern pat : WATCHED) {
                    Matcher m = pat.matcher(n);
                    if (m.find()) {
                        found.add(new Detected(m.group(1).toLowerCase(Locale.ROOT),
                                m.group(2), p));
                        break;
                    }
                }
            });
        } catch (Exception e) {
            System.err.println("[MimicEngine] mod scan failed: " + e);
        }
        return found;
    }

    /**
     * Scan the mods directory for the system-support (cross-loader) mods. Same
     * rules as {@link #scan}: first pattern wins, so the specific bridge names
     * precede the generic "connector".
     */
    public static List<Detected> scanSystem(Path gameDir) {
        List<Detected> found = new ArrayList<>();
        if (gameDir == null) return found;
        Path mods = gameDir.resolve("mods");
        if (!Files.isDirectory(mods)) return found;
        try (Stream<Path> st = Files.list(mods)) {
            st.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .forEach(p -> {
                        String n = p.getFileName().toString();
                        for (int i = 0; i < SYSTEM.length; ++i) {
                            Matcher m = SYSTEM[i].matcher(n);
                            if (m.find()) {
                                found.add(new Detected(SYSTEM_NAMES[i], m.group(1), p));
                                break;
                            }
                        }
                    });
        } catch (Exception e) {
            System.err.println("[MimicEngine] system-mod scan failed: " + e);
        }
        return found;
    }

    /**
     * Log the coexistence summary once: which render-adjacent mods are
     * installed and how the engine relates to them (ShaderTranslation ports
     * Iris/Colorwheel settings; exit-2 hands the frame back to the vanilla
     * pipeline where these mods render), and which system-support bridges let
     * other loader systems' mods run in this profile (Connector & friends) -
     * the engine's translation and handover then cover the whole mixed set.
     */
    public static void logOnce(Path gameDir) {
        if (logged) return;
        logged = true;
        List<Detected> found = scan(gameDir);
        if (found.isEmpty()) {
            System.out.println("[MimicEngine] no render-adjacent mods detected (iris/sodium/"
                    + "colorwheel/flywheel) — engine renders solo");
        } else {
            StringBuilder sb = new StringBuilder("[MimicEngine] render-adjacent mods detected: ");
            for (int i = 0; i < found.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(found.get(i));
            }
            sb.append(" — shader-pack settings translated into engine options; V-button / exit-2 "
                    + "hands rendering back to them");
            System.out.println(sb);
        }
        List<Detected> sys = scanSystem(gameDir);
        if (sys.isEmpty()) {
            System.out.println("[MimicEngine] no system-support bridges detected (connector/"
                    + "forgified-fabric-api/launchpad/kilt) — one loader system in this profile");
        } else {
            StringBuilder sb = new StringBuilder("[MimicEngine] system-support bridges detected: ");
            for (int i = 0; i < sys.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(sys.get(i));
            }
            sb.append(" — mods from other loader systems run in this profile through them; the engine's "
                    + "shader translation and exit-2 handover cover the whole mixed pipeline");
            System.out.println(sb);
        }
    }
}