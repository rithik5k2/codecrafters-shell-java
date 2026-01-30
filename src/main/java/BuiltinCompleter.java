import java.io.File;
import java.util.HashSet;
import java.util.List;
import org.jline.reader.*;

public class BuiltinCompleter implements Completer {

    private HashSet<String> builtins;

    public BuiltinCompleter(HashSet<String> builtins) {
        this.builtins = builtins;
    }

    @Override
    public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {

        String word = line.word();

        // 1️⃣ Builtin commands
        for (String cmd : builtins) {
            if (cmd.startsWith(word)) {
                candidates.add(new Candidate(
                        cmd, cmd, null, null, null, null, true
                ));
            }
        }

        // 2️⃣ External executables from PATH
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return;

        String[] paths = pathEnv.split(File.pathSeparator);
        HashSet<String> seen = new HashSet<>();

        for (String dir : paths) {
            File directory = new File(dir);
            if (!directory.exists() || !directory.isDirectory()) continue;

            File[] files = directory.listFiles();
            if (files == null) continue;

            for (File file : files) {
                String name = file.getName();
                if (seen.contains(name)) continue;

                if (name.startsWith(word) && file.isFile() && file.canExecute()) {
                    candidates.add(new Candidate(
                            name, name, null, null, null, null, true
                    ));
                    seen.add(name);
                }
            }
        }
    }
}
