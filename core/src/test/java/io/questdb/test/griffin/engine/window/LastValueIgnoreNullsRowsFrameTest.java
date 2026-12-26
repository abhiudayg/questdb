/*******************************************************************************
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

package io.questdb.test.griffin.engine.window;

import io.questdb.std.Rnd;
import io.questdb.std.str.StringSink;
import io.questdb.test.AbstractCairoTest;
import io.questdb.test.tools.TestUtils;
import org.junit.Test;

public class LastValueIgnoreNullsRowsFrameTest extends AbstractCairoTest {
    private static final String[] COLUMNS = {"d", "l", "t", "dt", "d8", "d16", "d32", "d64", "d128", "d256"};
    private static final int[][] FRAMES = {{1, 0}, {3, 0}, {16, 0}, {1, 1}, {5, 1}, {5, 2}, {5, 5}, {16, 3}, {Integer.MAX_VALUE, 1}, {Integer.MAX_VALUE, 3}};
    private static final int GROUPS = 3;
    private static final int ROWS = 600;

    @Test
    public void testMatchesModelForEveryType() throws Exception {
        assertMemoryLeak(() -> {
            final Rnd rnd = TestUtils.generateRandom(LOG);
            execute("CREATE TABLE tab (ts TIMESTAMP, g INT, d DOUBLE, l LONG, t TIMESTAMP, dt DATE, " +
                    "d8 DECIMAL(2,0), d16 DECIMAL(4,0), d32 DECIMAL(9,0), d64 DECIMAL(18,0), " +
                    "d128 DECIMAL(38,0), d256 DECIMAL(76,0)) TIMESTAMP(ts) PARTITION BY DAY");
            final Integer[] values = new Integer[ROWS];
            final int[] groups = new int[ROWS];
            final StringSink insert = new StringSink();
            insert.put("INSERT INTO tab VALUES ");
            int gap = 1;
            for (int i = 0; i < ROWS; i++) {
                if (i % 50 == 0) {
                    gap = 1 + rnd.nextInt(40);
                }
                groups[i] = rnd.nextInt(GROUPS);
                values[i] = rnd.nextInt(gap) == 0 ? rnd.nextInt(3) : null;
                insert.put(i == 0 ? "(" : ",(").put(i).put(',').put(groups[i]);
                final String value = values[i] == null ? "NULL" : Integer.toString(values[i]);
                insert.put(',').put(value).put(',').put(value)
                        .put(',').put(value).put("::TIMESTAMP,").put(value).put("::DATE");
                for (int c = 4; c < COLUMNS.length; c++) {
                    insert.put(',').put(value);
                    if (values[i] != null) {
                        insert.put('m');
                    }
                }
                insert.put(')');
            }
            execute(insert);

            final StringSink expected = new StringSink();
            for (int[] frame : FRAMES) {
                for (boolean isPartitioned : new boolean[]{false, true}) {
                    expected.clear();
                    expected.put("w\n");
                    for (int i = 0; i < ROWS; i++) {
                        final Integer value = model(values, groups, i, frame[0], frame[1], isPartitioned);
                        if (value == null) {
                            expected.put("null");
                        } else {
                            expected.put(value.intValue());
                        }
                        expected.put('\n');
                    }
                    final String over = (isPartitioned ? "PARTITION BY g " : "") + "ORDER BY ts ROWS BETWEEN "
                            + (frame[0] == Integer.MAX_VALUE ? "UNBOUNDED" : frame[0]) + " PRECEDING AND " + (frame[1] == 0 ? "CURRENT ROW" : frame[1] + " PRECEDING");
                    for (String column : COLUMNS) {
                        assertQuery("SELECT w::LONG w FROM (SELECT last_value(" + column + ") IGNORE NULLS OVER ("
                                + over + ") w FROM tab)")
                                .noLeakCheck()
                                .noRandomAccess()
                                .expectSize()
                                .returns(expected);
                    }
                }
            }
        });
    }

    private static Integer model(Integer[] values, int[] groups, int row, int lo, int hi, boolean isPartitioned) {
        int distance = 0;
        for (int i = row; i >= 0 && distance <= lo; i--) {
            if (isPartitioned && groups[i] != groups[row]) {
                continue;
            }
            if (distance >= hi && values[i] != null) {
                return values[i];
            }
            distance++;
        }
        return null;
    }
}
