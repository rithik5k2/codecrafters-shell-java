import java.io.*;
import java.nio.file.Path;
import java.util.Arrays;

public class ExternalCommandExecutor {

    // ---------------- NORMAL EXECUTION ----------------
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

            String[] cmd = (cutIndex == -1)
                    ? tokens
                    : Arrays.copyOfRange(tokens, 0, cutIndex);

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

    // ---------------- PIPELINE EXECUTION ----------------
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

            boolean leftBuiltin = Main.hs.contains(leftCmd[0]);
            boolean rightBuiltin = Main.hs.contains(rightCmd[0]);

            PipedOutputStream pipeOut = new PipedOutputStream();
            PipedInputStream pipeIn = new PipedInputStream(pipeOut);

            Thread leftThread;
            Thread rightThread;

            // ---------- LEFT SIDE ----------
            if (leftBuiltin) {
                leftThread = new Thread(() -> {
                    try {
                        Main.runBuiltin(leftCmd, System.in, pipeOut);
                        pipeOut.close();
                    } catch (Exception ignored) {}
                });
            } else {
                leftThread = new Thread(() -> {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(leftCmd);
                        pb.directory(currentDirectory.toFile());
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                        Process p = pb.start();
                        try (InputStream in = p.getInputStream()) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = in.read(buf)) != -1) {
                                pipeOut.write(buf, 0, n);
                                pipeOut.flush();
                            }
                        }
                        pipeOut.close();
                        p.waitFor();
                    } catch (Exception ignored) {}
                });
            }

            // ---------- RIGHT SIDE ----------
            if (rightBuiltin) {
                rightThread = new Thread(() -> {
                    try {
                        // Run builtin FIRST
                        Main.runBuiltin(rightCmd, pipeIn, System.out);

                        // Drain remaining input so left side can finish
                        byte[] buf = new byte[8192];
                        while (pipeIn.read(buf) != -1) {}

                        pipeIn.close();
                    } catch (Exception ignored) {}
                });
            } else {
                rightThread = new Thread(() -> {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(rightCmd);
                        pb.directory(currentDirectory.toFile());
                        pb.redirectInput(ProcessBuilder.Redirect.PIPE);
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                        Process p = pb.start();
                        try (OutputStream out = p.getOutputStream()) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = pipeIn.read(buf)) != -1) {
                                out.write(buf, 0, n);
                                out.flush();
                            }
                        }
                        pipeIn.close();
                        p.waitFor();
                    } catch (Exception ignored) {}
                });
            }

            leftThread.start();
            rightThread.start();

            leftThread.join();
            rightThread.join();

        } catch (Exception e) {
            System.out.println("command not found");
        }
    }
}
