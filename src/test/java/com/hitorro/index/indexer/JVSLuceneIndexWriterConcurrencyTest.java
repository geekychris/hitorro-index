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

import com.hitorro.index.config.IndexConfig;
import com.hitorro.index.search.JVSLuceneSearcher;
import com.hitorro.index.search.SearchResult;
import com.hitorro.jsontypesystem.JVS;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * HITORRO-4: {@link JVSLuceneIndexWriter} used to wrap every public method
 * ({@code indexDocument}, {@code indexDocuments}, {@code updateDocument},
 * {@code deleteDocument}, {@code deleteAll}, {@code commit}, {@code flush},
 * {@code close}) in a write-lock-only {@code ReentrantReadWriteLock} -- i.e.
 * a plain mutex serializing calls into an already-thread-safe Lucene
 * {@link org.apache.lucene.index.IndexWriter}. That lock has been removed.
 *
 * <p>This test pins the behavior the lock was never actually needed for:
 * many threads calling {@code indexDocument}/{@code indexDocuments}
 * concurrently against a single {@code JVSLuceneIndexWriter} must still
 * result in every document being committed and retrievable, because
 * {@code IndexWriter} already serializes/coordinates its own internal
 * state without help from an external mutex.</p>
 */
class JVSLuceneIndexWriterConcurrencyTest {

    @Test
    void concurrentIndexingFromManyThreadsCommitsAllDocuments() throws Exception {
        final int threadCount = 8;
        final int docsPerThread = 50;
        final int totalDocs = threadCount * docsPerThread;

        IndexConfig config = IndexConfig.inMemory().build();
        AtomicInteger idSeq = new AtomicInteger();

        try (JVSLuceneIndexWriter writer = new JVSLuceneIndexWriter(config)) {
            ExecutorService pool = Executors.newFixedThreadPool(threadCount);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(threadCount);
            List<Throwable> errors = new ArrayList<>();

            for (int t = 0; t < threadCount; t++) {
                final boolean useBatchApi = (t % 2 == 0);
                pool.submit(() -> {
                    try {
                        startLatch.await();
                        if (useBatchApi) {
                            List<JVS> batch = new ArrayList<>();
                            for (int i = 0; i < docsPerThread; i++) {
                                batch.add(newDoc(idSeq.incrementAndGet()));
                            }
                            writer.indexDocuments(batch);
                        } else {
                            for (int i = 0; i < docsPerThread; i++) {
                                writer.indexDocument(newDoc(idSeq.incrementAndGet()));
                            }
                        }
                    } catch (Throwable e) {
                        synchronized (errors) {
                            errors.add(e);
                        }
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            assertTrue(doneLatch.await(60, TimeUnit.SECONDS), "All indexing threads should finish within timeout");
            pool.shutdown();

            assertTrue(errors.isEmpty(), "No thread should throw while indexing concurrently: " + errors);

            writer.commit();
        }

        try (JVSLuceneSearcher searcher = JVSLuceneSearcher.builder().config(config).build()) {
            SearchResult result = searcher.search("content:concurrent", 0, totalDocs + 10);
            assertEquals(totalDocs, result.getTotalHits(),
                    "Every document indexed from all threads should be committed and retrievable");
        }
    }

    private static JVS newDoc(int n) {
        JVS doc = new JVS();
        doc.set("id", "doc" + n);
        doc.set("title", "Concurrent Document " + n);
        doc.set("content", "concurrent indexing content for document number " + n);
        return doc;
    }
}
