import java.io.*;
import java.nio.file.Path;
import java.util.*;

import org.jline.reader.*;
import org.jline.reader.impl.DefaultParser;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

public class Main {

    static HashSet<String> hs = new HashSet<>();
    static Path currentDirectory;

    // ===== HISTORY =====
    static List<String> history = new ArrayList<>();
    static int lastAppendedIndex = 0;
    static String histFile = System.getenv("HISTFILE");

    static {
        hs.add("echo");
        hs.add("exit");
        hs.add("type");
        hs.add("pwd");
        hs.add("cd");
        hs.add("history");
    }

    public static boolean containsPipe(String[] tokens) {
        for (String t : tokens) if (t.equals("|")) return true;
        return false;
    }

    // Used ONLY inside pipelines
    static void runBuiltin(String[] cmd, InputStream in, OutputStream out) throws Exception {
        PrintWriter writer = new PrintWriter(out, true);

        switch (cmd[0]) {
            case "echo":
                writer.println(
                        cmd.length > 1
                                ? String.join(" ", Arrays.copyOfRange(cmd, 1, cmd.length))
                                : ""
                );
                break;

            case "type":
                if (cmd.length < 2) return;
                String target = cmd[1];
                if (hs.contains(target)) {
                    writer.println(target + " is a shell builtin");
                } else {
                    String path = System.getenv("PATH");
                    if (path != null) {
                        for (String p : path.split(File.pathSeparator)) {
                            File f = new File(p, target);
                            if (f.exists() && f.canExecute()) {
                                writer.println(target + " is " + f.getAbsolutePath());
                                return;
                            }
                        }
                    }
                    writer.println(target + ": not found");
                }
                break;
        }
    }

    public static void main(String[] args) throws Exception {

        Terminal terminal = TerminalBuilder.builder().system(true).build();
        DefaultParser parser = new DefaultParser();
        parser.setEscapeChars(new char[0]);

        LineReader reader = LineReaderBuilder.builder()
                .terminal(terminal)
                .parser(parser)
                .completer(new BuiltinCompleter(hs))
                .build();

        reader.setOpt(LineReader.Option.DISABLE_EVENT_EXPANSION);
        reader.setOpt(LineReader.Option.COMPLETE_IN_WORD);

        currentDirectory = Path.of(".").toAbsolutePath().normalize();

        // ===== LOAD HISTORY FROM HISTFILE ON STARTUP =====
        if (histFile != null) {
            File f = new File(histFile);
            if (f.exists()) {
                try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.trim().isEmpty()) continue;
                        history.add(line);
                        reader.getHistory().add(line);
                    }
                }
            }
            lastAppendedIndex = history.size();
        }

        while (true) {
            String input;
            try {
                input = reader.readLine("$ ");
            } catch (UserInterruptException e) {
                continue;
            } catch (EndOfFileException e) {
                break;
            }

            if (input.trim().isEmpty()) continue;

            // ===== ADD TO HISTORY =====
            history.add(input);
            reader.getHistory().add(input);

            String[] parts = Tokenizer.tokenizeInput(input);

            // PIPELINES FIRST
            if (containsPipe(parts)) {
                ExternalCommandExecutor.executePipeline(parts, currentDirectory);
                continue;
            }

            switch (parts[0]) {

                case "exit":
                    // ===== APPEND HISTORY TO HISTFILE ON EXIT =====
                    if (histFile != null) {
                        try (PrintWriter pw = new PrintWriter(new FileWriter(histFile, true))) {
                            for (int i = lastAppendedIndex; i < history.size(); i++) {
                                pw.println(history.get(i));
                            }
                        }
                    }
                    System.exit(0);

                case "echo":
                    EchoExecutor.execute(Tokenizer.tokenizeEcho(input));
                    break;

                case "pwd":
                    System.out.println(currentDirectory);
                    break;

                case "cd":
                    Path target;
                    String home = System.getenv("HOME");

                    if (parts.length < 2 || parts[1].equals("~"))
                        target = Path.of(home);
                    else if (parts[1].startsWith("~"))
                        target = Path.of(home, parts[1].substring(1));
                    else {
                        Path p = Path.of(parts[1]);
                        target = p.isAbsolute()
                                ? p
                                : currentDirectory.resolve(p).normalize();
                    }

                    if (target.toFile().exists() && target.toFile().isDirectory())
                        currentDirectory = target;
                    else
                        System.out.println("cd: " + parts[1] + ": No such file or directory");
                    break;

                case "type":
                    if (parts.length < 2) break;
                    String cmd = parts[1];
                    if (hs.contains(cmd)) {
                        System.out.println(cmd + " is a shell builtin");
                    } else {
                        String path = System.getenv("PATH");
                        boolean found = false;
                        if (path != null) {
                            for (String p : path.split(File.pathSeparator)) {
                                File f = new File(p, cmd);
                                if (f.exists() && f.canExecute()) {
                                    System.out.println(cmd + " is " + f.getAbsolutePath());
                                    found = true;
                                    break;
                                }
                            }
                        }
                        if (!found) System.out.println(cmd + ": not found");
                    }
                    break;

                case "history":

                    // history -r file
                    if (parts.length == 3 && parts[1].equals("-r")) {
                        try (BufferedReader br = new BufferedReader(new FileReader(parts[2]))) {
                            String line;
                            while ((line = br.readLine()) != null) {
                                if (line.trim().isEmpty()) continue;
                                history.add(line);
                                reader.getHistory().add(line);
                            }
                        }
                        break;
                    }

                    // history -w file
                    if (parts.length == 3 && parts[1].equals("-w")) {
                        try (PrintWriter pw = new PrintWriter(new FileWriter(parts[2]))) {
                            for (String h : history) pw.println(h);
                        }
                        break;
                    }

                    // history -a file
                    if (parts.length == 3 && parts[1].equals("-a")) {
                        try (PrintWriter pw = new PrintWriter(new FileWriter(parts[2], true))) {
                            for (int i = lastAppendedIndex; i < history.size(); i++) {
                                pw.println(history.get(i));
                            }
                            lastAppendedIndex = history.size();
                        }
                        break;
                    }

                    int total = history.size();

                    // history n
                    if (parts.length == 2) {
                        int n = Integer.parseInt(parts[1]);
                        int start = Math.max(0, total - n);
                        for (int i = start; i < total; i++) {
                            System.out.printf("%5d  %s%n", i + 1, history.get(i));
                        }
                        break;
                    }

                    // history
                    for (int i = 0; i < total; i++) {
                        System.out.printf("%5d  %s%n", i + 1, history.get(i));
                    }
                    break;

                default:
                    ExternalCommandExecutor.execute(parts, currentDirectory);
            }
        }
    }
}
