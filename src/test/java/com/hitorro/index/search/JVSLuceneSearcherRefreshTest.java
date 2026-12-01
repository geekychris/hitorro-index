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
package com.hitorro.index.search;

import com.hitorro.index.config.IndexConfig;
import com.hitorro.index.indexer.JVSLuceneIndexWriter;
import com.hitorro.jsontypesystem.JVS;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.store.AlreadyClosedException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * HITORRO-4: {@link JVSLuceneSearcher#refresh()} used to open a new reader
 * via {@code DirectoryReader.openIfChanged(...)}, discard it, and then open
 * yet another (redundant) reader inside the new searcher's constructor --
 * leaking both the discarded {@code newReader} and the old reader (neither
 * was ever closed).
 *
 * <p>This pins the fixed behavior: {@code refresh()} must reuse the reader
 * {@code openIfChanged} actually returned (no redundant extra open), and the
 * OLD reader must be closed once the new one is in place. We verify the old
 * reader is closed via Lucene's documented post-close behavior: a closed
 * {@link IndexReader}'s ref count drops to {@code 0} and any further access
 * throws {@link AlreadyClosedException}.</p>
 */
class JVSLuceneSearcherRefreshTest {

    @Test
    void refreshClosesOldReaderAndReturnsNewOneWhenIndexChanged() throws Exception {
        IndexConfig config = IndexConfig.inMemory().build();

        try (JVSLuceneIndexWriter writer = new JVSLuceneIndexWriter(config)) {
            JVS doc1 = new JVS();
            doc1.set("id", "doc1");
            doc1.set("content", "first document");
            writer.indexDocument(doc1);
            writer.commit();

            JVSLuceneSearcher original = JVSLuceneSearcher.builder().config(config).build();
            IndexReader originalReader = original.getIndexSearcher().getIndexReader();

            // Change the index so openIfChanged() actually returns a new reader.
            JVS doc2 = new JVS();
            doc2.set("id", "doc2");
            doc2.set("content", "second document");
            writer.indexDocument(doc2);
            writer.commit();

            JVSLuceneSearcher refreshed = original.refresh();

            assertNotSame(original, refreshed, "refresh() should return a new searcher when the index changed");
            assertNotSame(originalReader, refreshed.getIndexSearcher().getIndexReader(),
                    "The refreshed searcher must not reuse the old reader");

            // The new searcher must see both documents.
            SearchResult result = refreshed.search("content:document", 0, 10);
            assertEquals(2, result.getTotalHits(), "Refreshed searcher should see the newly committed document");

            // The OLD reader must have been closed by refresh() -- ref count 0
            // and any further use throws AlreadyClosedException per Lucene's
            // IndexReader contract.
            assertEquals(0, originalReader.getRefCount(), "Old reader should be fully closed (ref count 0) after refresh()");
            assertThrows(AlreadyClosedException.class, originalReader::leaves,
                    "Using the old reader after refresh() should throw AlreadyClosedException");

            refreshed.close();
        }
    }

    @Test
    void refreshReturnsSameInstanceWhenIndexUnchanged() throws Exception {
        IndexConfig config = IndexConfig.inMemory().build();

        try (JVSLuceneIndexWriter writer = new JVSLuceneIndexWriter(config)) {
            JVS doc = new JVS();
            doc.set("id", "doc1");
            doc.set("content", "unchanged document");
            writer.indexDocument(doc);
            writer.commit();

            try (JVSLuceneSearcher searcher = JVSLuceneSearcher.builder().config(config).build()) {
                JVSLuceneSearcher refreshed = searcher.refresh();
                assertSame(searcher, refreshed, "refresh() should return 'this' when nothing changed");
            }
        }
    }
}
