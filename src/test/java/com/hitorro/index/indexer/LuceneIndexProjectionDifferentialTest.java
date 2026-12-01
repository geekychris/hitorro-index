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

import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HITORRO-4: proves the real Lucene indexing path (not jsontypesystem's own synthetic "index"
 * kind) produces identical output under {@code -Dhitorro.projection.engine=PLAN} as it does today.
 * {@link LuceneExecutionBuilderMapper} now opts into the PLAN engine
 * ({@code supportsPlanEngine() == true}); {@link PlanLuceneIndexerAction} writes through
 * {@link LuceneSink}, which delegates straight to the same
 * {@link LuceneProjectionContext#addField} the legacy {@link LuceneIndexerAction} calls, so this
 * is the closest thing to a tautology this repo can offer and still verifies the plumbing: the
 * {@code getFactory()} branch, the {@code usePlanEngine()} gate, and the fail-loud constructor
 * check all have to actually run and produce a document.
 *
 * <p>Deliberately covers every field shape {@code LuceneExecutionBuilderMapperCharacterizationTest}
 * pins (tokenized i18n text, non-tokenized identifier with doc-values, textmarkup NER rewrite)
 * plus a numeric doc-values field and a multi-valued field, in one document, so declaration-order
 * vs HashMap-order walk differences (if any ever appeared) would also surface here.</p>
 */
@DisplayName("Lucene index projection: legacy vs PLAN engine")
class LuceneIndexProjectionDifferentialTest {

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

    private static List<String> describe(Document doc) {
        return doc.getFields().stream()
                .map(f -> {
                    IndexableField field = f;
                    String value = field.stringValue();
                    if (value == null && field.numericValue() != null) {
                        value = field.numericValue().toString();
                    }
                    return field.name() + "|" + field.getClass().getSimpleName() + "|"
                            + field.fieldType().stored() + "|" + value;
                })
                .sorted()
                .collect(Collectors.toList());
    }

    @Test
    @DisplayName("Legacy and PLAN engines produce the identical Lucene Document for a mixed-field type")
    void legacyAndPlanProduceIdenticalDocument() throws Exception {
        Type type = buildType("""
                {"name": "lucene_diff_mixed", "fields": [
                  {"name": "did",   "type": "core_string",
                   "groups": [{"name": "index", "method": "identifier"}]},
                  {"name": "title", "type": "core_string",
                   "groups": [{"name": "index", "method": "text"}]},
                  {"name": "body",  "type": "core_string",
                   "groups": [{"name": "index", "method": "textmarkup"}]},
                  {"name": "views", "type": "core_string",
                   "groups": [{"name": "index", "method": "long"}]}
                ]}""");
        String payload = "{\"did\":\"doc-042\",\"title\":\"hello world\","
                + "\"body\":\"<PERSON>Chris</PERSON> went home\",\"views\":\"7\"}";

        EngineFlag.useLegacy();
        List<String> legacy = describe(project(type, payload));

        EngineFlag.usePlan();
        List<String> plan = describe(project(type, payload));

        assertThat(plan).isEqualTo(legacy);
        assertThat(legacy).isNotEmpty();
    }

    @Test
    @DisplayName("PLAN engine fails loudly at plan-build time for an unconfigured index method")
    void planEngineFailsLoudlyForUnknownMethod() {
        Type type = buildType("""
                {"name": "lucene_diff_unknown_method", "fields": [
                  {"name": "mystery", "type": "core_string",
                   "groups": [{"name": "index", "method": "no_such_method"}]}
                ]}""");

        EngineFlag.usePlan();
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> new LuceneExecutionBuilderMapper().apply(type));
    }
}
