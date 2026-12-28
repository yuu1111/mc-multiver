package io.github.yuu1111.mcmultiver.internal.source;

import io.github.yuu1111.mcmultiver.internal.bytecode.IdeStubs;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.neoforged.moddevgradle.dsl.NeoForgeExtension;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.file.FileCollection;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.plugins.ide.idea.model.IdeaModel;
import org.gradle.plugins.ide.idea.model.IdeaModule;

final class IdeSources {
    private IdeSources() {}

    static void sync(Project project, TaskProvider<? extends Task> generator) {
        NeoForgeExtension neo = project.getExtensions().findByType(NeoForgeExtension.class);
        if (neo != null) {
            neo.ideSyncTask(generator);
        }
        project.getRootProject().getTasks().named("switchNode", task -> task.dependsOn(generator));
    }

    static void configure(Project project, SourceSet main, SourceSet ide, FileCollection latestClasspath,
                          List<String> rows, int classMajor) {
        TaskProvider<IdeStubs> stubs = project.getTasks().register("generateIdeStubs", IdeStubs.class, task -> {
            task.getRows().set(rows);
            task.getMajor().set(classMajor);
            task.getLatest().from(latestClasspath);
            task.getTarget().from(main.getCompileClasspath());
            task.getOutput().set(project.getLayout().getBuildDirectory().dir("ide/multiver-stubs"));
        });
        sync(project, stubs);

        FileCollection headers = project.files(stubs.flatMap(IdeStubs::getOutput));
        ide.setCompileClasspath(headers.plus(main.getCompileClasspath()));
        project.getDependencies().add(ide.getCompileOnlyConfigurationName(), headers);
        project.getConfigurations().getByName(ide.getCompileClasspathConfigurationName())
                .extendsFrom(project.getConfigurations().getByName(main.getCompileClasspathConfigurationName()));
        configureIdeaModule(project, main, ide, headers);
    }

    private static void configureIdeaModule(Project project, SourceSet main, SourceSet ide, FileCollection headers) {
        project.getPluginManager().apply("idea");
        IdeaModule module = project.getExtensions().getByType(IdeaModel.class).getModule();
        module.setSourceDirs(project.files(main.getJava().getSrcDirs(), ide.getJava().getSrcDirs()).getFiles());
        Map<String, Iterable<File>> libraries = new LinkedHashMap<>();
        if (module.getSingleEntryLibraries() != null) {
            libraries.putAll(module.getSingleEntryLibraries());
        }
        libraries.put("PROVIDED", headers.plus(project.files(libraries.getOrDefault("PROVIDED", List.of()))));
        module.setSingleEntryLibraries(libraries);
    }
}
