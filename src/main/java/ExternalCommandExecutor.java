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

    // ---------------- MULTI-STAGE PIPELINE ----------------
    public static void executePipeline(String[] tokens, Path currentDirectory) {
        try {
            // ---- split pipeline ----
            java.util.List<String[]> commands = new java.util.ArrayList<>();
            java.util.List<String> current = new java.util.ArrayList<>();

            for (String t : tokens) {
                if (t.equals("|")) {
                    commands.add(current.toArray(new String[0]));
                    current.clear();
                } else {
                    current.add(t);
                }
            }
            commands.add(current.toArray(new String[0]));

            int n = commands.size();

            // ---- pipes ----
            PipedInputStream[] inputs = new PipedInputStream[n - 1];
            PipedOutputStream[] outputs = new PipedOutputStream[n - 1];

            for (int i = 0; i < n - 1; i++) {
                outputs[i] = new PipedOutputStream();
                inputs[i] = new PipedInputStream(outputs[i]);
            }

            Thread[] threads = new Thread[n];

            for (int i = 0; i < n; i++) {
                final int idx = i;
                final String[] cmd = commands.get(i);
                final boolean isBuiltin = Main.hs.contains(cmd[0]);

                InputStream in = (idx == 0) ? System.in : inputs[idx - 1];
                OutputStream out = (idx == n - 1) ? System.out : outputs[idx];

                threads[idx] = new Thread(() -> {
                    Process p = null;
                    try {
                        if (isBuiltin) {
                            Main.runBuiltin(cmd, in, out);

                            // drain input so upstream can finish
                            if (idx != 0) {
                                byte[] buf = new byte[8192];
                                while (in.read(buf) != -1) {}
                            }

                        } else {
                            ProcessBuilder pb = new ProcessBuilder(cmd);
                            pb.directory(currentDirectory.toFile());
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                            p = pb.start();

                            // feed stdin ONLY if not first
                            if (idx != 0) {
                                try (OutputStream procIn = p.getOutputStream()) {
                                    byte[] buf = new byte[8192];
                                    int r;
                                    while ((r = in.read(buf)) != -1) {
                                        procIn.write(buf, 0, r);
                                        procIn.flush();
                                    }
                                }
                            }

                            // read stdout
                            try (InputStream procOut = p.getInputStream()) {
                                byte[] buf = new byte[8192];
                                int r;
                                while ((r = procOut.read(buf)) != -1) {
                                    try {
                                        out.write(buf, 0, r);
                                        out.flush();
                                    } catch (IOException brokenPipe) {
                                        // downstream exited (head)
                                        if (p != null) p.destroy();
                                        break;
                                    }
                                }
                            }

                            p.waitFor();
                        }

                        if (idx < n - 1) {
                            out.close();
                        }

                    } catch (Exception ignored) {}
                });
            }

            for (Thread t : threads) t.start();
            for (Thread t : threads) t.join();

        } catch (Exception e) {
            System.out.println("command not found");
        }
    }
}
