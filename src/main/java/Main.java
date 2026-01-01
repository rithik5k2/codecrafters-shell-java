import java.util.Scanner;

public class Main {
    private static void echo(String arg) {
        System.out.println(arg);
    }
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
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

            default:
                System.out.println(command + ": command not found");    
                break;
        }
        main(new String[0]);
    }
}
