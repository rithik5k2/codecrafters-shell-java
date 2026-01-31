import java.io.*;
import java.nio.file.Path;
import java.util.*;

public class ExternalCommandExecutor {

    private static final Set<String> BUILTINS =
            Set.of("echo", "type", "pwd", "cd", "exit");

    // ---------------- NORMAL EXECUTION ----------------
    public static void execute(String[] tokens, Path currentDirectory) {
        try {
            ProcessBuilder pb = new ProcessBuilder(tokens);
            pb.directory(currentDirectory.toFile());
            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            pb.start().waitFor();
        } catch (Exception e) {
            System.out.println(tokens[0] + ": command not found");
        }
    }

    // ---------------- PIPELINE ENTRY ----------------
    public static void executePipeline(String[] tokens, Path currentDirectory) {

        try {
            // ---- Split pipeline ----
            List<String[]> commands = new ArrayList<>();
            List<String> cur = new ArrayList<>();

            for (String t : tokens) {
                if (t.equals("|")) {
                    commands.add(cur.toArray(new String[0]));
                    cur.clear();
                } else {
                    cur.add(t);
                }
            }
            commands.add(cur.toArray(new String[0]));

            // ---- Check for builtins ----
            boolean hasBuiltin = commands.stream()
                    .anyMatch(c -> BUILTINS.contains(c[0]));

            // 🟢 NO BUILTINS → OS PIPELINE
            if (!hasBuiltin) {
                List<ProcessBuilder> builders = new ArrayList<>();

                for (String[] cmd : commands) {
                    ProcessBuilder pb = new ProcessBuilder(cmd);
                    pb.directory(currentDirectory.toFile());
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    builders.add(pb);
                }

                builders.get(0).redirectInput(ProcessBuilder.Redirect.INHERIT);
                builders.get(builders.size() - 1)
                        .redirectOutput(ProcessBuilder.Redirect.INHERIT);

                List<Process> processes = ProcessBuilder.startPipeline(builders);
                processes.get(processes.size() - 1).waitFor();
                return;
            }

            // 🟡 BUILTIN PRESENT → THREADED PIPELINE
            runThreadedPipeline(commands, currentDirectory);

        } catch (Exception e) {
            System.out.println("command not found");
        }
    }

    // ---------------- THREADED PIPELINE (BUILTINS) ----------------
    private static void runThreadedPipeline(
            List<String[]> commands,
            Path currentDirectory) throws Exception {

        int n = commands.size();

        PipedInputStream[] inputs = new PipedInputStream[n - 1];
        PipedOutputStream[] outputs = new PipedOutputStream[n - 1];

        for (int i = 0; i < n - 1; i++) {
            outputs[i] = new PipedOutputStream();
            inputs[i] = new PipedInputStream(outputs[i]);
        }

        List<Thread> threads = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            final int idx = i;
            final String[] cmd = commands.get(i);
            final boolean builtin = BUILTINS.contains(cmd[0]);

            InputStream in = (idx == 0) ? System.in : inputs[idx - 1];
            OutputStream out = (idx == n - 1) ? System.out : outputs[idx];

            if (builtin) {
                threads.add(new Thread(() -> {
                    try {
                        runBuiltin(cmd, in, out);
                        if (idx < n - 1) out.close();
                    } catch (Exception ignored) {}
                }));
                continue;
            }

            threads.add(new Thread(() -> {
                Process p = null;
                try {
                    ProcessBuilder pb = new ProcessBuilder(cmd);
                    pb.directory(currentDirectory.toFile());
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    p = pb.start();

                    Process proc = p;

                    // stdin pump
                    Thread inThread = new Thread(() -> {
                        try (OutputStream pin = proc.getOutputStream()) {
                            byte[] buf = new byte[8192];
                            int r;
                            while ((r = in.read(buf)) != -1) {
                                try {
                                    pin.write(buf, 0, r);
                                    pin.flush();
                                } catch (IOException e) {
                                    proc.destroy();
                                    break;
                                }
                            }
                        } catch (Exception ignored) {}
                    });

                    // stdout pump
                    Thread outThread = new Thread(() -> {
                        try (InputStream pout = proc.getInputStream()) {
                            byte[] buf = new byte[8192];
                            int r;
                            while ((r = pout.read(buf)) != -1) {
                                try {
                                    out.write(buf, 0, r);
                                    out.flush();
                                } catch (IOException e) {
                                    proc.destroy();
                                    break;
                                }
                            }
                        } catch (Exception ignored) {}
                    });

                    inThread.start();
                    outThread.start();

                    inThread.join();
                    outThread.join();

                    proc.waitFor();
                    if (idx < n - 1) out.close();

                } catch (Exception ignored) {
                    if (p != null) p.destroy();
                }
            }));
        }

        for (Thread t : threads) t.start();
        for (Thread t : threads) t.join();
    }

    // ---------------- BUILTIN EXECUTION ----------------
    private static void runBuiltin(
            String[] cmd,
            InputStream in,
            OutputStream out) {

        PrintWriter w = new PrintWriter(out, true);

        switch (cmd[0]) {

            case "echo":
                if (cmd.length > 1)
                    w.println(String.join(" ", Arrays.copyOfRange(cmd, 1, cmd.length)));
                else
                    w.println();
                break;

            case "type":
                if (cmd.length < 2) return;

                String target = cmd[1];
                if (BUILTINS.contains(target)) {
                    w.println(target + " is a shell builtin");
                } else {
                    String path = System.getenv("PATH");
                    if (path != null) {
                        for (String p : path.split(File.pathSeparator)) {
                            File f = new File(p, target);
                            if (f.exists() && f.canExecute()) {
                                w.println(target + " is " + f.getAbsolutePath());
                                return;
                            }
                        }
                    }
                    w.println(target + ": not found");
                }
                break;
        }
    }
}
