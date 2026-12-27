package dev.mcmultiver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.*;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "Symbol resolution uses the daemon JDK")
public abstract class RenameSources extends DefaultTask {
    @InputFiles @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();
    @Classpath public abstract ConfigurableFileCollection getReferenceClasspath();
    @Classpath public abstract ConfigurableFileCollection getTargetClasspath();
    @Input public abstract Property<String> getMinecraft();
    @Input public abstract ListProperty<String> getRows();
    @Input public String getJdk() { return Runtime.version().toString(); }
    @OutputDirectory public abstract DirectoryProperty getOutput();
    @Inject protected abstract FileSystemOperations getFiles();

    @TaskAction public void transform() throws IOException {
        if (Runtime.version().feature() < 25) {
            throw new IllegalStateException("Use JDK 25 for the Gradle daemon to resolve Minecraft 26 symbols");
        }
        var output = getOutput().get().getAsFile().toPath();
        var paths = new LinkedHashMap<Path, Path>();
        getSources().getAsFileTree().visit(entry -> {
            if (!entry.isDirectory()) paths.put(entry.getFile().toPath(), output.resolve(entry.getPath()));
        });
        getFiles().delete(spec -> spec.delete(output));
        Files.createDirectories(output);
        if (paths.isEmpty()) return;
        var files = paths.keySet().stream().map(Path::toFile).toList();
        var headers = getTemporaryDir().toPath().resolve("headers");
        getFiles().delete(spec -> spec.delete(headers));
        Files.createDirectories(headers);
        var latest = getReferenceClasspath().getFiles();
        var rows = getRows().get();
        var selected = InlineBranches.select(files, getMinecraft().get(), getTargetClasspath().getFiles(),
                latest, rows, headers);
        for (var entry : paths.entrySet()) {
            Files.createDirectories(entry.getValue().getParent());
            Files.writeString(entry.getValue(), selected.get(entry.getKey()));
        }
        if (!rows.isEmpty()) {
            var inputs = paths.values().stream().map(Path::toFile).toList();
            var results = SymbolRewriter.rewrite(inputs, latest, rows);
            for (var entry : results.entrySet()) Files.writeString(entry.getKey(), entry.getValue());
        }
    }
}
