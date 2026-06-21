import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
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

    private static void writeToFile(String fileName, String content) throws Exception {
        Files.writeString(Path.of(fileName), content);
    }

    private static void appendToFile(String fileName, String content) throws Exception {
        Files.writeString(
                Path.of(fileName),
                content,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            );
    }

    /**
     * Executes a single command string array with explicit I/O bindings.
     * This decouples logic, allowing built-ins to seamlessly inherit pipe streams.
     */
    private static void executeSingleCommand(List<String> commandParts, InputStream in, OutputStream out, boolean isBackground) throws Exception {
        String commandName = commandParts.get(0);
        PrintStream writer = new PrintStream(out, true);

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
                System.err.print("cd: " + path + ": No such file or directory" + System.lineSeparator());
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

        // Handle External Execution Boundaries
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
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);

            Process process = pb.start();

            // Pump input explicitly if redirected from upstream memory pipe elements
            if (in != System.in) {
                try (OutputStream os = process.getOutputStream()) {
                    byte[] buffer = new byte;
                    int len;
                    while ((len = in.read(buffer)) != -1) {
                        os.write(buffer, 0, len);
                    }
                } catch (Exception ignored) {}
            }

            // Capture streaming execution layout into output stream variables
            if (out != System.out) {
                try (InputStream is = process.getInputStream()) {
                    byte[] buffer = new byte;
                    int len;
                    while ((len = is.read(buffer)) != -1) {
                        out.write(buffer, 0, len);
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
            }
        } else {
            System.err.print(commandName + ": command not found" + System.lineSeparator());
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

            // Capture Pipeline Configurations Safely
            int pipeIndex = commandParts.indexOf("|");
            if (pipeIndex != -1) {
                List<String> firstCommand = new ArrayList<>(commandParts.subList(0, pipeIndex));
                List<String> secondCommand = new ArrayList<>(commandParts.subList(pipeIndex + 1, commandParts.size()));

                if (!firstCommand.isEmpty() && !secondCommand.isEmpty()) {
                    java.io.ByteArrayOutputStream pipeOut = new java.io.ByteArrayOutputStream();
                    
                    // Run step 1: output goes to pipe memory buffer
                    executeSingleCommand(firstCommand, System.in, pipeOut, false);
                    
                    // Run step 2: input parsed from step 1 memory output buffer
                    java.io.ByteArrayInputStream pipeIn = new java.io.ByteArrayInputStream(pipeOut.toByteArray());
                    
                    if (stdoutFile != null) {
                        try (OutputStream fileOut = Files.newOutputStream(Path.of(stdoutFile), 
                                appendStdout ? new java.nio.file.OpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.APPEND} 
                                             : new java.nio.file.OpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING})) {
                            executeSingleCommand(secondCommand, pipeIn, fileOut, false);
                        }
                    } else {
                        executeSingleCommand(secondCommand, pipeIn, System.out, false);
                    }
                    continue;
                }
            }

            // Standard Single Command Execution
            if (stdoutFile != null) {
                try (OutputStream fileOut = Files.newOutputStream(Path.of(stdoutFile), 
                        appendStdout ? new java.nio.file.OpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.APPEND} 
                                     : new java.nio.file.OpenOption[]{StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING})) {
                    executeSingleCommand(commandParts, System.in, fileOut, isBackground);
                }
            } else {
                executeSingleCommand(commandParts, System.in, System.out, isBackground);
            }
        }
        scanner.close();
    }
}