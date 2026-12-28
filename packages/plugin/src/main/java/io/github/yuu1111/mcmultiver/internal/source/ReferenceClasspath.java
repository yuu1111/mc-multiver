package io.github.yuu1111.mcmultiver.internal.source;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFile;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.*;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "The index contains local absolute paths")
public abstract class ReferenceClasspath extends DefaultTask {
    static List<File> entries(RegularFile index) {
        try {
            return Files.readAllLines(index.getAsFile().toPath()).stream().map(File::new).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @InputFiles
    @PathSensitive(PathSensitivity.ABSOLUTE)
    public abstract ConfigurableFileCollection getLibraries();

    @OutputFile
    public abstract RegularFileProperty getIndex();

    @TaskAction
    public void write() throws IOException {
        Files.write(getIndex().get().getAsFile().toPath(),
                getLibraries().getFiles().stream().map(File::getAbsolutePath).toList());
    }
}
