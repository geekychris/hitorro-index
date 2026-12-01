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
import com.hitorro.index.config.LuceneFieldTypes;
import com.hitorro.jsontypesystem.Field;
import com.hitorro.jsontypesystem.Group;
import com.hitorro.jsontypesystem.executors.ExecutionBuilder;
import com.hitorro.jsontypesystem.executors.ExecutorAction;
import com.hitorro.jsontypesystem.executors.ProjectionContext;
import com.hitorro.util.core.Log;
import com.hitorro.util.core.string.Fmt;
import com.hitorro.util.json.keys.propaccess.Propaccess;
import com.hitorro.util.json.keys.propaccess.PropaccessError;

/**
 * HITORRO-4: the PLAN-engine equivalent of {@link LuceneIndexerAction}. Same
 * {@link LuceneFieldType}/method/lang/isMulti field-name convention, resolved once at plan-build
 * time exactly like the legacy class (which now also fails loudly for a missing field type —
 * see {@link LuceneIndexerAction}'s constructor), but writes through {@link LuceneSink}
 * ({@link com.hitorro.jsontypesystem.projections.plan.IndexSink}) instead of calling
 * {@code LuceneProjectionContext.addField} directly — same call, one more layer of indirection so
 * Lucene participates in the shared IndexSink SPI other backends (Solr) also implement.
 */
public class PlanLuceneIndexerAction implements ExecutorAction<ExecutionBuilder> {
    private final Field field;
    private final Group group;
    private final LuceneFieldType lft;

    public PlanLuceneIndexerAction(final Field field, Group group, final Propaccess path) {
        this.group = group;
        this.field = field;
        LuceneFieldTypes lfts = LuceneFieldTypes.getInstance();
        String method = group.getMethod();
        lft = lfts.get(method);
        if (lft == null) {
            throw new IllegalStateException(Fmt.S(
                    "Cannot build PLAN Lucene index plan for field '%s' (path %s): index method '%s' "
                            + "has no entry in lucene_fields.json. A plan built with a null field type "
                            + "would silently skip this field on every subsequent projection call "
                            + "instead of failing at build time.", field.getName(), path, method));
        }
    }

    @Override
    public void project(final ProjectionContext pc, final Propaccess path, final boolean isMulti, final String lang) {
        if (!(pc instanceof LuceneProjectionContext lpc)) {
            throw new IllegalArgumentException(
                    "ProjectionContext must be LuceneProjectionContext for Lucene indexing");
        }
        try {
            JsonNode val = lpc.source.get(path);
            if (val != null && !val.isNull()) {
                lpc.sb.setLength(0);
                path.getPathSansIndex(lpc.sb);
                lft.get(lpc.sb, lang, isMulti);
                String fieldName = lpc.sb.toString();
                new LuceneSink(lpc, lft).emit(fieldName, val, lang, isMulti);
            }
        } catch (PropaccessError propaccessError) {
            Log.util.error("PlanLuceneIndexerAction projection failed for path %s: %s",
                    path, propaccessError.getMessage());
        }
    }

    public LuceneFieldType getFieldType() {
        return lft;
    }

    public Group getGroup() {
        return group;
    }

    public Field getField() {
        return field;
    }
}
