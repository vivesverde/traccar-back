/*
 * Copyright 2026 Anton Tananaev (anton@traccar.org)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.traccar.reports.common;

import org.junit.jupiter.api.Test;
import org.traccar.geofence.GeofenceGeometry.Coordinate;
import org.traccar.model.Position;

import java.util.Date;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class VisitDetectorTest {

    private static final double LATITUDE = 3.5;
    private static final double LONGITUDE = -76.3;

    // Point 1 is the origin and point 2 is 200 m north of it
    private final VisitDetector detector = new VisitDetector(
            Map.of(1L, coordinate(0), 2L, coordinate(200)), 10);

    private static Coordinate coordinate(double north) {
        return new Coordinate(LATITUDE + north / 111320, LONGITUDE);
    }

    private static Position position(long seconds, double north, double east) {
        Position position = new Position();
        position.setValid(true);
        position.setFixTime(new Date(seconds * 1000));
        position.setLatitude(LATITUDE + north / 111320);
        position.setLongitude(LONGITUDE + east / (111320 * Math.cos(Math.toRadians(LATITUDE))));
        position.setAccuracy(5);
        return position;
    }

    @Test
    public void testRadius() {
        detector.process(position(0, 11, 0));
        assertEquals(Set.of(), detector.getVisited());
        detector.process(position(100, 0, 9));
        assertEquals(Set.of(1L), detector.getVisited());
    }

    @Test
    public void testPathBetweenPositions() {
        detector.process(position(0, 100, 0));
        detector.process(position(10, 290, 0));
        assertEquals(Set.of(2L), detector.getVisited());
    }

    @Test
    public void testParallelStreet() {
        detector.process(position(0, 100, 15));
        detector.process(position(10, 290, 15));
        assertEquals(Set.of(), detector.getVisited());
    }

    @Test
    public void testPauseAndJump() {
        detector.process(position(0, 100, 0));
        detector.process(position(20, 290, 0));
        detector.process(position(25, -100, 0));
        assertEquals(Set.of(), detector.getVisited());
    }

    @Test
    public void testDifferentDevicesAreNotConnected() {
        detector.process(position(0, 100, 0));
        detector.startTrack();
        detector.process(position(10, 290, 0));
        assertEquals(Set.of(), detector.getVisited());
    }

    @Test
    public void testUnreliablePositions() {
        Position inaccurate = position(0, 0, 0);
        inaccurate.setAccuracy(31);
        detector.process(inaccurate);
        Position invalid = position(5, 0, 0);
        invalid.setValid(false);
        detector.process(invalid);
        assertEquals(Set.of(), detector.getVisited());
    }

}
