import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Scanner;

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

    // --------- ECHO (single-quote aware) ---------
    private static void echo(String arg) {
        System.out.println(arg);
    }

    // --------- EXECUTE EXTERNAL COMMANDS ---------
    private static void checkExecutable(String input) {
        String[] inputParts = tokenizeInput(input);

        try {
            ProcessBuilder pb = new ProcessBuilder(inputParts);
            pb.directory(currentDirectory.toFile());
            pb.inheritIO().start().waitFor();
        } catch (Exception e) {
            System.out.println(inputParts[0] + ": command not found");
        }
    }

    // --------- SINGLE-QUOTE TOKENIZER ---------
    enum State {
        NORMAL,
        IN_SINGLE_QUOTE,
        IN_DOUBLE_QUOTE,
        AFTER_BACKSLASH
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
                    } else if (Character.isWhitespace(ch)) {
                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                    } else if (ch == '\\') {
                        if (i + 1 < input.length()) {
                            char next = input.charAt(i + 1);
                            current.append(next); // \x → x
                            i++; // consume next char
                        } else {
                            current.append(ch); // backslash at end → keep it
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
                                current.append(next); // \" → " \\ → \
                                i++; // consume next char
                            } else {
                                current.append(ch); // keep backslash
                                current.append(next); // keep next char
                                i++; // consume next char
                            }
                        } else {
                            current.append(ch); // backslash at end → keep it
                        }
                    } else {
                        current.append(ch);
                    }
                    break;
            }
        }

        if (current.length() > 0)

        {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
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

            if (input.trim().isEmpty()) {
                continue;
            }

            String[] inputParts = tokenizeInput(input);
            String command = inputParts[0];

            switch (command) {
                case "exit":
                    System.exit(0);

                case "echo":
                    echo(String.join(" ", Arrays.copyOfRange(inputParts, 1, inputParts.length)));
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
                    checkExecutable(input);
                    break;
            }
        }
    }
}
