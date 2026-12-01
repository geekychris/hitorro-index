/*
 * Copyright (c) 2006-2026 Chris Collins
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package com.hitorro.index.testsupport;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Supplies the HiTorro core types to a test run whose {@code HT_BIN} has none.
 *
 * <p>Registered through {@code META-INF/services/org.junit.platform.launcher.LauncherSessionListener},
 * so it runs once per test JVM before any test class is loaded. If {@code $HT_BIN/config/types} has
 * no {@code core_string.json}, it copies the core type definitions that the hitorro-jsontypesystem
 * jar ships under {@code config/types/} to a temporary directory and sets {@code HT_BIN} to it. This
 * must happen before {@code JsonTypeSystem} loads, because its type cache fixes the config
 * directory at class-load time. With {@code -DHT_BIN=<hitorro-all checkout>} (or
 * {@code -Dhitorro.test.noFixture=true}) it does nothing.</p>
 */
public class HtBinFallback implements LauncherSessionListener {

    static final String CORE_TYPES = "config/types";

    private static boolean done;

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        install();
    }

    static synchronized void install() {
        if (done) {
            return;
        }
        done = true;
        if (Boolean.getBoolean("hitorro.test.noFixture")) {
            return;
        }
        File bin = HtTestConfig.configuredBin();
        if (HtTestConfig.hasCoreTypes(bin)) {
            return;
        }
        try {
            Path root = Files.createTempDirectory("hitorro-test-bin");
            copyClasspathDir(CORE_TYPES, root.resolve(CORE_TYPES));
            System.setProperty("HT_BIN", root.toString());
            System.err.println("[HtBinFallback] HT_BIN=" + bin + " has no config/types; using the core "
                    + "types from hitorro-jsontypesystem's jar, copied to " + root);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteRecursively(root)));
        } catch (Exception e) {
            System.err.println("[HtBinFallback] could not set up the core types, tests that need them "
                    + "will skip: " + e);
        }
    }

    static void copyClasspathDir(String resource, Path to) throws Exception {
        URL url = HtBinFallback.class.getClassLoader().getResource(resource);
        if (url == null) {
            throw new IOException("classpath resource not found: " + resource);
        }
        URI uri = url.toURI();
        if ("jar".equals(uri.getScheme())) {
            try (FileSystem fs = FileSystems.newFileSystem(uri, Map.of())) {
                copyTree(fs.getPath(resource), to);
            }
        } else {
            copyTree(Paths.get(uri), to);
        }
    }

    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path f : (Iterable<Path>) files::iterator) {
                Path target = to.resolve(from.relativize(f).toString());
                if (Files.isDirectory(f)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(f, target);
                }
            }
        }
    }

    private static void deleteRecursively(Path root) {
        try (Stream<Path> files = Files.walk(root)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // temp dir; best effort
        }
    }
}
