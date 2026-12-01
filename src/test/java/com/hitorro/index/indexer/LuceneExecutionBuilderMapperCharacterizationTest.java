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
package com.hitorro.index.indexer;

import com.hitorro.index.config.LuceneFieldTypes;
import com.hitorro.index.testsupport.EngineFlag;
import com.hitorro.index.testsupport.HtTestConfig;
import com.hitorro.jsontypesystem.JVS;
import com.hitorro.jsontypesystem.Type;
import com.hitorro.jsontypesystem.executors.ExecutionBuilder;
import com.hitorro.util.json.JsonMappers;
import com.hitorro.util.json.String2JsonMapper;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.IndexableField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HITORRO-4: pins today's real Lucene projection output (field name, concrete Lucene class,
 * stored flag, and value) for {@link LuceneExecutionBuilderMapper}/{@link LuceneIndexerAction} —
 * the gap called out in review: no characterization test previously exercised the real Lucene
 * field-level output (as opposed to jsontypesystem's own synthetic "index" kind).
 *
 * <p>Lucene field types are injected with {@link LuceneFieldTypes#loadFrom}, so they need no
 * {@code HT_BIN}. The {@code Type}s are built inline from JSON, but their fields use the core types
 * ({@code core_string}), which load from {@code $HT_BIN/config/types}; {@link HtTestConfig} skips the
 * tests when those are missing, and {@code HtBinFallback} supplies them on a plain checkout.</p>
 */
@DisplayName("LuceneExecutionBuilderMapper (legacy path): characterization")
class LuceneExecutionBuilderMapperCharacterizationTest {

    private static final String2JsonMapper jsonMapper = new String2JsonMapper();

    @BeforeAll
    static void loadFieldTypes() throws Exception {
        LuceneFieldTypes.getInstance().loadFrom(JsonMappers.json().readTree("""
                {"fields": [
                  {"name": "identifier", "i18n": false, "isid": true, "stored": true, "indexed": true, "tokenized": false, "docValues": true},
                  {"name": "text", "i18n": true, "isid": false, "stored": true, "indexed": true, "tokenized": true, "docValues": false},
                  {"name": "textmarkup", "i18n": true, "isid": false, "stored": true, "indexed": true, "tokenized": true, "docValues": false},
                  {"name": "long", "i18n": false, "isid": false, "stored": true, "indexed": true, "tokenized": false, "docValues": true}
                ]}"""));
    }

    private EngineFlag engineFlag;

    @BeforeEach
    void setUp() {
        engineFlag = EngineFlag.save();
        // This class pins the legacy path, whatever engine the run was started with.
        EngineFlag.useLegacy();
        HtTestConfig.assumeCoreTypes();
    }

    @AfterEach
    void restoreEngineFlag() {
        engineFlag.restore();
    }

    private static Type buildType(String json) {
        Type t = new Type();
        t.init(jsonMapper.apply(json));
        return t;
    }

    private static Document project(Type type, String sourceJson) throws Exception {
        JVS source = JVS.read(sourceJson);
        LuceneProjectionContext lpc = new LuceneProjectionContext(source);
        ExecutionBuilder builder = new LuceneExecutionBuilderMapper().apply(type);
        builder.getExecutor().project(lpc);
        return lpc.getDocument();
    }

    private static IndexableField fieldNamed(Document doc, String name) {
        for (IndexableField f : doc.getFields()) {
            if (f.name().equals(name)) {
                return f;
            }
        }
        return null;
    }

    /**
     * For i18n fields the field name embeds the {@code lang} the document was projected under
     * (".text_&lt;lang&gt;_s"); plain {@code core_string} fields (not {@code core_mls}) never fetch
     * a lang, so rather than guess the exact literal that an unset lang formats as, match on the
     * known prefix/suffix and require exactly one such field.
     */
    private static IndexableField theOnlyFieldMatching(Document doc, String prefix, String suffix,
            String luceneClassSimpleName) {
        java.util.List<IndexableField> matches = doc.getFields().stream()
                .filter(f -> f.name().startsWith(prefix) && f.name().endsWith(suffix)
                        && f.getClass().getSimpleName().equals(luceneClassSimpleName))
                .toList();
        assertThat(matches)
                .as("exactly one %s field named %s*%s", luceneClassSimpleName, prefix, suffix)
                .hasSize(1);
        return matches.get(0);
    }

    @Test
    @DisplayName("A tokenized i18n text field produces a TextField (indexed, not stored) plus a separate StoredField")
    void tokenizedTextFieldShape() throws Exception {
        Type type = buildType("""
                {"name": "lucene_char_text", "fields": [
                  {"name": "title", "type": "core_string",
                   "groups": [{"name": "index", "method": "text"}]}
                ]}""");

        Document doc = project(type, "{\"title\":\"hello world\"}");

        IndexableField indexed = theOnlyFieldMatching(doc, "title.text_", "_s", "TextField");
        assertThat(indexed.fieldType().stored()).isFalse();
        assertThat(indexed.stringValue()).isEqualTo("hello world");

        theOnlyFieldMatching(doc, "title.text_", "_s", "StoredField");
    }

    @Test
    @DisplayName("A non-tokenized identifier field produces a StringField (not analyzed) plus a doc-values field")
    void nonTokenizedIdentifierFieldShape() throws Exception {
        Type type = buildType("""
                {"name": "lucene_char_id", "fields": [
                  {"name": "did", "type": "core_string",
                   "groups": [{"name": "index", "method": "identifier"}]}
                ]}""");

        Document doc = project(type, "{\"did\":\"doc-001\"}");

        IndexableField indexed = fieldNamed(doc, "did.identifier_s");
        assertThat(indexed).isNotNull();
        assertThat(indexed.getClass().getSimpleName()).isEqualTo("StringField");
        assertThat(indexed.stringValue()).isEqualTo("doc-001");

        // "identifier" isn't one of addDocValuesField's recognized numeric/date indexTypes
        // (long/int/double/date), so it falls through to the string-default branch.
        theOnlyFieldMatching(doc, "did.identifier_s", "", "SortedSetDocValuesField");
    }

    @Test
    @DisplayName("A textmarkup field's NER bracket markup is rewritten before the text field is built")
    void textMarkupFieldRewritesXmlNerTags() throws Exception {
        Type type = buildType("""
                {"name": "lucene_char_markup", "fields": [
                  {"name": "body", "type": "core_string",
                   "groups": [{"name": "index", "method": "textmarkup"}]}
                ]}""");

        Document doc = project(type, "{\"body\":\"<PERSON>Chris</PERSON> went home\"}");

        IndexableField indexed = theOnlyFieldMatching(doc, "body.textmarkup_", "_s", "TextField");
        // XMLToNERBracketCharFilter.convert runs before the field is built, not inside a Lucene
        // CharFilter -- pin that the stored raw XML markup is already gone from the field value.
        assertThat(indexed.stringValue()).doesNotContain("<PERSON>");
    }

    @Test
    @DisplayName("HITORRO-4 quick win: an unconfigured index method fails loudly at plan-build time, "
            + "not silently at every project() call")
    void unconfiguredMethodFailsLoudlyAtBuildTime() {
        Type type = buildType("""
                {"name": "lucene_char_unknown_method", "fields": [
                  {"name": "mystery", "type": "core_string",
                   "groups": [{"name": "index", "method": "no_such_lucene_method"}]}
                ]}""");

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> new LuceneExecutionBuilderMapper().apply(type));
    }
}
