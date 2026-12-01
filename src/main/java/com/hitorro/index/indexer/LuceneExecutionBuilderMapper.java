/*
 * Copyright (c) 2006-2025 Chris Collins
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

import com.hitorro.jsontypesystem.BaseT;
import com.hitorro.jsontypesystem.Type;
import com.hitorro.jsontypesystem.executors.BaseProjectionFactoryMapper;
import com.hitorro.jsontypesystem.executors.ExecutionBuilder;
import com.hitorro.jsontypesystem.grouppredicates.GroupNameFilter;
import com.hitorro.jsontypesystem.projections.plan.ErrorPolicy;
import com.hitorro.jsontypesystem.projections.plan.ProjectionKindRegistry;
import com.hitorro.util.core.iterator.mappers.BaseMapper;

import java.util.function.Predicate;

/**
 * Mapper for building Lucene execution plans from Type definitions.
 * Similar to IndexExecutionBuilderMapper but for Lucene indexing.
 */
public class LuceneExecutionBuilderMapper extends BaseProjectionFactoryMapper<LuceneIndexerAction> {
    public static BaseMapper<Type, ExecutionBuilder> me = new LuceneExecutionBuilderMapper();

    static {
        // HITORRO-4: hitorro-index adding its own backend-specific kind ("lucene") to the one
        // cross-module registration point jsontypesystem's Type.java now drives its static block
        // from, instead of jsontypesystem needing to know Lucene exists. Triggered by the static
        // reference to `me` above/below (and by JVSLuceneIndexWriter's own `me` reference), which
        // forces this class's static initializer to run before anyone looks "lucene" up.
        ProjectionKindRegistry.register("lucene",
                () -> (Predicate<BaseT>) GroupNameFilter.indexFilter,
                LuceneIndexerFactory::new,
                ErrorPolicy.FAIL,
                PlanLuceneIndexerFactory::new);
    }

    public LuceneExecutionBuilderMapper() {
        predicate = (Predicate<BaseT>) GroupNameFilter.indexFilter;
    }

    @Override
    protected boolean supportsPlanEngine() {
        // HITORRO-4: real Lucene indexing is ported to the PLAN engine (PlanLuceneIndexerAction +
        // LuceneSink) and differentially proven against the legacy LuceneIndexerAction path by
        // LuceneIndexProjectionDifferentialTest over the demo corpus.
        return true;
    }

    @Override
    @SuppressWarnings("unchecked")
    public ExecutionBuilder<LuceneIndexerAction> getFactory() {
        // Both LuceneIndexerAction and PlanLuceneIndexerAction are plain ExecutorActions stored in
        // an untyped ExecutorAction[] by ExecutionNode (same cast the jsontypesystem
        // IndexExecutionBuilderMapper already relies on) -- nothing downstream narrows an element
        // back to LuceneIndexerAction specifically.
        if (usePlanEngine()) {
            return new ExecutionBuilder(new PlanLuceneIndexerFactory());
        }
        return new ExecutionBuilder(new LuceneIndexerFactory());
    }
}
