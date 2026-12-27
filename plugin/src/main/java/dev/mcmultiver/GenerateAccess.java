package dev.mcmultiver;

import java.io.IOException;
import java.nio.file.Files;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.*;

@CacheableTask
public abstract class GenerateAccess extends DefaultTask {
    @InputFile @PathSensitive(PathSensitivity.NAME_ONLY)
    public abstract RegularFileProperty getSource();
    @Input public abstract ListProperty<String> getRows();
    @OutputFile public abstract RegularFileProperty getTransformer();
    @OutputFile public abstract RegularFileProperty getWidener();

    @TaskAction public void generate() throws IOException {
        var source = getSource().get().getAsFile().toPath();
        boolean aw = source.toString().endsWith(".accesswidener");
        String text = Files.readString(source);
        var rows = getRows().get();
        String transformer = AccessRules.convert(text, aw, false, rows);
        String widener = AccessRules.convert(text, aw, true, rows);
        write(getTransformer(), transformer);
        write(getWidener(), widener);
    }

    private static void write(RegularFileProperty property, String text) throws IOException {
        var path = property.get().getAsFile().toPath();
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }
}
