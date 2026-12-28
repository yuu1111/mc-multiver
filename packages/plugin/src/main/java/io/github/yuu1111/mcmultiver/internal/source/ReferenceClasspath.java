package io.github.yuu1111.mcmultiver.internal.source;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFile;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "The index contains local absolute paths")
public abstract class ReferenceClasspath extends DefaultTask {
    @InputFiles
    @PathSensitive(PathSensitivity.ABSOLUTE)
    public abstract ConfigurableFileCollection getLibraries();

    @Input
    public List<String> getOrderedPaths() {
        return getLibraries().getFiles().stream().map(File::getAbsolutePath).toList();
    }

    @OutputFile
    public abstract RegularFileProperty getIndex();

    @TaskAction
    public void write() throws IOException {
        Path index = getIndex().get().getAsFile().toPath();
        Files.write(index, getOrderedPaths());
    }

    static List<File> entries(RegularFile index) {
        Path path = index.getAsFile().toPath();
        try {
            return Files.readAllLines(path).stream().map(File::new).toList();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
