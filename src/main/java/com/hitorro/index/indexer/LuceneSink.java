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

import tools.jackson.databind.JsonNode;
import com.hitorro.index.config.LuceneFieldType;
import com.hitorro.jsontypesystem.projections.plan.IndexSink;

/**
 * HITORRO-4: the PLAN-engine {@link IndexSink} for Lucene. Deliberately thin — it delegates
 * straight to {@link LuceneProjectionContext#addField}, the exact same field-shape logic
 * (store/tokenize/docValues from {@link LuceneFieldType}, the textmarkup XML-to-bracket rewrite,
 * the multi-valued "_m" suffix convention) that {@link LuceneIndexerAction} already calls and that
 * {@code LuceneExecutionBuilderMapperCharacterizationTest} already pins. That means the PLAN path
 * cannot drift from the legacy field-shape output: there is only one implementation of it.
 *
 * <p>{@link LuceneProjectionContext} doesn't retain the source {@link JsonNode} it's handed —
 * {@code addField} always derives a primitive {@code textValue} and discards the node — so, unlike
 * the index kind inside hitorro-jsontypesystem itself, there is no reference-vs-copy difference to
 * document for Lucene: both the legacy and PLAN Lucene paths already write primitives, never the
 * caller's node.</p>
 */
public final class LuceneSink implements IndexSink {

    private final LuceneProjectionContext context;
    private final LuceneFieldType fieldType;

    public LuceneSink(LuceneProjectionContext context, LuceneFieldType fieldType) {
        this.context = context;
        this.fieldType = fieldType;
    }

    @Override
    public void emit(String fieldName, JsonNode value, String lang, boolean isMulti) {
        context.addField(fieldName, value, fieldType, lang);
    }
}
