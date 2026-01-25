import java.io.File;
import java.nio.file.Path;
import java.util.*;

class TrieNode {
    Map<Character, TrieNode> children = new HashMap<>();
    boolean isEndOfWord = false;
}

class Trie {
    private TrieNode root = new TrieNode();

    // Insert a word
    public void insert(String word) {
        TrieNode node = root;
        for (char ch : word.toCharArray()) {
            node = node.children.computeIfAbsent(ch, c -> new TrieNode());
        }
        node.isEndOfWord = true;
    }

    // Return ONE word if uniquely determined, else null
    public String autocompleteUnique(String prefix) {
        TrieNode node = root;

        // Step 1: Walk to prefix end
        for (char ch : prefix.toCharArray()) {
            if (!node.children.containsKey(ch)) {
                return null; // no match at all
            }
            node = node.children.get(ch);
        }

        // Step 2: If this path leads to exactly one word → expand it
        StringBuilder result = new StringBuilder(prefix);

        while (true) {
            // If it's a full word AND no further branches → done
            if (node.isEndOfWord && node.children.isEmpty()) {
                return result.toString();
            }

            // If exactly one child → continue auto-completing
            if (node.children.size() == 1) {
                Map.Entry<Character, TrieNode> entry = node.children.entrySet().iterator().next();
                result.append(entry.getKey());
                node = entry.getValue();
            } else {
                // More than one possible continuation → ambiguous
                return null;
            }
        }
    }
}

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

        // No redirection → normal echo
        if (redirectIndex == -1) {
            if (tokens.length <= 1) {
                System.out.println();
            } else {
                echo(String.join(" ", Arrays.copyOfRange(tokens, 1, tokens.length)));
            }
            return;
        }

        if (redirectIndex + 1 >= tokens.length) {
            System.out.println("syntax error: no file after " + operator);
            return;
        }

        String content = String.join(" ",
                Arrays.copyOfRange(tokens, 1, redirectIndex));
        String file = tokens[redirectIndex + 1];

        // ---------- STDOUT: overwrite ----------
        if (operator.equals(">") || operator.equals("1>")) {
            try (java.io.FileWriter fw = new java.io.FileWriter(file, false)) {
                fw.write(content);
                fw.write(System.lineSeparator());
            } catch (Exception e) {
                System.out.println("echo: error writing file");
            }
            return;
        }

        // ---------- STDOUT: append ----------
        if (operator.equals(">>") || operator.equals("1>>")) {
            try (java.io.FileWriter fw = new java.io.FileWriter(file, true)) {
                fw.write(content);
                fw.write(System.lineSeparator());
            } catch (Exception e) {
                System.out.println("echo: error writing file");
            }
            return;
        }

        // ---------- STDERR (2>) ----------
        if (operator.equals("2>")) {
            try (java.io.FileWriter fw = new java.io.FileWriter(file, false)) {
                // create / truncate error file
            } catch (Exception e) {
                System.out.println("echo: error writing file");
            }

            // echo still prints to stdout
            System.out.println(content);
            return;
        }
        // ---------- STDERR append (2>>) ----------
        if (operator.equals("2>>")) {
            try (java.io.FileWriter fw = new java.io.FileWriter(file, true)) {
                // append-create stderr file (even though echo produces no stderr)
            } catch (Exception e) {
                System.out.println("echo: error writing file");
            }

            // echo still prints to stdout
            System.out.println(content);
            return;
        }

    }

    private static void echo(String arg) {
        System.out.println(arg);
    }

    // --------- EXECUTE EXTERNAL COMMANDS ---------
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

            if (cutIndex == -1) {
                // No redirection → normal execution
                ProcessBuilder pb = new ProcessBuilder(tokens);
                pb.directory(currentDirectory.toFile());
                pb.inheritIO();
                pb.start().waitFor();
                return;
            }

            String[] commandTokens = Arrays.copyOfRange(tokens, 0, cutIndex);

            ProcessBuilder pb = new ProcessBuilder(commandTokens);
            pb.directory(currentDirectory.toFile());

            // ✅ Keep stdout unless explicitly redirected
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);

            if (outIndex != -1) {
                if (outIndex + 1 >= tokens.length) {
                    System.out.println("syntax error: no file after >");
                    return;
                }

                File outFile = new File(tokens[outIndex + 1]);

                if (tokens[outIndex].equals(">>") || tokens[outIndex].equals("1>>")) {
                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outFile));
                } else {
                    pb.redirectOutput(outFile);
                }
            }

            if (errIndex != -1) {
                if (errIndex + 1 >= tokens.length) {
                    System.out.println("syntax error: no file after 2>");
                    return;
                }

                File errFile = new File(tokens[errIndex + 1]);

                if (tokens[errIndex].equals("2>>")) {
                    pb.redirectError(ProcessBuilder.Redirect.appendTo(errFile));
                } else {
                    pb.redirectError(errFile);
                }
            } else {
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

            pb.start().waitFor();

        } catch (Exception e) {
            System.out.println(tokens[0] + ": command not found");
        }
    }

    // --------- SINGLE-QUOTE TOKENIZER ---------
    enum State {
        NORMAL,
        IN_SINGLE_QUOTE,
        IN_DOUBLE_QUOTE,
    }

    static String[] tokenizeInput(String input) {
        State state = State.NORMAL;
        StringBuilder current = new StringBuilder();
        java.util.List<String> tokens = new java.util.ArrayList<>();

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            switch (state) {
                case NORMAL:
                    if (ch == '\'') {
                        state = State.IN_SINGLE_QUOTE;
                    } else if (ch == '"') {
                        state = State.IN_DOUBLE_QUOTE;
                    }

                    // ---- 1>> ----
                    else if (ch == '1' && i + 2 < input.length()
                            && input.charAt(i + 1) == '>'
                            && input.charAt(i + 2) == '>') {

                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                        tokens.add("1>>");
                        i += 2;
                    }

                    // ---- 2>> ----
                    else if (ch == '2' && i + 2 < input.length()
                            && input.charAt(i + 1) == '>'
                            && input.charAt(i + 2) == '>') {

                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                        tokens.add("2>>");
                        i += 2;
                    }

                    // ---- >> ----
                    else if (ch == '>' && i + 1 < input.length()
                            && input.charAt(i + 1) == '>') {

                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                        tokens.add(">>");
                        i++;
                    }

                    // ---- 1> ----
                    else if (ch == '1' && i + 1 < input.length()
                            && input.charAt(i + 1) == '>') {

                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                        tokens.add("1>");
                        i++;
                    }

                    // ---- 2> ----
                    else if (ch == '2' && i + 1 < input.length()
                            && input.charAt(i + 1) == '>') {

                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                        tokens.add("2>");
                        i++;
                    }

                    // ---- > ----
                    else if (ch == '>') {
                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                        tokens.add(">");
                    }

                    else if (Character.isWhitespace(ch)) {
                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                    }

                    else if (ch == '\\') {
                        if (i + 1 < input.length()) {
                            current.append(input.charAt(i + 1));
                            i++;
                        } else {
                            current.append(ch);
                        }
                    }

                    else {
                        current.append(ch);
                    }
                    break;

                case IN_SINGLE_QUOTE:
                    if (ch == '\'') {
                        state = State.NORMAL;
                    } else {
                        current.append(ch);
                    }
                    break;

                case IN_DOUBLE_QUOTE:
                    if (ch == '"') {
                        state = State.NORMAL;
                    } else if (ch == '\\') {
                        if (i + 1 < input.length()) {
                            char next = input.charAt(i + 1);

                            if (next == '"' || next == '\\') {
                                current.append(next);
                                i++;
                            } else {
                                current.append(ch);
                                current.append(next);
                                i++;
                            }
                        } else {
                            current.append(ch);
                        }
                    } else {
                        current.append(ch);
                    }
                    break;
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }

    static String handleTabCompletion(String input) {
        String completed = trie.autocompleteUnique(input);

        if (completed != null) {
            return completed + " "; // must add trailing space
        }

        return input; // no unique match → unchanged
    }

    // --------- MAIN LOOP ---------
    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);

        if (currentDirectory == null) {
            currentDirectory = Path.of(".").toAbsolutePath().normalize();
        }

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();

            // Simulate TAB press: tester sends a literal '\t'
            // Detect TAB key (ASCII 9)
            if (input.indexOf('\t') != -1) {
               System.out.print("hi");
                // Remove all tab characters
                input = input.replace("\t", "");

                String completed = handleTabCompletion(input);

                // Print completed line exactly as expected
                System.out.println("$ " + completed);

                continue;
            }

            if (input.trim().isEmpty()) {
                continue;
            }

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
                    } else if (inputParts[1].startsWith("~")) {
                        String relativePath = inputParts[1].substring(1);
                        newDirectory = Path.of(home, relativePath).normalize();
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
                        String[] paths = (path == null) ? new String[0] : path.split(File.pathSeparator);

                        boolean found = false;
                        for (String s : paths) {
                            File file = new File(s, com1);
                            if (file.exists() && file.canExecute()) {
                                System.out.println(com1 + " is " + file.getAbsolutePath());
                                found = true;
                                break;
                            }
                        }

                        if (!found) {
                            System.out.println(com1 + ": not found");
                        }
                    }
                    break;

                default:
                    executeWithRedirection(inputParts, currentDirectory);
                    break;
            }
        }
    }
}
