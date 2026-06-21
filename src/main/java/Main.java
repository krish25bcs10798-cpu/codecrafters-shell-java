import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {

    private static String currentDirectory = System.getProperty("user.dir");

    static class BackgroundJob {
        int jobNumber;
        long pid;
        String command; 
        String status;
        Process process;

        BackgroundJob(int jobNumber, long pid, String command, String status, Process process) {
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.command = command;
            this.status = status;
            this.process = process;
        }
    }

    private static List<BackgroundJob> activeJobs = new ArrayList<>();

    private static void performAutomaticReaping() {
        boolean anyChanged = false;
        for (BackgroundJob job : activeJobs) {
            if (job.status.equals("Running") && !job.process.isAlive()) {
                job.status = "Done";
                anyChanged = true;
            }
        }

        if (!anyChanged) {
            return;
        }

        int totalJobs = activeJobs.size();
        for (int i = 0; i < totalJobs; i++) {
            BackgroundJob job = activeJobs.get(i);
            if (job.status.equals("Done")) {
                char marker = ' ';
                if (i == totalJobs - 1) {
                    marker = '+';
                } else if (i == totalJobs - 2) {
                    marker = '-';
                }

                String formattedStatus = String.format("%-24s", job.status);
                System.out.print("[" + job.jobNumber + "]" + marker + "  " 
                        + formattedStatus + job.command + System.lineSeparator());
            }
        }
        activeJobs.removeIf(job -> job.status.equals("Done"));
    }

    private static String findExecutable(String command) {
        if (command.startsWith("/") || command.contains("/")) {
            File file = command.startsWith("/") ? new File(command) : new File(currentDirectory, command);
            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
            return null;
        }

        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }

        String[] paths = pathEnv.split(File.pathSeparator);
        for (String dir : paths) {
            File file = new File(dir, command);
            if (file.exists() && file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }
        return null;
    }

    private static boolean isBuiltin(String command) {
        return command.equals("echo")
                || command.equals("exit")
                || command.equals("type")
                || command.equals("pwd")
                || command.equals("cd")
                || command.equals("jobs"); 
    }

    private static List<String> parseCommand(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\\' && !inSingleQuote) {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
                continue;
            }

            if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                continue;
            }

            if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                continue;
            }

            if (c == '&' && !inSingleQuote && !inDoubleQuote) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                tokens.add("&");
                continue;
            }

            if (c == '|' && !inSingleQuote && !inDoubleQuote) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                tokens.add("|");
                continue;
            }

            if (c == '>' && !inSingleQuote && !inDoubleQuote) {
                boolean append = (i + 1 < input.length() && input.charAt(i + 1) == '>');
                if (append) {
                    i++;
                }

                String operator = append ? ">>" : ">";

                if (current.length() > 0) {
                    String prefix = current.toString();
                    if (prefix.equals("1") || prefix.equals("2")) {
                        tokens.add(prefix + operator);
                    } else {
                        tokens.add(prefix);
                        tokens.add(operator);
                    }
                    current.setLength(0);
                } else {
                    tokens.add(operator);
                }
                continue;
            }

            if (Character.isWhitespace(c) && !inSingleQuote && !inDoubleQuote) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    private static OutputStream createOutputStream(String fileName, boolean append) throws Exception {
        if (append) {
            return Files.newOutputStream(Path.of(fileName), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } else {
            return Files.newOutputStream(Path.of(fileName), StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        }
    }

    private static void executeSingleCommand(List<String> commandParts, InputStream in, OutputStream out, OutputStream errOut, boolean isBackground) throws Exception {
        String commandName = commandParts.get(0);
        PrintStream writer = new PrintStream(out, true);
        PrintStream errWriter = new PrintStream(errOut, true);

        if (commandName.equals("exit")) {
            System.exit(0);
        }

        if (commandName.equals("jobs")) {
            for (BackgroundJob job : activeJobs) {
                if (job.status.equals("Running") && !job.process.isAlive()) {
                    job.status = "Done";
                }
            }
            StringBuilder jobsOutput = new StringBuilder();
            int totalJobs = activeJobs.size();
            for (int i = 0; i < totalJobs; i++) {
                BackgroundJob job = activeJobs.get(i);
                char marker = ' ';
                if (i == totalJobs - 1) marker = '+';
                else if (i == totalJobs - 2) marker = '-';

                String formattedStatus = String.format("%-24s", job.status);
                String displayCommand = job.command;
                if (job.status.equals("Running")) {
                    displayCommand += " &";
                }
                jobsOutput.append("[").append(job.jobNumber).append("]")
                          .append(marker).append("  ")
                          .append(formattedStatus)
                          .append(displayCommand)
                          .append(System.lineSeparator());
            }
            activeJobs.removeIf(job -> job.status.equals("Done"));
            writer.print(jobsOutput.toString());
            return;
        }

        if (commandName.equals("pwd")) {
            writer.print(currentDirectory + System.lineSeparator());
            return;
        }

        if (commandName.equals("cd")) {
            if (commandParts.size() < 2) return;
            String path = commandParts.get(1);
            File dir = path.equals("~") ? new File(System.getenv("HOME")) : 
                       (path.startsWith("/") ? new File(path) : new File(currentDirectory, path));

            if (dir.exists() && dir.isDirectory()) {
                currentDirectory = dir.getCanonicalPath();
            } else {
                errWriter.print("cd: " + path + ": No such file or directory" + System.lineSeparator());
            }
            return;
        }

        if (commandName.equals("echo")) {
            StringBuilder output = new StringBuilder();
            for (int i = 1; i < commandParts.size(); i++) {
                if (i > 1) output.append(" ");
                output.append(commandParts.get(i));
            }
            output.append(System.lineSeparator());
            writer.print(output.toString());
            return;
        }

        if (commandName.equals("type")) {
            if (commandParts.size() < 2) return;
            String command = commandParts.get(1);
            String result;
            if (isBuiltin(command)) {
                result = command + " is a shell builtin";
            } else {
                String exePath = findExecutable(command);
                result = (exePath != null) ? command + " is " + exePath : command + ": not found";
            }
            writer.print(result + System.lineSeparator());
            return;
        }

        String executable = findExecutable(commandName);
        if (executable != null) {
            ProcessBuilder pb = new ProcessBuilder(commandParts);
            pb.directory(new File(currentDirectory));
            
            if (in == System.in) {
                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            } else {
                pb.redirectInput(ProcessBuilder.Redirect.PIPE);
            }

            if (out == System.out) {
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            } else {
                pb.redirectOutput(ProcessBuilder.Redirect.PIPE);
            }

            if (errOut == System.err) {
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            } else {
                pb.redirectError(ProcessBuilder.Redirect.PIPE);
            }

            Process process = pb.start();

            // Thread off input pumping to prevent main thread starvation
            if (in != System.in) {
                Thread.startVirtualThread(() -> {
                    try (OutputStream os = process.getOutputStream()) {
                        byte[] buffer = new byte[8192];
                        int len;
                        while ((len = in.read(buffer)) != -1) {
                            os.write(buffer, 0, len);
                            os.flush();
                        }
                    } catch (Exception ignored) {}
                });
            }

            // Thread off stderr pumping when redirected, to prevent deadlock/blocking
            Thread errThread = null;
            if (errOut != System.err) {
                errThread = Thread.startVirtualThread(() -> {
                    try (InputStream es = process.getErrorStream()) {
                        byte[] buffer = new byte[8192];
                        int len;
                        while ((len = es.read(buffer)) != -1) {
                            errOut.write(buffer, 0, len);
                            errOut.flush();
                        }
                    } catch (Exception ignored) {}
                });
            }

            // Thread off output pumping to prevent main thread starvation
            if (out != System.out) {
                try (InputStream is = process.getInputStream()) {
                    byte[] buffer = new byte[8192];
                    int len;
                    while ((len = is.read(buffer)) != -1) {
                        out.write(buffer, 0, len);
                        out.flush();
                    }
                } catch (Exception ignored) {}
            }

            if (isBackground) {
                StringBuilder cmdBuilder = new StringBuilder();
                for (int i = 0; i < commandParts.size(); i++) {
                    if (i > 0) cmdBuilder.append(" ");
                    cmdBuilder.append(commandParts.get(i));
                }
                int jobId = 1;
                if (!activeJobs.isEmpty()) {
                    int maxJob = 0;
                    for (BackgroundJob job : activeJobs) {
                        if (job.jobNumber > maxJob) maxJob = job.jobNumber;
                    }
                    jobId = maxJob + 1;
                }
                System.out.println("[" + jobId + "] " + process.pid());
                System.out.flush();
                activeJobs.add(new BackgroundJob(jobId, process.pid(), cmdBuilder.toString(), "Running", process));
            } else {
                process.waitFor();
                if (errThread != null) {
                    errThread.join();
                }
            }
        } else {
            errWriter.print(commandName + ": command not found" + System.lineSeparator());
        }
    }

    /**
     * Executes a full pipeline of N stages (built-ins and/or external commands mixed freely).
     * Each stage's stdout is connected to the next stage's stdin via an in-memory pipe.
     * The first stage reads from System.in, the last stage writes to finalOut.
     * Built-in stages run on a virtual thread within this JVM process; external stages
     * are spawned as OS processes. All stages run concurrently so data flows through
     * the pipeline without deadlocking on buffer limits.
     */
    private static void executePipeline(List<List<String>> stages, OutputStream finalOut, OutputStream errOut) throws Exception {
        int n = stages.size();
        InputStream[] stageIn = new InputStream[n];
        OutputStream[] stageOut = new OutputStream[n];

        stageIn[0] = System.in;
        stageOut[n - 1] = finalOut;

        // Create connected pipes between consecutive stages.
        for (int i = 0; i < n - 1; i++) {
            PipedOutputStream pos = new PipedOutputStream();
            PipedInputStream pis = new PipedInputStream(pos, 8192);
            stageOut[i] = pos;
            stageIn[i + 1] = pis;
        }

        List<Thread> threads = new ArrayList<>();
        List<Process> externalProcesses = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            List<String> commandParts = stages.get(i);
            String commandName = commandParts.get(0);
            InputStream in = stageIn[i];
            OutputStream out = stageOut[i];
            boolean isLast = (i == n - 1);
            boolean isFirst = (i == 0);

            if (isBuiltin(commandName)) {
                final InputStream fin = in;
                final OutputStream fout = out;
                final boolean closeOutAfter = !isLast;
                Thread t = Thread.startVirtualThread(() -> {
                    try {
                        executeSingleCommand(commandParts, fin, fout, errOut, false);
                    } catch (Exception ignored) {
                    } finally {
                        if (closeOutAfter) {
                            try { fout.close(); } catch (Exception ignored) {}
                        }
                    }
                });
                threads.add(t);
            } else {
                String executable = findExecutable(commandName);
                if (executable == null) {
                    PrintStream errWriter = new PrintStream(errOut, true);
                    errWriter.print(commandName + ": command not found" + System.lineSeparator());
                    if (!isLast) {
                        try { out.close(); } catch (Exception ignored) {}
                    }
                    continue;
                }

                ProcessBuilder pb = new ProcessBuilder(commandParts);
                pb.directory(new File(currentDirectory));
                pb.redirectInput(isFirst ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);

                boolean lastGoesToRealStdout = isLast && (out == System.out);
                pb.redirectOutput(lastGoesToRealStdout ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);

                if (errOut == System.err) {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.PIPE);
                }

                Process process = pb.start();
                externalProcesses.add(process);

                if (errOut != System.err) {
                    final Process fproc = process;
                    Thread errDrainer = Thread.startVirtualThread(() -> {
                        try (InputStream es = fproc.getErrorStream()) {
                            byte[] buffer = new byte[8192];
                            int len;
                            while ((len = es.read(buffer)) != -1) {
                                errOut.write(buffer, 0, len);
                                errOut.flush();
                            }
                        } catch (Exception ignored) {}
                    });
                    threads.add(errDrainer);
                }

                if (!isFirst) {
                    final InputStream fin = in;
                    final Process fproc = process;
                    Thread feeder = Thread.startVirtualThread(() -> {
                        try (OutputStream os = fproc.getOutputStream()) {
                            byte[] buffer = new byte[8192];
                            int len;
                            while ((len = fin.read(buffer)) != -1) {
                                os.write(buffer, 0, len);
                                os.flush();
                            }
                        } catch (Exception ignored) {}
                    });
                    threads.add(feeder);
                }

                if (!lastGoesToRealStdout) {
                    final OutputStream fout = out;
                    final Process fproc = process;
                    final boolean closeAfter = !isLast;
                    Thread drainer = Thread.startVirtualThread(() -> {
                        try (InputStream is = fproc.getInputStream()) {
                            byte[] buffer = new byte[8192];
                            int len;
                            while ((len = is.read(buffer)) != -1) {
                                fout.write(buffer, 0, len);
                                fout.flush();
                            }
                        } catch (Exception ignored) {
                        } finally {
                            if (closeAfter) {
                                try { fout.close(); } catch (Exception ignored) {}
                            }
                        }
                    });
                    threads.add(drainer);
                }
            }
        }

        for (Process p : externalProcesses) {
            p.waitFor();
        }
        for (Thread t : threads) {
            t.join();
        }
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            performAutomaticReaping();

            System.out.print("$ ");
            System.out.flush(); 

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine();
            List<String> parts = parseCommand(input);

            if (parts.isEmpty()) {
                continue;
            }

            String stdoutFile = null;
            String stderrFile = null;
            boolean appendStdout = false;
            boolean appendStderr = false;

            List<String> commandParts = new ArrayList<>();

            for (int i = 0; i < parts.size(); i++) {
                String token = parts.get(i);

                if ((token.equals(">") || token.equals("1>")) && i + 1 < parts.size()) {
                    stdoutFile = parts.get(i + 1);
                    appendStdout = false;
                    i++;
                } else if ((token.equals(">>") || token.equals("1>>")) && i + 1 < parts.size()) {
                    stdoutFile = parts.get(i + 1);
                    appendStderr = false; 
                    appendStdout = true;
                    i++;
                } else if (token.equals("2>") && i + 1 < parts.size()) {
                    stderrFile = parts.get(i + 1);
                    appendStderr = false;
                    i++;
                } else if (token.equals("2>>") && i + 1 < parts.size()) {
                    stderrFile = parts.get(i + 1);
                    appendStderr = true;
                    i++;
                } else {
                    commandParts.add(token);
                }
            }

            if (commandParts.isEmpty()) {
                continue;
            }

            boolean isBackground = false;
            if (commandParts.get(commandParts.size() - 1).equals("&")) {
                isBackground = true;
                commandParts.remove(commandParts.size() - 1);
            }

            if (commandParts.isEmpty()) {
                continue;
            }

            if (commandParts.contains("|")) {
                // Split commandParts into N pipeline stages on "|".
                List<List<String>> stages = new ArrayList<>();
                List<String> currentStage = new ArrayList<>();
                for (String token : commandParts) {
                    if (token.equals("|")) {
                        stages.add(currentStage);
                        currentStage = new ArrayList<>();
                    } else {
                        currentStage.add(token);
                    }
                }
                stages.add(currentStage);

                boolean allNonEmpty = true;
                for (List<String> stage : stages) {
                    if (stage.isEmpty()) {
                        allNonEmpty = false;
                        break;
                    }
                }

                if (allNonEmpty && stages.size() >= 2) {
                    OutputStream fileOut = (stdoutFile != null) ? createOutputStream(stdoutFile, appendStdout) : null;
                    OutputStream fileErr = (stderrFile != null) ? createOutputStream(stderrFile, appendStderr) : null;
                    try {
                        executePipeline(stages, fileOut != null ? fileOut : System.out, fileErr != null ? fileErr : System.err);
                    } finally {
                        if (fileOut != null) fileOut.close();
                        if (fileErr != null) fileErr.close();
                    }
                    continue;
                }
            }

            {
                OutputStream fileOut = (stdoutFile != null) ? createOutputStream(stdoutFile, appendStdout) : null;
                OutputStream fileErr = (stderrFile != null) ? createOutputStream(stderrFile, appendStderr) : null;
                try {
                    executeSingleCommand(commandParts, System.in,
                            fileOut != null ? fileOut : System.out,
                            fileErr != null ? fileErr : System.err,
                            isBackground);
                } finally {
                    if (fileOut != null) fileOut.close();
                    if (fileErr != null) fileErr.close();
                }
            }
        }
        scanner.close();
    }
}
