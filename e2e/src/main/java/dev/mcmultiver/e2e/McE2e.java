package dev.mcmultiver.e2e;

import java.io.IOException;
import java.nio.file.Files;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.UntrackedTask;
import org.gradle.process.ExecOperations;

@UntrackedTask(because = "Every invocation runs a fresh Minecraft session")
public abstract class McE2e extends DefaultTask {
    @Input public abstract Property<String> getRepoRoot();
    @Input public abstract Property<String> getLoader();
    @Input public abstract Property<Boolean> getHeadless();
    @InputFile public abstract RegularFileProperty getRunnerJar();
    @InputFile public abstract RegularFileProperty getModJar();
    @InputFile public abstract RegularFileProperty getScenario();
    @Optional @InputFile public abstract RegularFileProperty getProductionClient();
    @Inject protected abstract ExecOperations getExec();

    @TaskAction public void run() throws IOException {
        var jar = getModJar().get().getAsFile().toPath();
        var mods = Files.createTempDirectory(getTemporaryDir().toPath(), "mods-");
        var staged = mods.resolve(jar.getFileName());
        try {
            Files.copy(jar, staged);
            getExec().javaexec(spec -> {
                spec.workingDir(getRepoRoot().get());
                spec.classpath(getRunnerJar());
                spec.environment("MCE2E_MODS_DIR", mods.toString());
                spec.args("run", "--repo-root", getRepoRoot().get(), "--loader", getLoader().get(),
                        "--scenario", getScenario().get().getAsFile());
                if (getHeadless().get()) spec.args("--headless");
                if (getProductionClient().isPresent())
                    spec.args("--production-client", getProductionClient().get().getAsFile());
            });
        } finally {
            Files.deleteIfExists(staged);
            Files.deleteIfExists(mods);
        }
    }
}
