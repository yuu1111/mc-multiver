package io.github.yuu1111.mcmultiver.internal.bytecode;

import java.io.File;
import java.io.IOException;
import java.util.Set;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.SetProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "Verification produces no outputs")
public abstract class VerifyArtifacts extends DefaultTask {

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getArchive();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getClasses();

    @Input
    public abstract Property<Integer> getMajor();

    @Input
    public abstract Property<Boolean> getRemapped();

    @Input
    public abstract SetProperty<String> getForeignImplementations();

    @TaskAction
    public void verify() throws IOException {
        check(getArchive().get().getAsFile(), getClasses().getFiles(), getMajor().get(),
                getRemapped().get(), getForeignImplementations().get());
    }

    static void check(File archive, Set<File> directories, int major, boolean remapped, Set<String> foreign)
            throws IOException {
        JarVerifier verifier = new JarVerifier(major, remapped, foreign);
        verifier.verify(archive, directories);
    }
}
