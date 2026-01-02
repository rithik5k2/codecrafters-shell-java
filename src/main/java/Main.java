import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Scanner;

public class Main {
    static HashSet<String> hs = new HashSet<>();
    static {
        hs.add("echo");
        hs.add("exit");
        hs.add("type");
        hs.add("pwd");
    }

    private static void echo(String arg) {
        System.out.println(arg);
    }

    private static void checkExecutable(String input) {
        String inputParts[] = input.split(" ");
        String systempath = System.getenv("PATH");
        String path[] = (systempath != null) ? systempath.split(File.pathSeparator) : new String[0];
        try {
            for (String s : path) {
                File dir = new File(s);
                File file = new File(dir, inputParts[0]);
                if (file.exists() && file.canExecute()) {
                    ProcessBuilder pb = new ProcessBuilder(inputParts);
                    pb.inheritIO().start().waitFor();
                    return;
                }
            }
        } catch (Exception e) {
            System.out.println(inputParts[0] + ": command not found");
            return;
        }
        System.out.println(inputParts[0] + ": command not found");
    }

    public static void main(String[] args) throws Exception {
        System.out.print("$ ");
        Scanner scanner = new Scanner(System.in);
        String input = scanner.nextLine();

        if (input.trim().isEmpty()) {
            main(new String[0]);
            return;
        }

        String[] inputParts = input.split(" ");
        String command = inputParts[0];

        switch (command) {
            case "exit":
                System.exit(0);
                break;

            case "echo":
                if (inputParts.length > 1) {
                    echo(input.substring(command.length() + 1));
                }
                break;
            case "pwd":
                System.out.println(System.getProperty("user.dir"));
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

        main(new String[0]);
    }

}
