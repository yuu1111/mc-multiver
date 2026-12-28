package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.mapping.SymbolRewriter;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "Symbol resolution uses the daemon JDK")
public abstract class RenameSources extends DefaultTask {
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();

    @Classpath
    public abstract ConfigurableFileCollection getReferenceClasspath();

    @Input
    public abstract ListProperty<String> getRows();

    @Input
    public String getJdk() {
        return Runtime.version().toString();
    }

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @Inject
    protected abstract FileSystemOperations getFiles();

    @TaskAction
    public void transform() throws IOException {
        if (Runtime.version().feature() < 25) {
            throw new IllegalStateException("Use JDK 25 for the Gradle daemon to resolve Minecraft 26 symbols");
        }
        Path output = getOutput().get().getAsFile().toPath();
        Map<Path, Path> destinations = collectDestinations(output);

        getFiles().delete(spec -> spec.delete(output));
        Files.createDirectories(output);
        if (destinations.isEmpty()) {
            return;
        }

        List<File> sources = destinations.keySet().stream().map(Path::toFile).toList();
        Map<Path, String> rewritten = SymbolRewriter.rewrite(
                sources, getReferenceClasspath().getFiles(), getRows().get());
        writeSources(destinations, rewritten);
    }

    private Map<Path, Path> collectDestinations(Path output) {
        Map<Path, Path> destinations = new LinkedHashMap<>();
        getSources().getAsFileTree().visit(entry -> {
            if (!entry.isDirectory()) {
                destinations.put(entry.getFile().toPath(), output.resolve(entry.getPath()));
            }
        });
        return destinations;
    }

    private static void writeSources(Map<Path, Path> destinations, Map<Path, String> rewritten) throws IOException {
        for (Map.Entry<Path, Path> entry : destinations.entrySet()) {
            Path destination = entry.getValue();
            Files.createDirectories(destination.getParent());
            Files.writeString(destination, rewritten.get(entry.getKey()));
        }
    }
}
