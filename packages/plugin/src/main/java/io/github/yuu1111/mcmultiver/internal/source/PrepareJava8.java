package io.github.yuu1111.mcmultiver.internal.source;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "Source analysis depends on the daemon compiler")
public abstract class PrepareJava8 extends DefaultTask {
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();

    @InputFiles
    @PathSensitive(PathSensitivity.NAME_ONLY)
    public abstract ConfigurableFileCollection getMappings();

    @org.gradle.api.tasks.Input
    public abstract org.gradle.api.provider.Property<String> getMappingVersion();

    @Classpath
    public abstract ConfigurableFileCollection getLibraries();

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @Inject
    protected abstract FileSystemOperations getFiles();

    @TaskAction
    public void transform() throws IOException {
        Path output = getOutput().get().getAsFile().toPath();
        getFiles().delete(spec -> spec.delete(output));
        Set<File> inputs = getSources().getAsFileTree().matching(spec -> spec.include("**/*.java")).getFiles();
        Map<String, String> names = getMappings().isEmpty() ? Map.of()
                : ForgeNames.read(getMappings().iterator().next().toPath().getParent(), getMappingVersion().get());
        Map<Path, String> transformed = Java8Source.lower(inputs, getLibraries().getFiles(), names, ForgeNames.usesBridge(getMappingVersion().get()));
        for (Map.Entry<Path, String> entry : transformed.entrySet()) {
            String text = entry.getValue();
            if (text.contains("record ")) {
                text = RecordLowering.lower(text);
            }
            Path path = output.resolve(Java8Source.relativePath(entry.getKey(), text));
            Files.createDirectories(path.getParent());
            Files.writeString(path, text, java.nio.file.StandardOpenOption.CREATE_NEW);
        }
    }
}
