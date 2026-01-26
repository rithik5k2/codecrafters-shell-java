import java.io.File;
import java.nio.file.Path;
import java.util.*;

import org.jline.reader.*;
import org.jline.reader.impl.DefaultParser;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

/* ================= TRIE ================= */

class TrieNode {
    Map<Character, TrieNode> children = new HashMap<>();
    boolean isEndOfWord = false;
}

class Trie {
    private TrieNode root = new TrieNode();

    public void insert(String word) {
        TrieNode node = root;
        for (char ch : word.toCharArray()) {
            node = node.children.computeIfAbsent(ch, c -> new TrieNode());
        }
        node.isEndOfWord = true;
    }

    public String autocompleteUnique(String prefix) {
        TrieNode node = root;

        for (char ch : prefix.toCharArray()) {
            if (!node.children.containsKey(ch))
                return null;
            node = node.children.get(ch);
        }

        StringBuilder result = new StringBuilder(prefix);

        while (true) {
            if (node.isEndOfWord && node.children.isEmpty()) {
                return result.toString();
            }

            if (node.children.size() == 1) {
                Map.Entry<Character, TrieNode> entry = node.children.entrySet().iterator().next();
                result.append(entry.getKey());
                node = entry.getValue();
            } else {
                return null;
            }
        }
    }
}

/* ================= COMPLETER ================= */

class BuiltinCompleter implements Completer {
    private final Trie trie;

    BuiltinCompleter(Trie trie) {
        this.trie = trie;
    }

    @Override
    public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {
        String word = line.word();
        int cursor = line.wordCursor();
        String prefix = word.substring(0, cursor);

        String completed = trie.autocompleteUnique(prefix);
        if (completed != null) {
            candidates.add(new Candidate(
                    completed, // inserted text
                    completed, // display text
                    null,
                    null,
                    null,
                    null,
                    true // complete the word
            ));
        }
    }
}

/* ================= MAIN ================= */

public class Main {

    static HashSet<String> hs = new HashSet<>();
    static Path currentDirectory;
    static Trie trie = new Trie();

    static {
        trie.insert("echo");
        trie.insert("exit");

        hs.add("echo");
        hs.add("exit");
        hs.add("type");
        hs.add("pwd");
        hs.add("cd");
    }

    /* ================= ECHO ================= */

    static void executeEchoWithRedirection(String[] tokens) {
        int redirectIndex = -1;
        String operator = null;

        for (int i = 0; i < tokens.length; i++) {
            if (tokens[i].equals(">") || tokens[i].equals("1>")
                    || tokens[i].equals(">>") || tokens[i].equals("1>>")
                    || tokens[i].equals("2>") || tokens[i].equals("2>>")) {
                redirectIndex = i;
                operator = tokens[i];
                break;
            }
        }

        if (redirectIndex == -1) {
            if (tokens.length <= 1)
                System.out.println();
            else
                System.out.println(String.join(" ",
                        Arrays.copyOfRange(tokens, 1, tokens.length)));
            return;
        }

        if (redirectIndex + 1 >= tokens.length) {
            System.out.println("syntax error: no file after " + operator);
            return;
        }

        String content = String.join(" ",
                Arrays.copyOfRange(tokens, 1, redirectIndex));
        String file = tokens[redirectIndex + 1];

        try {
            boolean append = operator.endsWith(">>");
            java.io.FileWriter fw = new java.io.FileWriter(file, append);

            if (!operator.startsWith("2")) {
                fw.write(content);
                fw.write(System.lineSeparator());
            }

            fw.close();

            if (operator.startsWith("2")) {
                System.out.println(content);
            }

        } catch (Exception e) {
            System.out.println("echo: error writing file");
        }
    }

    /* ================= EXEC ================= */

    static void executeWithRedirection(String[] tokens, Path currentDirectory) {
        try {
            int outIndex = -1;
            int errIndex = -1;

            for (int i = 0; i < tokens.length; i++) {
                if (tokens[i].equals(">") || tokens[i].equals("1>")
                        || tokens[i].equals(">>") || tokens[i].equals("1>>")) {
                    outIndex = i;
                } else if (tokens[i].equals("2>") || tokens[i].equals("2>>")) {
                    errIndex = i;
                }
            }

            int cutIndex = -1;
            if (outIndex != -1 && errIndex != -1)
                cutIndex = Math.min(outIndex, errIndex);
            else if (outIndex != -1)
                cutIndex = outIndex;
            else if (errIndex != -1)
                cutIndex = errIndex;

            String[] commandTokens = (cutIndex == -1) ? tokens : Arrays.copyOfRange(tokens, 0, cutIndex);

            // Resolve local executable
            // Resolve executable (local + PATH)
            String cmd = commandTokens[0];
            File resolved = null;

            // 1️⃣ Local file
            File local = currentDirectory.resolve(cmd).toFile();
            if (local.exists() && local.canExecute()) {
                resolved = local;
            }

            // 2️⃣ Search PATH
            if (resolved == null) {
                String path = System.getenv("PATH");
                if (path != null) {
                    for (String dir : path.split(File.pathSeparator)) {
                        File f = new File(dir, cmd);
                        if (f.exists() && f.canExecute()) {
                            resolved = f;
                            break;
                        }
                    }
                }
            }

            if (resolved != null) {
                commandTokens[0] = resolved.getAbsolutePath();
            }

            ProcessBuilder pb = new ProcessBuilder(commandTokens);
            pb.directory(currentDirectory.toFile());

            // ---------- STDOUT ----------
            if (outIndex != -1) {
                File outFile = new File(tokens[outIndex + 1]);
                if (tokens[outIndex].endsWith(">>")) {
                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outFile));
                } else {
                    pb.redirectOutput(outFile);
                }
            } else {
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            }

            // ---------- STDERR ----------
            if (errIndex != -1) {
                File errFile = new File(tokens[errIndex + 1]);
                if (tokens[errIndex].endsWith(">>")) {
                    pb.redirectError(ProcessBuilder.Redirect.appendTo(errFile));
                } else {
                    pb.redirectError(errFile);
                }
            } else {
                // 🔴 CRITICAL FIX:
                // Always inherit stderr unless 2> or 2>> is used
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

            Process p = pb.start();
            p.waitFor(); // ensure output finishes BEFORE next prompt

        } catch (Exception e) {
            System.out.println(tokens[0] + ": command not found");
        }
    }

    /* ================= TOKENIZER ================= */

    enum State {
        NORMAL, IN_SINGLE_QUOTE, IN_DOUBLE_QUOTE
    }

    static String[] tokenizeInput(String input) {
        State state = State.NORMAL;
        StringBuilder current = new StringBuilder();
        List<String> tokens = new ArrayList<>();

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            switch (state) {
                case NORMAL:
                    if (ch == '\'')
                        state = State.IN_SINGLE_QUOTE;
                    else if (ch == '"')
                        state = State.IN_DOUBLE_QUOTE;
                    else if (Character.isWhitespace(ch)) {
                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                    } else if (ch == '\\') {
                        if (i + 1 < input.length()) {
                            current.append(input.charAt(i + 1));
                            i++;
                        } else
                            current.append(ch);
                    } else
                        current.append(ch);
                    break;

                case IN_SINGLE_QUOTE:
                    if (ch == '\'')
                        state = State.NORMAL;
                    else
                        current.append(ch);
                    break;

                case IN_DOUBLE_QUOTE:
                    if (ch == '"') {
                        state = State.NORMAL;
                    } else if (ch == '\\') {
                        if (i + 1 < input.length()) {
                            char next = input.charAt(i + 1);

                            // Bash-like escapes allowed inside double quotes
                            if (next == '"' || next == '\\' || next == '\'' || next == '$' || next == '`') {
                                current.append(next);
                                i++; // consume escaped char
                            } else {
                                // Keep backslash literally if it's not escaping a special char
                                current.append('\\');
                            }
                        } else {
                            current.append('\\');
                        }
                    } else {
                        current.append(ch);
                    }
                    break;

            }
        }

        if (current.length() > 0)
            tokens.add(current.toString());
        return tokens.toArray(new String[0]);
    }

    /* ================= MAIN LOOP ================= */

    public static void main(String[] args) throws Exception {
        System.setProperty("org.jline.utils.log", "false");

        Terminal terminal = TerminalBuilder.builder().system(true).build();

        DefaultParser parser = new DefaultParser();
        parser.setEscapeChars(new char[0]); // critical

        LineReader reader = LineReaderBuilder.builder()
                .terminal(terminal)
                .parser(parser)
                .completer(new BuiltinCompleter(trie))
                .build();

        reader.setOpt(LineReader.Option.DISABLE_EVENT_EXPANSION);
        reader.setOpt(LineReader.Option.COMPLETE_IN_WORD);
        reader.setOpt(LineReader.Option.AUTO_FRESH_LINE);

        currentDirectory = Path.of(".").toAbsolutePath().normalize();

        while (true) {
            String input;

            try {
                input = reader.readLine("$ ");
            } catch (UserInterruptException e) {
                continue;
            } catch (EndOfFileException e) {
                break;
            }

            if (input.trim().isEmpty())
                continue;

            String[] inputParts = tokenizeInput(input);
            String command = inputParts[0];

            switch (command) {
                case "exit":
                    System.exit(0);

                case "echo":
                    executeEchoWithRedirection(inputParts);
                    break;

                case "pwd":
                    System.out.println(currentDirectory.toAbsolutePath());
                    break;

                case "cd":
                    Path newDirectory;
                    String home = System.getenv("HOME");

                    if (inputParts.length < 2 || inputParts[1].equals("~")) {
                        newDirectory = Path.of(home);
                    } else {
                        Path inputPath = Path.of(inputParts[1]);
                        newDirectory = inputPath.isAbsolute()
                                ? inputPath
                                : currentDirectory.resolve(inputPath).normalize();
                    }

                    if (newDirectory.toFile().exists() && newDirectory.toFile().isDirectory()) {
                        currentDirectory = newDirectory;
                    } else {
                        System.out.println("cd: " + inputParts[1] + ": No such file or directory");
                    }
                    break;

                case "type":
                    if (inputParts.length < 2)
                        break;

                    String com1 = inputParts[1];
                    if (hs.contains(com1)) {
                        System.out.println(com1 + " is a shell builtin");
                    } else {
                        String path = System.getenv("PATH");
                        String[] paths = path == null ? new String[0] : path.split(File.pathSeparator);
                        boolean found = false;

                        for (String s : paths) {
                            File file = new File(s, com1);
                            if (file.exists() && file.canExecute()) {
                                System.out.println(com1 + " is " + file.getAbsolutePath());
                                found = true;
                                break;
                            }
                        }

                        if (!found)
                            System.out.println(com1 + ": not found");
                    }
                    break;

                default:
                    executeWithRedirection(inputParts, currentDirectory);
                    break;
            }
        }
    }

}
