import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;

public class ExternalCommandExecutor {

    public static void execute(String[] tokens, Path currentDirectory) {
        try {
            int outIndex = -1, errIndex = -1;

            for (int i = 0; i < tokens.length; i++) {
                if (tokens[i].matches("(>|1>|>>|1>>)"))
                    outIndex = i;
                else if (tokens[i].matches("(2>|2>>)"))
                    errIndex = i;
            }

            int cutIndex = (outIndex != -1 && errIndex != -1)
                    ? Math.min(outIndex, errIndex)
                    : Math.max(outIndex, errIndex);

            String[] cmd = (cutIndex == -1) ? tokens : Arrays.copyOfRange(tokens, 0, cutIndex);

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(currentDirectory.toFile());

            if (outIndex != -1) {
                File f = new File(tokens[outIndex + 1]);
                pb.redirectOutput(tokens[outIndex].endsWith(">>")
                        ? ProcessBuilder.Redirect.appendTo(f)
                        : ProcessBuilder.Redirect.to(f));
            } else
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);

            if (errIndex != -1) {
                File f = new File(tokens[errIndex + 1]);
                pb.redirectError(tokens[errIndex].endsWith(">>")
                        ? ProcessBuilder.Redirect.appendTo(f)
                        : ProcessBuilder.Redirect.to(f));
            } else
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);

            pb.start().waitFor();

        } catch (Exception e) {
            System.out.println(tokens[0] + ": command not found");
        }
    }
}
