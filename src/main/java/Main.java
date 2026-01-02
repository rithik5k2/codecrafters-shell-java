import java.io.File;
import java.util.HashSet;
import java.util.Scanner;

public class Main {
    static HashSet<String> hs = new HashSet<>();
    static {
        hs.add("echo");
        hs.add("exit");
        hs.add("type");
    }

    private static void echo(String arg) {
        System.out.println(arg);
    }

    public static void main(String[] args) throws Exception {
        System.out.print("$ ");
        Scanner scanner = new Scanner(System.in);
        String input = scanner.nextLine();
        String command = input.split(" ")[0];
        switch (command) {
            case "exit":
                System.exit(0);
                break;
            case "echo":
                echo(input.split(" ", 2)[1]);
                break;
            case "type":
                String com1 = input.split(" ")[1];

                if (hs.contains(com1)) {
                    System.out.println(com1 + " is a shell builtin");
                } else {
                    String path = System.getenv("PATH");
                    String[] paths = (path == null) ? new String[0] : path.split(File.pathSeparator);

                    boolean found = false;

                    for (String s : paths) {
                        File dir = new File(s);
                        File file = new File(dir, com1);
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
                System.out.println(command + ": command not found");
                break;
        }
        main(new String[0]);
    }
}
