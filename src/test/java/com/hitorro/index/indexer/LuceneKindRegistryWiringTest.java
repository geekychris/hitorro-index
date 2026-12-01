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
import com.hitorro.index.testsupport.HtTestConfig;
import com.hitorro.jsontypesystem.JVS;
import com.hitorro.jsontypesystem.Type;
import com.hitorro.jsontypesystem.executors.ExecutionBuilder;
import com.hitorro.jsontypesystem.projections.plan.ProjectionKindRegistry;
import com.hitorro.util.json.JsonMappers;
import com.hitorro.util.json.String2JsonMapper;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.IndexableField;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HITORRO-4: hitorro-index adds its own "lucene" kind to jsontypesystem's
 * {@link ProjectionKindRegistry} (see the static block in {@link LuceneExecutionBuilderMapper})
 * instead of jsontypesystem needing to know Lucene exists — proving the single-registration-point
 * requirement reaches across the module boundary, not just inside jsontypesystem itself.
 */
@DisplayName("Lucene \"lucene\" kind self-registers with ProjectionKindRegistry")
class LuceneKindRegistryWiringTest {

    private static final String2JsonMapper jsonMapper = new String2JsonMapper();

    @BeforeAll
    static void loadFieldTypes() throws Exception {
        LuceneFieldTypes.getInstance().loadFrom(JsonMappers.json().readTree("""
                {"fields": [
                  {"name": "identifier", "i18n": false, "isid": true, "stored": true, "indexed": true, "tokenized": false, "docValues": true}
                ]}"""));
        // Load Type first, so "lucene" registers after Type's static initialiser has run (the case
        // projectionCacheSeesTheLateLuceneKind checks). In other test classes Type may already be
        // loaded; either way the order here is Type, then the "lucene" registration.
        assertThat(Type.projectionCache).isNotNull();
        // Touching LuceneExecutionBuilderMapper (indirectly, via JVSLuceneIndexWriter's own static
        // field in real use, or directly here) runs its static registration block.
        Class.forName(LuceneExecutionBuilderMapper.class.getName());
    }

    private static Type buildType(String json) {
        Type t = new Type();
        t.init(jsonMapper.apply(json));
        return t;
    }

    private static Document project(ExecutionBuilder builder, String sourceJson) throws Exception {
        JVS source = JVS.read(sourceJson);
        LuceneProjectionContext lpc = new LuceneProjectionContext(source);
        builder.getExecutor().project(lpc);
        return lpc.getDocument();
    }

    @Test
    @DisplayName("\"lucene\" is registered")
    void luceneKindIsRegistered() {
        assertThat(ProjectionKindRegistry.isRegistered("lucene")).isTrue();
    }

    @Test
    @DisplayName("Type.projectionCache resolves \"lucene\", although it registers after Type has loaded")
    void projectionCacheSeesTheLateLuceneKind() {
        // Type's static initialiser used to copy the registry once, before this module's static
        // block had registered "lucene", so Type.projectionCache.get("lucene") returned null.
        assertThat(Type.projectionCache.get("lucene")).isNotNull();
    }

    @Test
    @DisplayName("ProjectionKindRegistry.compile(\"lucene\", type) produces the same Lucene field as the direct mapper")
    void compiledPlanMatchesDirectMapper() throws Exception {
        HtTestConfig.assumeCoreTypes();
        Type type = buildType("""
                {"name": "lucene_registry_wiring_test", "fields": [
                  {"name": "did", "type": "core_string",
                   "groups": [{"name": "index", "method": "identifier"}]}
                ]}""");

        ExecutionBuilder directPlan = new LuceneExecutionBuilderMapper().apply(type);
        Document directDoc = project(directPlan, "{\"did\":\"doc-001\"}");

        ExecutionBuilder registryPlan = ProjectionKindRegistry.compile("lucene", type);
        Document registryDoc = project(registryPlan, "{\"did\":\"doc-001\"}");

        IndexableField direct = fieldNamed(directDoc, "did.identifier_s");
        IndexableField viaRegistry = fieldNamed(registryDoc, "did.identifier_s");
        assertThat(direct).isNotNull();
        assertThat(viaRegistry).isNotNull();
        assertThat(viaRegistry.stringValue()).isEqualTo(direct.stringValue());
        assertThat(viaRegistry.getClass()).isEqualTo(direct.getClass());
    }

    private static IndexableField fieldNamed(Document doc, String name) {
        for (IndexableField f : doc.getFields()) {
            if (f.name().equals(name)) {
                return f;
            }
        }
        return null;
    }
}
