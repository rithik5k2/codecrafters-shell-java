import java.io.*;
import java.nio.file.Path;
import java.util.*;

public class ExternalCommandExecutor {

    // ---------------- BUILTINS ----------------
    private static final Set<String> BUILTINS = Set.of("echo", "type", "pwd", "cd", "exit");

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
            // ---- Split pipeline ----
            List<String[]> commands = new ArrayList<>();
            List<String> current = new ArrayList<>();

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

            // ---- Pipes ----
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
                final boolean isBuiltin = BUILTINS.contains(cmd[0]);

                InputStream in = (idx == 0) ? System.in : inputs[idx - 1];
                OutputStream out = (idx == n - 1) ? System.out : outputs[idx];

                threads[idx] = new Thread(() -> {
                    Process p = null;
                    try {
                        if (isBuiltin) {
                            runBuiltin(cmd, in, out);

                            // Drain input so upstream can terminate
                            if (idx != 0) {
                                byte[] buf = new byte[8192];
                                while (in.read(buf) != -1) {
                                }
                            }

                        } else {
                            ProcessBuilder pb = new ProcessBuilder(cmd);
                            pb.directory(currentDirectory.toFile());
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                            p = pb.start();

                            // stdin
                            if (idx != 0) {
                                try (OutputStream procIn = p.getOutputStream()) {
                                    byte[] buf = new byte[8192];
                                    int r;
                                    while ((r = in.read(buf)) != -1) {
                                        try {
                                            procIn.write(buf, 0, r);
                                            procIn.flush();
                                        } catch (IOException brokenPipe) {
                                            // downstream (head) exited
                                            p.destroy(); // 🔑 KILL tail -f
                                            break;
                                        }
                                    }

                                }
                            }

                            // stdout
                            try (InputStream procOut = p.getInputStream()) {
                                byte[] buf = new byte[8192];
                                int r;
                                while ((r = procOut.read(buf)) != -1) {
                                    try {
                                        out.write(buf, 0, r);
                                        out.flush();
                                    } catch (IOException brokenPipe) {
                                        // downstream exited (head)
                                        if (p != null)
                                            p.destroy();
                                        break;
                                    }
                                }
                            }

                            p.waitFor();
                        }

                        if (idx < n - 1)
                            out.close();

                    } catch (Exception ignored) {
                    }
                });
            }

            for (Thread t : threads)
                t.start();
            for (Thread t : threads)
                t.join();

        } catch (Exception e) {
            System.out.println("command not found");
        }
    }

    // ---------------- BUILTIN EXECUTION ----------------
    private static void runBuiltin(
            String[] cmd,
            InputStream in,
            OutputStream out) throws Exception {

        PrintWriter writer = new PrintWriter(out, true);

        switch (cmd[0]) {

            case "echo":
                if (cmd.length > 1) {
                    writer.println(String.join(" ",
                            Arrays.copyOfRange(cmd, 1, cmd.length)));
                } else {
                    writer.println();
                }
                break;

            case "type":
                if (cmd.length < 2)
                    return;

                String target = cmd[1];
                if (BUILTINS.contains(target)) {
                    writer.println(target + " is a shell builtin");
                } else {
                    String path = System.getenv("PATH");
                    boolean found = false;

                    if (path != null) {
                        for (String p : path.split(File.pathSeparator)) {
                            File f = new File(p, target);
                            if (f.exists() && f.canExecute()) {
                                writer.println(target + " is " + f.getAbsolutePath());
                                found = true;
                                break;
                            }
                        }
                    }

                    if (!found) {
                        writer.println(target + ": not found");
                    }
                }
                break;
        }
    }
}
