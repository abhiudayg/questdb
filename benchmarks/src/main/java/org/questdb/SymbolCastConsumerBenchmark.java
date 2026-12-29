/*+*****************************************************************************
 *     ___                  _   ____  ____
 *    / _ \ _   _  ___  ___| |_|  _ \| __ )
 *   | | | | | | |/ _ \/ __| __| | | |  _ \
 *   | |_| | |_| |  __/\__ \ |_| |_| | |_) |
 *    \__\_\\__,_|\___||___/\__|____/|____/
 *
 *  Copyright (c) 2014-2019 Appsicle
 *  Copyright (c) 2019-2026 QuestDB
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 ******************************************************************************/

package org.questdb;

import io.questdb.cairo.CairoEngine;
import io.questdb.cairo.DefaultCairoConfiguration;
import io.questdb.cairo.security.AllowAllSecurityContext;
import io.questdb.cairo.sql.RecordCursor;
import io.questdb.cairo.sql.RecordCursorFactory;
import io.questdb.griffin.SqlException;
import io.questdb.griffin.SqlExecutionContext;
import io.questdb.griffin.SqlExecutionContextImpl;
import io.questdb.std.Files;
import io.questdb.std.Misc;
import io.questdb.std.str.Path;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Measures filters that hash the text of a cast to SYMBOL over 10M rows with 1,000 distinct values.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 2, time = 3)
@Measurement(iterations = 3, time = 3)
@Fork(3)
public class SymbolCastConsumerBenchmark {

    @Param({
            "id::symbol IN ('100001', '100002', '100003')",
            "v::symbol IN ('customer_account_reference_100001_region_eu_west_2', 'b', 'c')",
            "v::symbol IN (SELECT v FROM t LIMIT 3)",
            "length(v::symbol) = 0"
    })
    public String filter;

    private SqlExecutionContext context;
    private CairoEngine engine;
    private RecordCursorFactory factory;
    private java.nio.file.Path root;

    public static void main(String[] args) throws RunnerException {
        new Runner(new OptionsBuilder().include(SymbolCastConsumerBenchmark.class.getSimpleName()).build()).run();
    }

    @Benchmark
    public long run() throws SqlException {
        try (RecordCursor cursor = factory.getCursor(context)) {
            return cursor.hasNext() ? cursor.getRecord().getLong(0) : 0;
        }
    }

    @Setup(Level.Trial)
    public void setUp() throws IOException, SqlException {
        root = java.nio.file.Files.createTempDirectory("qdb-symbol-cast-consumer");
        engine = new CairoEngine(new DefaultCairoConfiguration(root.toString()));
        context = new SqlExecutionContextImpl(engine, 1).with(AllowAllSecurityContext.INSTANCE, null);
        engine.execute(
                "CREATE TABLE t AS (SELECT 100_000 + x % 1_000 id, " +
                        "('customer_account_reference_' || (100_000 + x % 1_000) || '_region_eu_west_2')::VARCHAR v " +
                        "FROM long_sequence(10_000_000))",
                context
        );
        factory = engine.select("SELECT count() FROM t WHERE " + filter, context);
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        factory = Misc.free(factory);
        engine = Misc.free(engine);
        try (Path path = new Path()) {
            Files.rmdir(path.of(root.toString()), true);
        }
    }
}
