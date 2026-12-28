package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import javax.inject.Inject;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;

@CacheableTask
public abstract class GenerateCompat extends DefaultTask {
    @Input
    public abstract MapProperty<String, String> getBindings();

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @Inject
    protected abstract FileSystemOperations getFiles();

    @TaskAction
    public void generate() throws IOException {
        File root = getOutput().get().getAsFile();
        getFiles().delete(spec -> spec.delete(root));
        write(root.toPath(), getBindings().get());
    }

    public static void write(Path root, Map<String, String> bindings) throws IOException {
        for (Map.Entry<String, String> binding : bindings.entrySet()) {
            String api = JavaTypes.qualifiedName(binding.getKey());
            String implementation = JavaTypes.qualifiedName(binding.getValue());
            writeBinding(root, api, implementation);
        }
    }

    private static void writeBinding(Path root, String api, String implementation) throws IOException {
        int separator = api.lastIndexOf('.');
        String packageName = api.substring(0, separator);
        String className = api.substring(separator + 1) + "Binding";
        Path directory = root.resolve(packageName.replace('.', '/'));

        String source = """
                package %s;

                public final class %s {
                    private %s() {}
                    public static %s create() { return new %s(); }
                }
                """.formatted(packageName, className, className, api, implementation);

        Files.createDirectories(directory);
        Files.writeString(directory.resolve(className + ".java"), source);
    }
}
