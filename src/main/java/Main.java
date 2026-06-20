import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {

    private static String currentDirectory = System.getProperty("user.dir");

    private static String findExecutable(String command) {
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
                || command.equals("cd");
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

            if (c == '>' && !inSingleQuote && !inDoubleQuote) {
                if (current.length() > 0) {
                    String prefix = current.toString();

                    if (prefix.equals("1") || prefix.equals("2")) {
                        tokens.add(prefix + ">");
                    } else {
                        tokens.add(prefix);
                        tokens.add(">");
                    }

                    current.setLength(0);
                } else {
                    tokens.add(">");
                }

                continue;
            }

            if (Character.isWhitespace(c)
                    && !inSingleQuote
                    && !inDoubleQuote) {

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

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();
            List<String> parts = parseCommand(input);

            if (parts.isEmpty()) {
                continue;
            }

            String stdoutFile = null;
            String stderrFile = null;

            List<String> commandParts = new ArrayList<>();

            for (int i = 0; i < parts.size(); i++) {
                String token = parts.get(i);

                if (token.equals(">") || token.equals("1>")) {
                    stdoutFile = parts.get(i + 1);
                    i++;
                } else if (token.equals("2>")) {
                    stderrFile = parts.get(i + 1);
                    i++;
                } else {
                    commandParts.add(token);
                }
            }

            List<String> commandParts;
            if (redirectIndex != -1) {
                commandParts = new ArrayList<>(parts.subList(0, redirectIndex));
            } else {
                commandParts = new ArrayList<>(parts);
            }

            if (commandParts.isEmpty()) {
                continue;
            }

            String commandName = commandParts.get(0);

            // exit
            if (commandName.equals("exit")) {
                break;
            }

            // pwd
            if (commandName.equals("pwd")) {
                String result = currentDirectory + System.lineSeparator();

                if (outputFile != null) {
                    writeToFile(outputFile, result);
                } else {
                    System.out.print(result);
                }

                continue;
            }

            // cd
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
                    System.out.println("cd: " + path + ": No such file or directory");
                }

                continue;
            }

            // echo
            if (commandName.equals("echo")) {
                StringBuilder output = new StringBuilder();

                for (int i = 1; i < commandParts.size(); i++) {
                    if (i > 1) {
                        output.append(" ");
                    }
                    output.append(commandParts.get(i));
                }

                output.append(System.lineSeparator());

                if (outputFile != null) {
                    writeToFile(outputFile, output.toString());
                } else {
                    System.out.print(output);
                }

                continue;
            }

            // type
            if (commandName.equals("type")) {
                if (commandParts.size() < 2) {
                    continue;
                }

                String command = commandParts.get(1);
                String result;

                if (isBuiltin(command)) {
                    result = command + " is a shell builtin";
                } else {
                    String executable = findExecutable(command);

                    if (executable != null) {
                        result = command + " is " + executable;
                    } else {
                        result = command + ": not found";
                    }
                }

                result += System.lineSeparator();

                if (outputFile != null) {
                    writeToFile(outputFile, result);
                } else {
                    System.out.print(result);
                }

                continue;
            }

            // external commands
            String executable = findExecutable(commandName);

            if (executable != null) {
                ProcessBuilder pb = new ProcessBuilder(commandParts);
                pb.directory(new File(currentDirectory));

            if (stdoutFile != null) {
                pb.redirectOutput(new File(stdoutFile));
            } else {
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            }

            if (stderrFile != null) {
                pb.redirectError(new File(stderrFile));
            } else {
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

                Process process = pb.start();
                process.waitFor();
            } else {
                System.out.println(commandName + ": command not found");
            }
        }

        scanner.close();
    }
}