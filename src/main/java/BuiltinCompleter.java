import java.io.File;
import java.util.*;
import org.jline.reader.*;
import org.jline.terminal.Terminal;

public class BuiltinCompleter implements Completer {

    private HashSet<String> builtins;

    private static String lastWord = null;
    private static int tabCount = 0;

    public BuiltinCompleter(HashSet<String> builtins) {
        this.builtins = builtins;
    }

    @Override
    public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {

        String word = line.word();
        Set<String> matchSet = new HashSet<>();

        if (!word.equals(lastWord)) {
            tabCount = 0;
            lastWord = word;
        }

        // Builtins
        for (String cmd : builtins) {
            if (cmd.startsWith(word)) {
                matchSet.add(cmd);
            }
        }

        // External executables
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

        if (matchSet.isEmpty()) return;

        List<String> matches = new ArrayList<>(matchSet);

        // ✅ SINGLE MATCH (GM9)
        if (matches.size() == 1) {
            String m = matches.get(0);
            candidates.add(new Candidate(m, m, null, null, " ", null, true));
            tabCount = 0;
            lastWord = null;
            return;
        }

        // MULTIPLE MATCHES
        tabCount++;

        if (tabCount == 1) {
            reader.getTerminal().writer().print("\007");
            reader.getTerminal().writer().flush();
            return;
        }

        Collections.sort(matches);

        Terminal t = reader.getTerminal();
        t.writer().println();
        t.writer().println(String.join("  ", matches));
        t.writer().print("$ ");
        t.writer().print(line.line());
        t.writer().flush();

        tabCount = 0;
    }
}
