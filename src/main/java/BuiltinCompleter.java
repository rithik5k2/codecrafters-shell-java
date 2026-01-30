import java.io.File;
import java.util.*;
import org.jline.reader.*;
import org.jline.terminal.Terminal;

public class BuiltinCompleter implements Completer {

    private HashSet<String> builtins;

    // State for multi-tab handling
    private static String lastWord = null;
    private static int tabCount = 0;

    public BuiltinCompleter(HashSet<String> builtins) {
        this.builtins = builtins;
    }

    @Override
    public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {

        String word = line.word();

        // Reset TAB state if the word changed
        if (!word.equals(lastWord)) {
            tabCount = 0;
            lastWord = word;
        }

        // Collect matches (deduplicated)
        Set<String> matchSet = new HashSet<>();

        // 1️⃣ Builtin commands
        for (String cmd : builtins) {
            if (cmd.startsWith(word)) {
                matchSet.add(cmd);
            }
        }

        // 2️⃣ External executables from PATH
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

        // No matches → let JLine ring bell
        if (matchSet.isEmpty()) {
            return;
        }

        List<String> matches = new ArrayList<>(matchSet);

        // ✅ SINGLE MATCH → complete immediately (GM9)
        if (matches.size() == 1) {
            String m = matches.get(0);
            candidates.add(new Candidate(
                    m, m, null, null, " ", null, true
            ));
            tabCount = 0;
            lastWord = null;
            return;
        }

        // 🔑 PARTIAL COMPLETION (WT6)
        String lcp = longestCommonPrefix(matches);
        if (lcp.length() > word.length()) {
            candidates.add(new Candidate(
                    lcp, lcp, null, null, null, null, false
            ));
            tabCount = 0;
            return;
        }

        // ---- MULTIPLE MATCHES (WH6) ----
        tabCount++;

        Terminal terminal = reader.getTerminal();

        // 🔔 First TAB → bell
        if (tabCount == 1) {
            terminal.writer().print("\007");
            terminal.writer().flush();
            return;
        }

        // 📜 Second TAB → list all matches
        Collections.sort(matches);

        terminal.writer().println();
        terminal.writer().println(String.join("  ", matches));

        // Reprint prompt and original input
        terminal.writer().print("$ ");
        terminal.writer().print(line.line());
        terminal.writer().flush();

        tabCount = 0;
    }

    // Helper: longest common prefix
    private String longestCommonPrefix(List<String> words) {
        if (words.isEmpty()) return "";

        String prefix = words.get(0);

        for (int i = 1; i < words.size(); i++) {
            while (!words.get(i).startsWith(prefix)) {
                prefix = prefix.substring(0, prefix.length() - 1);
                if (prefix.isEmpty()) return "";
            }
        }
        return prefix;
    }
}
