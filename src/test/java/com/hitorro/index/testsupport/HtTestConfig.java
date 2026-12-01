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

import com.hitorro.jsontypesystem.JsonTypeSystem;

import java.io.File;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Shared gate for tests that build JVS {@code Type}s referring to HiTorro core types
 * ({@code core_string}, {@code core_mls}, ...). Those load only from
 * {@code $HT_BIN/config/types/*.json}, never from the classpath. This module's surefire does not set
 * {@code HT_BIN}, so on a plain checkout it falls back to the working directory, which has no
 * {@code config/}; {@link HtBinFallback} then supplies the core types from the
 * hitorro-jsontypesystem jar. Tests call {@link #assumeCoreTypes()} so that a run with neither
 * skips with a reason instead of failing with "Field.getType() is null".
 *
 * <p>Lucene field types are a separate matter: tests inject them with
 * {@code LuceneFieldTypes.loadFrom(...)}, which needs no {@code HT_BIN}.</p>
 */
public final class HtTestConfig {

    private HtTestConfig() {
    }

    /** {@code HT_BIN} resolved the way {@code EnvCore.getBin()} resolves it. */
    public static File configuredBin() {
        String p = System.getProperty("HT_BIN");
        if (p == null) p = System.getProperty("ht.bin");
        if (p == null) p = System.getenv("HT_BIN");
        if (p == null) p = System.getProperty("user.dir");
        return new File(p);
    }

    static boolean hasCoreTypes(File bin) {
        return new File(bin, "config/types/core_string.json").isFile();
    }

    public static boolean coreTypesAvailable() {
        try {
            return JsonTypeSystem.getMe().getType("core_string") != null
                    && JsonTypeSystem.getMe().getType("core_mls") != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Skips the calling test unless the core types load. */
    public static void assumeCoreTypes() {
        assumeTrue(coreTypesAvailable(), () -> "Skipped: HiTorro core types (core_string, core_mls) are not in "
                + new File(configuredBin(), "config/types") + ". Run with -DargLine=-DHT_BIN=<hitorro-all checkout> "
                + "(HtBinFallback supplies them from the hitorro-jsontypesystem jar unless "
                + "-Dhitorro.test.noFixture=true).");
    }
}
