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
package com.hitorro.index.config;

import com.hitorro.util.json.JsonMappers;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * HITORRO-4: {@code LuceneFieldTypes.loadConfiguration()} used to swallow
 * {@code Throwable} unconditionally around the {@code HashCache}/
 * {@code Name2JsonMapper}/{@code EnvBaseFiles} lookup, so "no Hitorro config
 * system available" (the expected case in a test environment with no
 * {@code HT_BIN} set) and "a config file was found but is broken" produced
 * the exact same silent, empty-map result.
 *
 * <p>This test environment has no {@code HT_BIN}/base-dir configured (same as
 * CI), which is exactly the "not configured" case the narrowed catch must
 * still swallow cleanly: {@link LuceneFieldTypes#getInstance()} must not
 * throw and must come up with an empty (but queryable, returning
 * {@code null} per-name) registry.
 *
 * <p>The "configured but broken" (malformed JSON / real I/O error) side of
 * the fix is in the exception-narrowing of {@code loadConfiguration()}
 * itself; it isn't independently exercisable from this test without a real
 * {@code HT_BIN} install pointing at a syntactically-broken
 * {@code lucene_fields.json} on disk, which isn't constructible in this
 * sandbox. {@link #loadFromStillWorksForArrayAndObjectShapes()} instead pins
 * that the test-bypass entry point, {@link LuceneFieldTypes#loadFrom}, is
 * completely unaffected by the {@code loadConfiguration()} catch-narrowing
 * and keeps parsing both documented JSON shapes.</p>
 */
class LuceneFieldTypesTest {

    @Test
    void getInstanceDoesNotThrowWhenNoHitorroConfigSystemIsAvailable() {
        // No HT_BIN is set in this test environment (mirrors CI / a bare
        // test sandbox). loadConfiguration()'s narrowed catch must still
        // swallow whatever that unconfigured EnvBaseFiles/BaseFile chain
        // throws (an NPE) rather than letting LuceneFieldTypes.getInstance()
        // blow up for every test that merely touches field-type lookups.
        LuceneFieldTypes instance = LuceneFieldTypes.getInstance();
        assertNotNull(instance, "getInstance() must not throw when no Hitorro config system is present");

        // An unconfigured registry answers "unknown field" queries with null
        // rather than throwing.
        assertNull(instance.get("does-not-exist"), "Unconfigured registry should return null for any field name");
    }

    @Test
    void loadFromStillWorksForArrayAndObjectShapes() throws Exception {
        LuceneFieldTypes types = new LuceneFieldTypes();

        // Object shape: {"fields": {"identifier": {...}}}
        var objectShape = JsonMappers.json().readTree(
                "{\"fields\":{\"identifier\":{\"name\":\"identifier\",\"tokenized\":false}}}");
        types.loadFrom(objectShape);
        assertNotNull(types.get("identifier"), "loadFrom should parse the object-shaped 'fields' config");

        // Array shape: {"fields": [{"name": "text", ...}]}
        var arrayShape = JsonMappers.json().readTree(
                "{\"fields\":[{\"name\":\"text\",\"tokenized\":true}]}");
        types.loadFrom(arrayShape);
        assertNotNull(types.get("text"), "loadFrom should parse the array-shaped 'fields' config");
    }
}
