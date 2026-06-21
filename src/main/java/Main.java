import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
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

            // Pipeline handler logic block
            int pipeIndex = commandParts.indexOf("|");
            if (pipeIndex != -1) {
                List<String> firstCommandParts = new ArrayList<>(commandParts.subList(0, pipeIndex));
                List<String> secondCommandParts = new ArrayList<>(commandParts.subList(pipeIndex + 1, commandParts.size()));

                if (!firstCommandParts.isEmpty() && !secondCommandParts.isEmpty()) {
                    String exec1 = findExecutable(firstCommandParts.get(0));
                    String exec2 = findExecutable(secondCommandParts.get(0));

                    if (exec1 != null && exec2 != null) {
                        ProcessBuilder pb1 = new ProcessBuilder(firstCommandParts);
                        pb1.directory(new File(currentDirectory));
                        pb1.redirectOutput(ProcessBuilder.Redirect.PIPE);
                        pb1.redirectError(ProcessBuilder.Redirect.INHERIT);

                        ProcessBuilder pb2 = new ProcessBuilder(secondCommandParts);
                        pb2.directory(new File(currentDirectory));
                        pb2.redirectInput(ProcessBuilder.Redirect.PIPE);
                        
                        if (stdoutFile != null) {
                            if (appendStdout) {
                                pb2.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(stdoutFile)));
                            } else {
                                pb2.redirectOutput(new File(stdoutFile));
                            }
                        } else {
                            pb2.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }
                        pb2.redirectError(ProcessBuilder.Redirect.INHERIT);

                        final Process p1 = pb1.start();
                        final Process p2 = pb2.start();

                        Thread copyThread = new Thread(new Runnable() {
                            @Override
                            public void run() {
                                try (InputStream in = p1.getInputStream(); 
                                     OutputStream out = p2.getOutputStream()) {
                                    byte[] buffer = new byte;
                                    int bytesRead;
                                    while ((bytesRead = in.read(buffer)) != -1) {
                                        out.write(buffer, 0, bytesRead);
                                        out.flush();
                                    }
                                } catch (Exception ignored) {}
                            }
                        });
                        copyThread.start();

                        p1.waitFor();
                        p2.waitFor();
                    } else {
                        System.err.println("Pipeline command binary execution failed.");
                    }
                    continue;
                }
            }

            String commandName = commandParts.get(0);

            if (commandName.equals("exit")) {
                break;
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
                    if (i == totalJobs - 1) {
                        marker = '+';
                    } else if (i == totalJobs - 2) {
                        marker = '-';
                    }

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
                String result = jobsOutput.toString();

                if (stdoutFile != null) {
                    if (appendStdout) {
                        appendToFile(stdoutFile, result);
                    } else {
                        writeToFile(stdoutFile, result);
                    }
                } else {
                    System.out.print(result);
                }

                if (stderrFile != null) {
                    if (appendStderr) {
                        appendToFile(stderrFile, "");
                    } else {
                        writeToFile(stderrFile, "");
                    }
                }
                continue;
            }

            if (commandName.equals("pwd")) {
                String result = currentDirectory + System.lineSeparator();
                if (stdoutFile != null) {
                    if (appendStdout) {
                        appendToFile(stdoutFile, result);
                    } else {
                        writeToFile(stdoutFile, result);
                    }
                } else {
                    System.out.print(result);
                }
                if (stderrFile != null) {
                    if (appendStderr) {
                        appendToFile(stderrFile, "");
                    } else {
                        writeToFile(stderrFile, "");
                    }
                }
                continue;
            }

            if (commandName.equals("cd")) {
                if (commandParts.size() < 2) {
                    continue;
                }

                String path = commandParts.get(1);
                File dir;

                if (path.equals("~")) {
                    dir = new File(System.getenv("HOME"));
                } else if (path.startsWith("/")) {
                    dir = new File(path);
                } else {
                    dir = new File(currentDirectory, path);
                }

                if (dir.exists() && dir.isDirectory()) {
                    currentDirectory = dir.getCanonicalPath();
                } else {
                    String error = "cd: " + path + ": No such file or directory" + System.lineSeparator();
                    if (stderrFile != null) {
                        if (appendStderr) {
                            appendToFile(stderrFile, error);
                        } else {
                            writeToFile(stderrFile, error);
                        }
                    } else {
                        System.err.print(error);
                    }
                }
                continue;
            }

            if (commandName.equals("echo")) {
                StringBuilder output = new StringBuilder();
                for (int i = 1; i < commandParts.size(); i++) {
                    if (i > 1) {
                        output.append(" ");
                    }
                    output.append(commandParts.get(i));
                }
                output.append(System.lineSeparator());

                if (stdoutFile != null) {
                    if (appendStdout) {
                        appendToFile(stdoutFile, output.toString());
                    } else {
                        writeToFile(stdoutFile, output.toString());
                    }
                } else {
                    System.out.print(output);
                }

                if (stderrFile != null) {
                    if (appendStderr) {
                        appendToFile(stderrFile, "");
                    } else {
                        writeToFile(stderrFile, "");
                    }
                }
                continue;
            }

            if (commandName.equals("type")) {
                if (commandParts.size() < 2) {
                    continue;
                }

                String command = commandParts.get(1);
                String result;

                if (isBuiltin(command)) {
                    result = command + " is a shell builtin";
                } else {
                    String exePath = findExecutable(command);
                    if (exePath != null) {
                        result = command + " is " + exePath;
                    } else {
                        result = command + ": not found";
                    }
                }

                result += System.lineSeparator();

                if (stdoutFile != null) {
                    if (appendStdout) {
                        appendToFile(stdoutFile, result);
                    } else {
                        writeToFile(stdoutFile, result);
                    }
                } else {
                    System.out.print(result);
                }

                if (stderrFile != null) {
                    if (appendStderr) {
                        appendToFile(stderrFile, "");
                    } else {
                        writeToFile(stderrFile, "");
                    }
                }
                continue;
            }

            String executable = findExecutable(commandName);

            if (executable != null) {
                ProcessBuilder pb = new ProcessBuilder(commandParts);
                pb.directory(new File(currentDirectory));

                if (stdoutFile != null) {
                    if (appendStdout) {
                        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(stdoutFile)));
                    } else {
                        pb.redirectOutput(new File(stdoutFile));
                    }
                } else {
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }

                if (stderrFile != null) {
                    if (appendStderr) {
                        pb.redirectError(ProcessBuilder.Redirect.appendTo(new File(stderrFile)));
                    } else {
                        pb.redirectError(new File(stderrFile));
                    }
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                Process process = pb.start();
                
                if (isBackground) {
                    StringBuilder cmdBuilder = new StringBuilder();
                    for (int i = 0; i < commandParts.size(); i++) {
                        if (i > 0) cmdBuilder.append(" ");
                        cmdBuilder.append(commandParts.get(i));
                    }
                    String baseCommand = cmdBuilder.toString();

                    int jobId = 1;
                    if (!activeJobs.isEmpty()) {
                        int maxJob = 0;
                        for (BackgroundJob job : activeJobs) {
                            if (job.jobNumber > maxJob) {
                                maxJob = job.jobNumber;
                            }
                        }
                        jobId = maxJob + 1;
                    }

                    System.out.println("[" + jobId + "] " + process.pid());
                    System.out.flush(); 

                    activeJobs.add(new BackgroundJob(jobId, process.pid(), baseCommand, "Running", process));
                } else {
                    process.waitFor();
                }

            } else {
                String error = commandName + ": command not found" + System.lineSeparator();
                if (stderrFile != null) {
                    if (appendStderr) {
                        appendToFile(stderrFile, error);
                    } else {
                        writeToFile(stderrFile, error);
                    }
                } else {
                    System.err.print(error);
                }
            }
        }
        scanner.close();
    }
}