package io.github.yuu1111.mcmultiver.internal.source;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import javax.inject.Inject;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "Parsing uses the daemon JDK")
public abstract class ComposeSources extends DefaultTask {
    private static final Pattern PACKAGE = Pattern.compile("(?m)^(\\s*package\\s+)[\\w.]+\\s*;");

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();

    @Input
    public abstract MapProperty<String, List<String>> getSelection();

    void select(Overlay overlay) {
        overlay.files().forEach((path, entries) -> {
            List<String> files = entries.stream().map(e -> e.file().toString()).toList();
            getSources().from(files);
            getSelection().put(path, files);
        });
    }

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @Inject
    protected abstract FileSystemOperations getFiles();

    @TaskAction
    public void compose() throws IOException {
        Path root = getOutput().get().getAsFile().toPath();
        getFiles().delete(spec -> spec.delete(root));
        for (java.util.Map.Entry<String, List<String>> entry : getSelection().get().entrySet()) {
            Path output = root.resolve(entry.getKey());
            Files.createDirectories(output.getParent());
            List<String> sources = entry.getValue();
            Path base = Path.of(sources.getFirst());
            if (!entry.getKey().startsWith("java/")) {
                Files.copy(base, output);
                continue;
            }
            String pkg = root.resolve("java").relativize(output.getParent()).toString().replace(java.io.File.separatorChar, '.');
            String text = Files.readString(base);
            Files.writeString(output, PACKAGE.matcher(text).replaceFirst(pkg.isEmpty() ? "" : "$1" + pkg + ";"));
            for (int i = 1; i < sources.size(); i++) {
                Files.writeString(output, MethodOverlay.merge(output, Path.of(sources.get(i))));
            }
        }
    }
}
