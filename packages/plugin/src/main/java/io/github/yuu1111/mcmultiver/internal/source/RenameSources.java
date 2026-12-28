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
import org.gradle.api.tasks.*;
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
        Map<Path, Path> paths = new LinkedHashMap<>();
        getSources().getAsFileTree().visit(entry -> {
            if (!entry.isDirectory()) {
                paths.put(entry.getFile().toPath(), output.resolve(entry.getPath()));
            }
        });
        getFiles().delete(spec -> spec.delete(output));
        Files.createDirectories(output);
        if (paths.isEmpty()) {
            return;
        }
        List<File> files = paths.keySet().stream().map(Path::toFile).toList();
        Map<Path, String> results = SymbolRewriter.rewrite(files, getReferenceClasspath().getFiles(), getRows().get());
        for (Map.Entry<Path, Path> entry : paths.entrySet()) {
            Files.createDirectories(entry.getValue().getParent());
            Files.writeString(entry.getValue(), results.get(entry.getKey()));
        }
    }
}
