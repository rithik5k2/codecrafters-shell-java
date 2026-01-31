import java.io.*;
import java.nio.file.Path;
import java.util.Arrays;

public class ExternalCommandExecutor {

    // ---------------- NORMAL EXECUTION (UNCHANGED) ----------------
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
            } else {
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            }

            if (errIndex != -1) {
                File f = new File(tokens[errIndex + 1]);
                pb.redirectError(tokens[errIndex].endsWith(">>")
                        ? ProcessBuilder.Redirect.appendTo(f)
                        : ProcessBuilder.Redirect.to(f));
            } else {
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

            pb.start().waitFor();

        } catch (Exception e) {
            System.out.println(tokens[0] + ": command not found");
        }
    }

    // ---------------- PIPELINE EXECUTION (NEW) ----------------
    public static void executePipeline(String[] tokens, Path currentDirectory) {
        try {
            int pipeIndex = -1;
            for (int i = 0; i < tokens.length; i++) {
                if (tokens[i].equals("|")) {
                    pipeIndex = i;
                    break;
                }
            }

            String[] leftCmd = Arrays.copyOfRange(tokens, 0, pipeIndex);
            String[] rightCmd = Arrays.copyOfRange(tokens, pipeIndex + 1, tokens.length);

            ProcessBuilder pb1 = new ProcessBuilder(leftCmd);
            ProcessBuilder pb2 = new ProcessBuilder(rightCmd);

            pb1.directory(currentDirectory.toFile());
            pb2.directory(currentDirectory.toFile());

            pb1.redirectError(ProcessBuilder.Redirect.INHERIT);
            pb2.redirectError(ProcessBuilder.Redirect.INHERIT);
            pb2.redirectOutput(ProcessBuilder.Redirect.INHERIT);

            Process p1 = pb1.start();
            Process p2 = pb2.start();

            // 🔑 PIPE: stdout of p1 → stdin of p2 (STREAMING)
            Thread pipeThread = new Thread(() -> {
                try (InputStream in = p1.getInputStream();
                     OutputStream out = p2.getOutputStream()) {

                    byte[] buffer = new byte[8192];
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        out.write(buffer, 0, n);
                        out.flush();
                    }

                } catch (IOException ignored) {
                }
            });

            pipeThread.start();

            // Wait for right side of pipeline
            p2.waitFor();
            p1.destroy();

        } catch (Exception e) {
            System.out.println("command not found");
        }
    }
}
