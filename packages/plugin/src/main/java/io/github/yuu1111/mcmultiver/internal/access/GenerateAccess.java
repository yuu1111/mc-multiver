package io.github.yuu1111.mcmultiver.internal.access;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.*;

@CacheableTask
public abstract class GenerateAccess extends DefaultTask {
    public static String widener(String text, boolean inputWidener, List<String> rows, boolean official) {
        String result = AccessRules.convert(text, inputWidener, true, rows);
        if (!official) {
            return result;
        }
        return result.replaceFirst("(?m)^(\\h*accessWidener\\h+v[12]\\h+)named", "$1official");
    }

    private static void write(RegularFileProperty property, String text) throws IOException {
        Path path = property.get().getAsFile().toPath();
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }

    @InputFile
    @PathSensitive(PathSensitivity.NAME_ONLY)
    public abstract RegularFileProperty getSource();

    @Input
    public abstract ListProperty<String> getRows();

    @Input
    public abstract Property<Boolean> getOfficial();

    @OutputFile
    public abstract RegularFileProperty getTransformer();

    @OutputFile
    public abstract RegularFileProperty getWidener();

    @TaskAction
    public void generate() throws IOException {
        Path source = getSource().get().getAsFile().toPath();
        boolean inputWidener = source.toString().endsWith(".accesswidener");
        String text = Files.readString(source);
        List<String> rows = getRows().get();
        String transformer = AccessRules.convert(text, inputWidener, false, rows);
        String widener = widener(text, inputWidener, rows, getOfficial().get());
        write(getTransformer(), transformer);
        write(getWidener(), widener);
    }
}
