import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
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

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();

            // exit
            if (input.equals("exit")) {
                break;
            }

            // pwd
            if (input.equals("pwd")) {
                System.out.println(currentDirectory);
                continue;
            }

            // cd
            if (input.startsWith("cd ")) {
                String path = input.substring(3).trim();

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
            if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
                continue;
            }

            // type
            if (input.startsWith("type ")) {
                String command = input.substring(5);

                if (isBuiltin(command)) {
                    System.out.println(command + " is a shell builtin");
                } else {
                    String executable = findExecutable(command);

                    if (executable != null) {
                        System.out.println(command + " is " + executable);
                    } else {
                        System.out.println(command + ": not found");
                    }
                }

                continue;
            }

            // external commands
            String[] parts = input.split(" ");
            String commandName = parts[0];

            String executable = findExecutable(commandName);

            if (executable != null) {
                List<String> command = new ArrayList<>();
                command.add(commandName);
                command.addAll(Arrays.asList(parts).subList(1, parts.length));

                Process process = new ProcessBuilder(command)
                        .directory(new File(currentDirectory))
                        .inheritIO()
                        .start();

                process.waitFor();
            } else {
                System.out.println(commandName + ": command not found");
            }
        }

        scanner.close();
    }
}