package io.github.yuu1111.mcmultiver.internal.access;

import java.io.IOException;
import java.nio.file.Files;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.*;

@CacheableTask
public abstract class GenerateAccess extends DefaultTask {
    public static String widener(String text, boolean aw, java.util.List<String> rows, boolean official) {
        String result = AccessRules.convert(text, aw, true, rows);
        return official ? result.replaceFirst("(?m)^(\\h*accessWidener\\h+v[12]\\h+)named", "$1official") : result;
    }

    private static void write(RegularFileProperty property, String text) throws IOException {
        var path = property.get().getAsFile().toPath();
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }

    @InputFile
    @PathSensitive(PathSensitivity.NAME_ONLY)
    public abstract RegularFileProperty getSource();

    @Input
    public abstract ListProperty<String> getRows();

    @Input
    public abstract org.gradle.api.provider.Property<Boolean> getOfficial();

    @OutputFile
    public abstract RegularFileProperty getTransformer();

    @OutputFile
    public abstract RegularFileProperty getWidener();

    @TaskAction
    public void generate() throws IOException {
        var source = getSource().get().getAsFile().toPath();
        boolean aw = source.toString().endsWith(".accesswidener");
        String text = Files.readString(source);
        var rows = getRows().get();
        String transformer = AccessRules.convert(text, aw, false, rows);
        String widener = widener(text, aw, rows, getOfficial().get());
        write(getTransformer(), transformer);
        write(getWidener(), widener);
    }
}
