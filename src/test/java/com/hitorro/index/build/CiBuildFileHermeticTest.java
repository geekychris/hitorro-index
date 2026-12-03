package com.hitorro.index.build;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * CI runs every repository's pr-check with the same HOME, so the build file must never write
 * under it (it used to overwrite Jenkins's global ~/.m2/settings.xml). Maven settings live in the
 * checkout (.mvn/ci-settings.xml) and are passed explicitly with a repository-local cache.
 */
class CiBuildFileHermeticTest {

    private static List<String> lines() throws Exception {
        return Files.readAllLines(Path.of("cloudstack.build.yaml"));
    }

    @Test
    void buildFileDoesNotReferenceHome() throws Exception {
        for (String line : lines()) {
            assertFalse(line.contains("HOME") || line.contains("~/"),
                    "cloudstack.build.yaml must not touch $HOME: " + line);
        }
    }

    @Test
    void mavenCommandsUseCheckoutLocalSettingsAndRepo() throws Exception {
        for (String line : lines()) {
            if (line.contains("mvn ")) {
                assertTrue(line.contains("-s .mvn/ci-settings.xml"),
                        "mvn must pass -s .mvn/ci-settings.xml: " + line);
                assertTrue(line.contains("-Dmaven.repo.local="),
                        "mvn must pass -Dmaven.repo.local: " + line);
            }
        }
    }
}
