import java.io.*;
import java.nio.file.Path;
import java.util.*;

public class ExternalCommandExecutor {

    private static final Set<String> BUILTINS = Set.of("echo", "type", "pwd", "cd", "exit");

    // ================= NORMAL EXECUTION =================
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

    // ================= PIPELINE ENTRY =================
    public static void executePipeline(String[] tokens, Path currentDirectory) {
        try {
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

            boolean hasBuiltin = commands.stream().anyMatch(c -> BUILTINS.contains(c[0]));

            // 🟢 FAST PATH: no builtins → OS pipeline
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

                List<Process> ps = ProcessBuilder.startPipeline(builders);
                ps.get(ps.size() - 1).waitFor();
                return;
            }

            // 🟡 BUILTINS PRESENT
            runThreadedPipeline(commands, currentDirectory);

        } catch (Exception e) {
            System.out.println("command not found");
        }
    }

    // ================= THREADED PIPELINE =================
    private static void runThreadedPipeline(
            List<String[]> commands,
            Path currentDirectory) throws Exception {

        int n = commands.size();

        PipedInputStream[] ins = new PipedInputStream[n - 1];
        PipedOutputStream[] outs = new PipedOutputStream[n - 1];

        for (int i = 0; i < n - 1; i++) {
            outs[i] = new PipedOutputStream();
            ins[i] = new PipedInputStream(outs[i]);
        }

        List<Thread> threads = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            final int idx = i;
            final String[] cmd = commands.get(i);
            final boolean builtin = BUILTINS.contains(cmd[0]);

            InputStream in = (idx == 0) ? System.in : ins[idx - 1];
            OutputStream out = (idx == n - 1) ? System.out : outs[idx];

            threads.add(new Thread(() -> {
                final Process[] p = new Process[1];

                try {
                    if (builtin) {
                        runBuiltin(cmd, in, out);
                        out.flush();

                        // drain upstream so it can terminate
                        if (idx != 0) {
                            byte[] buf = new byte[8192];
                            while (in.read(buf) != -1) {
                            }
                        }

                    } else {
                        ProcessBuilder pb = new ProcessBuilder(cmd);
                        pb.directory(currentDirectory.toFile());
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        p[0] = pb.start();

                        // ⭐ FIX: first command must NOT read System.in
                        if (idx != 0) {
                            Thread tIn = new Thread(() -> {
                                try (OutputStream pin = p[0].getOutputStream()) {
                                    byte[] buf = new byte[8192];
                                    int r;
                                    while ((r = in.read(buf)) != -1) {
                                        try {
                                            pin.write(buf, 0, r);
                                            pin.flush();
                                        } catch (IOException e) {
                                            p[0].destroy();
                                            break;
                                        }
                                    }
                                } catch (Exception ignored) {
                                }
                            });
                            tIn.start();
                            tIn.join();
                        } else {
                            // close stdin for first process
                            p[0].getOutputStream().close();
                        }

                        Thread tOut = new Thread(() -> {
                            try (InputStream pout = p[0].getInputStream()) {
                                byte[] buf = new byte[8192];
                                int r;
                                while ((r = pout.read(buf)) != -1) {
                                    try {
                                        out.write(buf, 0, r);
                                        out.flush();
                                    } catch (IOException e) {
                                        p[0].destroy();
                                        break;
                                    }
                                }
                            } catch (Exception ignored) {
                            }
                        });

                        tOut.start();
                        tOut.join();
                        p[0].waitFor();
                    }

                    if (idx < n - 1)
                        out.close();

                } catch (Exception ignored) {
                    if (p[0] != null)
                        p[0].destroy();
                }
            }));
        }

        for (Thread t : threads)
            t.start();
        for (Thread t : threads)
            t.join();
    }

    // ================= BUILTIN EXECUTION =================
    private static void runBuiltin(
            String[] cmd,
            InputStream in,
            OutputStream out) {

        PrintWriter w = new PrintWriter(out, true);

        switch (cmd[0]) {
            case "echo":
                if (cmd.length > 1)
                    w.println(String.join(" ",
                            Arrays.copyOfRange(cmd, 1, cmd.length)));
                else
                    w.println();
                break;

            case "type":
                if (cmd.length < 2)
                    return;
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
        w.flush();
    }
}
