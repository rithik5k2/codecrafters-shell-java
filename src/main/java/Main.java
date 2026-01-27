import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;

import org.jline.reader.*;
import org.jline.reader.impl.DefaultParser;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

public class Main {

    static HashSet<String> hs = new HashSet<>();
    static Path currentDirectory;

    static {
        hs.add("echo");
        hs.add("exit");
        hs.add("type");
        hs.add("pwd");
        hs.add("cd");
    }

    // ------------------ COMPLETER ------------------
    static class BuiltinCompleter implements Completer {
        @Override
        public void complete(LineReader reader, ParsedLine line, java.util.List<Candidate> candidates) {
            String word = line.word();
            for (String cmd : hs) {
                if (cmd.startsWith(word)) {
                    candidates.add(new Candidate(cmd));
                }
            }
        }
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

        if (redirectIndex == -1)

        {
            if (tokens.length <= 1) {
                System.out.println();
            } else {
                System.out.println(String.join(" ", Arrays.copyOfRange(tokens, 1, tokens.length)));
            }
            return;
        }

        if (redirectIndex + 1 >= tokens.length) {
            System.out.println("syntax error: no file after " + operator);
            return;
        }

        String content = String.join(" ", Arrays.copyOfRange(tokens, 1, redirectIndex));
        String file = tokens[redirectIndex + 1];

        try {
            boolean append = operator.endsWith(">>");
            boolean isStderr = operator.startsWith("2");

            java.io.FileWriter fw = new java.io.FileWriter(file, append);

            if (!isStderr) {
                fw.write(content);
                fw.write(System.lineSeparator());
            }

            fw.close();

            if (isStderr) {
                System.out.println(content);
            }

        } catch (Exception e) {
            System.out.println("echo: error writing file");
        }
    }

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

            String[] commandTokens = (cutIndex == -1)
                    ? tokens
                    : Arrays.copyOfRange(tokens, 0, cutIndex);

            File resolved = null;
            File local = currentDirectory.resolve(commandTokens[0]).toFile();

            if (local.exists() && local.canExecute()) {
                resolved = local;
            }

            if (resolved == null) {
                String path = System.getenv("PATH");
                if (path != null) {
                    for (String dir : path.split(File.pathSeparator)) {
                        File f = new File(dir, commandTokens[0]);
                        if (f.exists() && f.canExecute()) {
                            resolved = f;
                            break;
                        }
                    }
                }
            }

            String execPath = commandTokens[0];

            if (resolved != null) {
                execPath = resolved.getAbsolutePath();
            }

            // build argv with ORIGINAL argv[0]
            String[] argv = commandTokens.clone();
            argv[0] = execPath;

            ProcessBuilder pb = new ProcessBuilder(argv);

            pb.directory(currentDirectory.toFile());
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);

            if (outIndex != -1) {
                File outFile = new File(tokens[outIndex + 1]);
                if (tokens[outIndex].endsWith(">>")) {
                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outFile));
                } else {
                    pb.redirectOutput(outFile);
                }
            }

            if (errIndex != -1) {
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

    enum State {
        NORMAL,
        IN_SINGLE_QUOTE,
        IN_DOUBLE_QUOTE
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

                    else if (ch == '1' && i + 1 < input.length()
                            && input.charAt(i + 1) == '>') {

                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                        tokens.add("1>");
                        i++;
                    }

                    else if (ch == '>' && i + 1 < input.length()
                            && input.charAt(i + 1) == '>') {

                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                        tokens.add(">>");
                        i++;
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
                    } else if (ch == '2' && i + 1 < input.length()
                            && input.charAt(i + 1) == '>') {

                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                        tokens.add("2>");
                        i++;
                    }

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

                            if (next == '"' || next == '\\' || next == '$' || next == '`') {
                                // valid escapes in double quotes
                                current.append(next);
                                i++;
                            } else {
                                // keep backslash literally (e.g. \')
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

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }
    // ----------- ECHO-SPECIFIC TOKENIZER (NO SIDE EFFECTS) -----------

    static String[] tokenizeEcho(String input) {
        State state = State.NORMAL;
        StringBuilder current = new StringBuilder();
        java.util.List<String> tokens = new java.util.ArrayList<>();

        // echo is always first token
        tokens.add("echo");

        int i = 4; // skip "echo"
        while (i < input.length() && Character.isWhitespace(input.charAt(i))) {
            i++;
        }

        for (; i < input.length(); i++) {
            char ch = input.charAt(i);

            switch (state) {
                case NORMAL:
                    if (ch == '\'') {
                        state = State.IN_SINGLE_QUOTE;
                    } else if (ch == '"') {
                        state = State.IN_DOUBLE_QUOTE;
                    }

                    else if (ch == '1' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                        flushEcho(tokens, current);
                        if (i + 2 < input.length() && input.charAt(i + 2) == '>') {
                            tokens.add("1>>");
                            i += 2;
                        } else {
                            tokens.add("1>");
                            i++;
                        }
                    }

                    else if (ch == '2' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                        flushEcho(tokens, current);
                        if (i + 2 < input.length() && input.charAt(i + 2) == '>') {
                            tokens.add("2>>");
                            i += 2;
                        } else {
                            tokens.add("2>");
                            i++;
                        }
                    }

                    else if (ch == '>') {
                        flushEcho(tokens, current);
                        if (i + 1 < input.length() && input.charAt(i + 1) == '>') {
                            tokens.add(">>");
                            i++;
                        } else {
                            tokens.add(">");
                        }
                    }

                    else if (Character.isWhitespace(ch)) {
                        flushEcho(tokens, current);
                    }

                    else if (ch == '\\' && i + 1 < input.length()) {
                        current.append(input.charAt(++i));
                    }

                    else {
                        current.append(ch);
                    }
                    break;

                case IN_SINGLE_QUOTE:
                    if (ch == '\'')
                        state = State.NORMAL;
                    else
                        current.append(ch);
                    break;

                case IN_DOUBLE_QUOTE:
                    if (ch == '"')
                        state = State.NORMAL;
                    else if (ch == '\\' && i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        if (next == '"' || next == '\\' || next == '$' || next == '`') {
                            current.append(next);
                            i++;
                        } else {
                            // preserve backslash (for \')
                            current.append('\\');
                        }

                    } else {
                        current.append(ch);
                    }
                    break;
            }
        }

        flushEcho(tokens, current);
        return tokens.toArray(new String[0]);
    }

    static void flushEcho(java.util.List<String> tokens, StringBuilder current) {
        if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
        }
    }

    public static void main(String[] args) throws Exception {

        Terminal terminal = TerminalBuilder.builder().system(true).build();

        DefaultParser parser = new DefaultParser();
        parser.setEscapeChars(new char[0]); // critical for quotes

        LineReader reader = LineReaderBuilder.builder()
                .terminal(terminal)
                .parser(parser)
                .completer(new BuiltinCompleter())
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

            if (input.trim().isEmpty()) {
                continue;
            }

            String[] inputParts = tokenizeInput(input);
            String command = inputParts[0];

            switch (command) {
                case "exit":
                    System.exit(0);

                case "echo":
                    String[] echoParts = tokenizeEcho(input);
                    executeEchoWithRedirection(echoParts);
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
                        newDirectory = Path.of(home, inputParts[1].substring(1));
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
