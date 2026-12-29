package io.github.yuu1111.mcmultiver.internal.source;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.inject.Inject;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Nested;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "Parsing uses the daemon JDK")
public abstract class ComposeSources extends DefaultTask {
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getMethods();

    private final List<Layer> inherited = new ArrayList<>();

    public interface Layer {
        @InputFiles
        @PathSensitive(PathSensitivity.RELATIVE)
        ConfigurableFileCollection getMethods();
    }

    @Nested
    public List<Layer> getInheritedMethods() {
        return inherited;
    }

    void inherit(org.gradle.api.file.SourceDirectorySet methods) {
        Layer layer = getProject().getObjects().newInstance(Layer.class);
        layer.getMethods().from(methods);
        inherited.add(layer);
    }

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @Inject
    protected abstract FileSystemOperations getFiles();

    @TaskAction
    public void compose() throws IOException {
        Map<String, Path> sources = paths(getSources());
        List<Map<String, Path>> layers = inherited.stream().map(layer -> paths(layer.getMethods())).toList();
        Map<String, Path> methods = paths(getMethods());
        Path root = getOutput().get().getAsFile().toPath();
        getFiles().delete(spec -> spec.delete(root));
        for (Map.Entry<String, Path> entry : sources.entrySet()) {
            Path output = root.resolve(entry.getKey());
            Files.createDirectories(output.getParent());
            Path overlay = methods.remove(entry.getKey());
            if (overlay == null) {
                Files.copy(entry.getValue(), output);
            } else {
                Path base = entry.getValue();
                for (Map<String, Path> layer : layers) {
                    Path subgroup = layer.get(entry.getKey());
                    if (subgroup == null) {
                        continue;
                    }
                    Files.writeString(output, MethodOverlay.merge(base, subgroup));
                    base = output;
                }
                Files.writeString(output, MethodOverlay.merge(base, overlay));
            }
        }
        if (!methods.isEmpty()) {
            throw new IOException("Missing base source for method overlay: " + methods.values());
        }
    }

    private static Map<String, Path> paths(ConfigurableFileCollection files) {
        Map<String, Path> result = new LinkedHashMap<>();
        files.getAsFileTree().visit(entry -> {
            if (!entry.isDirectory() && result.put(entry.getPath(), entry.getFile().toPath()) != null) {
                throw new IllegalArgumentException("Duplicate Java source: " + entry.getPath());
            }
        });
        return result;
    }
}
