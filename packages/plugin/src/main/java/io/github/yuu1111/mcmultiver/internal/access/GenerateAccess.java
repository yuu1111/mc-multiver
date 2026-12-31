package io.github.yuu1111.mcmultiver.internal.access;

import io.github.yuu1111.mcmultiver.internal.source.ForgeNames;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

@CacheableTask
public abstract class GenerateAccess extends DefaultTask {
    private static final Pattern NAMED_HEADER =
            Pattern.compile("(?m)^(\\h*accessWidener\\h+v[12]\\h+)named");

    @InputFile
    @PathSensitive(PathSensitivity.NAME_ONLY)
    public abstract RegularFileProperty getSource();

    @Input
    public abstract ListProperty<String> getRows();

    @InputFiles
    @PathSensitive(PathSensitivity.NAME_ONLY)
    public abstract ConfigurableFileCollection getMappings();

    @Input
    @Optional
    public abstract Property<String> getMappingVersion();

    @Input
    public abstract Property<Boolean> getOfficial();

    @OutputFile
    public abstract RegularFileProperty getTransformer();

    @OutputFile
    public abstract RegularFileProperty getWidener();

    @TaskAction
    public void generate() throws IOException {
        Path source = getSource().get().getAsFile().toPath();
        boolean inputWidener = source.getFileName().toString().endsWith(".accesswidener");
        String sourceText = Files.readString(source);
        List<String> renameRows = new ArrayList<>(getRows().get());
        if (getMappingVersion().isPresent()) {
            Path directory = getMappings().iterator().next().toPath().getParent();
            renameRows.addAll(ForgeNames.rows(directory, getMappingVersion().get()));
        }

        String transformerText = AccessRules.convert(sourceText, inputWidener, false, renameRows);
        String widenerText = widener(sourceText, inputWidener, renameRows, getOfficial().get());

        write(getTransformer(), transformerText);
        write(getWidener(), widenerText);
    }

    public static String widener(String text, boolean inputWidener, List<String> renameRows, boolean official) {
        String named = AccessRules.convert(text, inputWidener, true, renameRows);
        if (!official) {
            return named;
        }
        return NAMED_HEADER.matcher(named).replaceFirst("$1official");
    }

    private static void write(RegularFileProperty property, String text) throws IOException {
        Path path = property.get().getAsFile().toPath();
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }
}
