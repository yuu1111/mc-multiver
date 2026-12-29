package io.github.yuu1111.mcmultiver.e2e;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.UntrackedTask;
import org.gradle.process.ExecOperations;

import javax.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@UntrackedTask(because = "Every invocation runs a fresh Minecraft session")
public abstract class McE2e extends DefaultTask {
    @Input
    public abstract Property<String> getRepoRoot();

    @Input
    public abstract Property<String> getLoader();

    @Input
    public abstract Property<String> getMinecraft();

    @Input
    public abstract Property<Boolean> getHeadless();

    @InputFile
    public abstract RegularFileProperty getRunnerJar();

    @InputFile
    public abstract RegularFileProperty getModJar();

    @InputFile
    public abstract RegularFileProperty getScenario();

    @Optional
    @InputFile
    public abstract RegularFileProperty getProductionClient();

    @Inject
    protected abstract ExecOperations getExec();

    @TaskAction
    public void run() throws IOException {
        Path jar = getModJar().get().getAsFile().toPath();
        Path mods = Files.createTempDirectory(getTemporaryDir().toPath(), "mods-");
        Path staged = mods.resolve(jar.getFileName());
        try {
            Files.copy(jar, staged);
            runScenario(mods);
        } finally {
            Files.deleteIfExists(staged);
            Files.deleteIfExists(mods);
        }
    }

    private void runScenario(Path mods) {
        String repoRoot = getRepoRoot().get();
        getExec().javaexec(spec -> {
            spec.workingDir(repoRoot);
            spec.classpath(getRunnerJar());
            spec.environment("MCE2E_MODS_DIR", mods.toString());
            spec.environment("MCE2E_MINECRAFT", getMinecraft().get());
            spec.args("run",
                    "--repo-root", repoRoot,
                    "--loader", getLoader().get(),
                    "--scenario", getScenario().get().getAsFile());
            if (getHeadless().get()) {
                spec.args("--headless");
            }
            if (getProductionClient().isPresent()) {
                spec.args("--production-client", getProductionClient().get().getAsFile());
            }
        });
    }
}
