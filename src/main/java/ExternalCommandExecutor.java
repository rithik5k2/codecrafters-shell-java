import java.io.*;
import java.nio.file.Path;
import java.util.*;

public class ExternalCommandExecutor {

    private static final Set<String> BUILTINS =
            Set.of("echo", "type", "pwd", "cd", "exit");

    /* ======================================================
       NORMAL EXECUTION (WITH REDIRECTION SUPPORT)
       ====================================================== */
    public static void execute(String[] tokens, Path currentDirectory) {
        try {
            List<String> cmd = new ArrayList<>();

            File stdoutFile = null;
            File stderrFile = null;
            boolean stdoutAppend = false;
            boolean stderrAppend = false;

            for (int i = 0; i < tokens.length; i++) {
                switch (tokens[i]) {
                    case ">":
                    case "1>":
                        stdoutFile = new File(tokens[++i]);
                        stdoutAppend = false;
                        break;

                    case ">>":
                    case "1>>":
                        stdoutFile = new File(tokens[++i]);
                        stdoutAppend = true;
                        break;

                    case "2>":
                        stderrFile = new File(tokens[++i]);
                        stderrAppend = false;
                        break;

                    case "2>>":
                        stderrFile = new File(tokens[++i]);
                        stderrAppend = true;
                        break;

                    default:
                        cmd.add(tokens[i]);
                }
            }

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(currentDirectory.toFile());

            // stdout
            if (stdoutFile != null) {
                pb.redirectOutput(stdoutAppend
                        ? ProcessBuilder.Redirect.appendTo(stdoutFile)
                        : ProcessBuilder.Redirect.to(stdoutFile));
            } else {
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            }

            // stderr
            if (stderrFile != null) {
                pb.redirectError(stderrAppend
                        ? ProcessBuilder.Redirect.appendTo(stderrFile)
                        : ProcessBuilder.Redirect.to(stderrFile));
            } else {
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            pb.start().waitFor();

        } catch (Exception e) {
            System.out.println(tokens[0] + ": command not found");
        }
    }

    /* ======================================================
       PIPELINE ENTRY
       ====================================================== */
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

            boolean hasBuiltin =
                    commands.stream().anyMatch(c -> BUILTINS.contains(c[0]));

            /* ---------- FAST PATH: NO BUILTINS ---------- */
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

            /* ---------- BUILTIN PIPELINE ---------- */
            runThreadedPipeline(commands, currentDirectory);

        } catch (Exception e) {
            System.out.println("command not found");
        }
    }

    /* ======================================================
       THREADED PIPELINE (BUILTIN SAFE)
       ====================================================== */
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
                Process p = null;
                try {
                    if (builtin) {
                        runBuiltin(cmd, out);

                        // Drain upstream (IMPORTANT for ls | type)
                        if (idx != 0) {
                            byte[] buf = new byte[8192];
                            while (in.read(buf) != -1) {}
                        }

                    } else {
                        ProcessBuilder pb = new ProcessBuilder(cmd);
                        pb.directory(currentDirectory.toFile());
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        p = pb.start();

                        // stdin
                        if (idx != 0) {
                            try (OutputStream pin = p.getOutputStream()) {
                                byte[] buf = new byte[8192];
                                int r;
                                while ((r = in.read(buf)) != -1) {
                                    pin.write(buf, 0, r);
                                    pin.flush();
                                }
                            }
                        } else {
                            p.getOutputStream().close();
                        }

                        // stdout
                        try (InputStream pout = p.getInputStream()) {
                            byte[] buf = new byte[8192];
                            int r;
                            while ((r = pout.read(buf)) != -1) {
                                out.write(buf, 0, r);
                                out.flush();
                            }
                        }

                        p.waitFor();
                    }

                    if (idx < n - 1) out.close();

                } catch (Exception ignored) {
                    if (p != null) p.destroy();
                }
            }));
        }

        for (Thread t : threads) t.start();
        for (Thread t : threads) t.join();
    }

    /* ======================================================
       BUILTIN EXECUTION (PIPELINE SAFE)
       ====================================================== */
    private static void runBuiltin(String[] cmd, OutputStream out) {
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
        w.flush();
    }
}
