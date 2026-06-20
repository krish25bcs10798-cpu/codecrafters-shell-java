import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class Main {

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
                || command.equals("type");
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();

            if (input.equals("exit")) {
                break;
            }

            if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
                continue;
            }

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

            String[] parts = input.split(" ");
            String commandName = parts[0];

            // Only used to check whether the command exists/is executable in PATH.
            String executable = findExecutable(commandName);

            if (executable != null) {
                List<String> command = new ArrayList<>();
                // Use the typed command name (not the resolved path) so argv[0]
                // matches what the tester expects. ProcessBuilder will still
                // resolve and run the correct binary via the OS's PATH lookup.
                command.add(commandName);
                command.addAll(Arrays.asList(parts).subList(1, parts.length));

                Process process = new ProcessBuilder(command)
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