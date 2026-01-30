import java.io.File;
import java.util.*;
import org.jline.reader.*;
import org.jline.terminal.Terminal;

public class BuiltinCompleter implements Completer {

    private HashSet<String> builtins;

    // State for double-TAB handling
    private static String lastWord = null;
    private static int tabCount = 0;

    public BuiltinCompleter(HashSet<String> builtins) {
        this.builtins = builtins;
    }

    @Override
    public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {

        String word = line.word();

        // Reset TAB state if word changed
        if (!word.equals(lastWord)) {
            tabCount = 0;
            lastWord = word;
        }

        // Collect matches (deduplicated)
        Set<String> matchSet = new HashSet<>();

        // 1️⃣ Builtins
        for (String cmd : builtins) {
            if (cmd.startsWith(word)) {
                matchSet.add(cmd);
            }
        }

        // 2️⃣ PATH executables
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String dir : pathEnv.split(File.pathSeparator)) {
                File d = new File(dir);
                if (!d.exists() || !d.isDirectory()) continue;

                File[] files = d.listFiles();
                if (files == null) continue;

                for (File f : files) {
                    String name = f.getName();
                    if (name.startsWith(word) && f.isFile() && f.canExecute()) {
                        matchSet.add(name);
                    }
                }
            }
        }

        // No matches → let JLine handle bell
        if (matchSet.isEmpty()) return;

        List<String> matches = new ArrayList<>(matchSet);

        // ✅ SINGLE MATCH → complete immediately
        if (matches.size() == 1) {
            String m = matches.get(0);
            candidates.add(new Candidate(m, m, null, null, " ", null, true));
            tabCount = 0;
            lastWord = null;
            return;
        }

        // ---- MULTIPLE MATCHES ----
        tabCount++;

        Terminal terminal = reader.getTerminal();

        // 🔔 First TAB → bell
        if (tabCount == 1) {
            terminal.writer().print("\007");
            terminal.writer().flush();
            return;
        }

        // 📜 Second TAB → list matches
        Collections.sort(matches);

        terminal.writer().println();
        terminal.writer().println(String.join("  ", matches));

        // Reprint prompt + original input
        terminal.writer().print("$ ");
        terminal.writer().print(line.line());
        terminal.writer().flush();

        tabCount = 0;
    }
}
