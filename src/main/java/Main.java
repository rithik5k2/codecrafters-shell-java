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
        if(input.equals("exit")) {
            System.exit(0);
        }
        else if(input.split(" ")[0].equals("echo")) {
            echo(input.split(" ", 2)[1]);
        }
        else{
        System.out.println(input+": command not found");
        }
        main(new String[0]);
    }
}
