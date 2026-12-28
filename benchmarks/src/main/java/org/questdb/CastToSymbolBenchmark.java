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
import io.questdb.cairo.sql.Record;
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
 * Measures a numeric cast to SYMBOL over 10M rows for different value shapes.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 2, time = 3)
@Measurement(iterations = 3, time = 3)
@Fork(1)
public class CastToSymbolBenchmark {

    @Param({
            "x::int",
            "(x % 1_000_000)::int",
            "((x % 1_000) * 1_024)::int",
            "rnd_int()",
            "(CASE WHEN x % 2 = 0 THEN x ELSE x + 1_000_000_000 END)::int",
            "x"
    })
    public String value;

    private SqlExecutionContext context;
    private CairoEngine engine;
    private RecordCursorFactory factory;
    private java.nio.file.Path root;

    public static void main(String[] args) throws RunnerException {
        new Runner(new OptionsBuilder().include(CastToSymbolBenchmark.class.getSimpleName()).build()).run();
    }

    @Benchmark
    public long run() throws SqlException {
        long length = 0;
        try (RecordCursor cursor = factory.getCursor(context)) {
            final Record record = cursor.getRecord();
            while (cursor.hasNext()) {
                length += record.getInt(0);
            }
        }
        return length;
    }

    @Setup(Level.Trial)
    public void setUp() throws IOException, SqlException {
        root = java.nio.file.Files.createTempDirectory("qdb-cast-symbol");
        engine = new CairoEngine(new DefaultCairoConfiguration(root.toString()));
        context = new SqlExecutionContextImpl(engine, 1).with(AllowAllSecurityContext.INSTANCE, null);
        engine.execute("CREATE TABLE t AS (SELECT " + value + " v FROM long_sequence(10_000_000))", context);
        factory = engine.select("SELECT max(length(v::symbol)) FROM t", context);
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
