package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.model.JavaTypes;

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
    public static void write(Path root, Map<String, String> bindings) throws IOException {
        for (var entry : bindings.entrySet()) {
            String api = JavaTypes.qualifiedName(entry.getKey());
            String impl = JavaTypes.qualifiedName(entry.getValue());
            int split = api.lastIndexOf('.');
            String pkg = api.substring(0, split);
            String name = api.substring(split + 1) + "Binding";
            Path directory = Files.createDirectories(root.resolve(pkg.replace('.', '/')));
            Files.writeString(directory.resolve(name + ".java"), """
                    package %s;
                    
                    public final class %s {
                        private %s() {}
                        public static %s create() { return new %s(); }
                    }
                    """.formatted(pkg, name, name, api, impl));
        }
    }

    @Input
    public abstract MapProperty<String, String> getBindings();

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @Inject
    protected abstract FileSystemOperations getFiles();

    @TaskAction
    public void generate() throws IOException {
        var root = getOutput().get().getAsFile();
        getFiles().delete(spec -> spec.delete(root));
        write(root.toPath(), getBindings().get());
    }
}
