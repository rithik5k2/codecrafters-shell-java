import java.io.File;
import java.util.*;
import org.jline.reader.*;
import org.jline.terminal.Terminal;

public class BuiltinCompleter implements Completer {

    private HashSet<String> builtins;

    // State for double-tab handling
    private static String lastWord = null;
    private static int tabCount = 0;

    public BuiltinCompleter(HashSet<String> builtins) {
        this.builtins = builtins;
    }

    @Override
    public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {

        String word = line.word();
        List<String> matches = new ArrayList<>();

        // Reset tab state if word changed
        if (!word.equals(lastWord)) {
            tabCount = 0;
            lastWord = word;
        }

        // 1️⃣ Builtin commands
        for (String cmd : builtins) {
            if (cmd.startsWith(word)) {
                matches.add(cmd);
            }
        }

        // 2️⃣ External executables from PATH
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String[] paths = pathEnv.split(File.pathSeparator);
            HashSet<String> seen = new HashSet<>();

            for (String dir : paths) {
                File directory = new File(dir);
                if (!directory.exists() || !directory.isDirectory())
                    continue;

                File[] files = directory.listFiles();
                if (files == null)
                    continue;

                for (File file : files) {
                    String name = file.getName();
                    if (seen.contains(name))
                        continue;

                    if (name.startsWith(word) && file.isFile() && file.canExecute()) {
                        matches.add(name);
                        seen.add(name);
                    }
                }
            }
        }

        // No matches → let JLine ring bell
        if (matches.isEmpty()) {
            return;
        }

        // ✅ SINGLE MATCH (GM9)
        if (matches.size() == 1) {
            candidates.add(new Candidate(
                    matches.get(0),
                    matches.get(0),
                    null,
                    null,
                    " ",
                    null,
                    true
            ));
            tabCount = 0;
            lastWord = null;
            return;
        }

        // ---- MULTIPLE MATCHES ONLY BELOW ----
        tabCount++;

        // 🔔 First TAB
        if (tabCount == 1) {
            Terminal terminal = reader.getTerminal();
            terminal.writer().print("\007");
            terminal.writer().flush();
            return;
        }

        // 📜 Second TAB → print all matches
        Collections.sort(matches);

        Terminal terminal = reader.getTerminal();
        terminal.writer().println();
        terminal.writer().println(String.join("  ", matches));

        // 🔑 Reprint prompt and original input
        terminal.writer().print("$ ");
        terminal.writer().print(line.line());
        terminal.writer().flush();

        tabCount = 0;
    }
}
