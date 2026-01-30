import java.util.Arrays;

public class EchoExecutor {

    public static void execute(String[] tokens) {
        int redirectIndex = -1;
        String operator = null;

        for (int i = 0; i < tokens.length; i++) {
            if (tokens[i].matches("(>|1>|>>|1>>|2>|2>>)")) {
                redirectIndex = i;
                operator = tokens[i];
                break;
            }
        }

        if (redirectIndex == -1) {
            if (tokens.length <= 1) System.out.println();
            else System.out.println(String.join(" ", Arrays.copyOfRange(tokens, 1, tokens.length)));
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

            if (isStderr) System.out.println(content);

        } catch (Exception e) {
            System.out.println("echo: error writing file");
        }
    }
}
