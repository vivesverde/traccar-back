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

import org.traccar.geofence.GeofenceGeometry.Coordinate;
import org.traccar.helper.DistanceCalculator;
import org.traccar.model.Position;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Finds the points a vehicle passed by. Same rules as the automatic confirmation of the web application
 * (proximityDetector.js), so the report matches what the driver sees.
 */
public class VisitDetector {

    private static final double MAX_ACCURACY_METERS = 30;
    // Farther or older than this, two fixes do not describe a continuous path (GPS jump or pause)
    private static final long MAX_SEGMENT_MILLIS = 15 * 1000;
    private static final double MAX_SEGMENT_METERS = 300;

    private final double radius;
    private final Map<Long, Coordinate> pending;
    private final Set<Long> visited = new HashSet<>();

    private Position previous;

    public VisitDetector(Map<Long, Coordinate> points, double radius) {
        this.pending = new HashMap<>(points);
        this.radius = radius;
    }

    /** Has to be called before processing the positions of another device. */
    public void startTrack() {
        previous = null;
    }

    /** Positions of a device have to be ordered by time. */
    public void process(Position position) {
        if (!position.getValid() || position.getAccuracy() > MAX_ACCURACY_METERS) {
            return;
        }

        // Flat projection in meters around the current position, accurate enough for a few hundred meters
        double startX = 0;
        double startY = 0;
        if (isContinuous(previous, position)) {
            startX = projectX(position, previous.getLongitude());
            startY = projectY(position, previous.getLatitude());
        }
        previous = position;

        double maxLatitudeDelta = DistanceCalculator.getLatitudeDelta(Math.abs(startY) + radius);
        Iterator<Map.Entry<Long, Coordinate>> iterator = pending.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Coordinate point = entry.getValue();
            if (Math.abs(point.lat() - position.getLatitude()) > maxLatitudeDelta) {
                continue;
            }
            double x = projectX(position, point.lon());
            double y = projectY(position, point.lat());
            if (distanceToPath(x, y, startX, startY) <= radius) {
                visited.add(entry.getKey());
                iterator.remove();
            }
        }
    }

    public Set<Long> getVisited() {
        return visited;
    }

    private static boolean isContinuous(Position previous, Position current) {
        if (previous == null) {
            return false;
        }
        long elapsed = current.getFixTime().getTime() - previous.getFixTime().getTime();
        return elapsed >= 0 && elapsed < MAX_SEGMENT_MILLIS
                && DistanceCalculator.distance(previous, current) < MAX_SEGMENT_METERS;
    }

    private static double projectX(Position origin, double longitude) {
        return (longitude - origin.getLongitude()) / DistanceCalculator.getLongitudeDelta(1, origin.getLatitude());
    }

    private static double projectY(Position origin, double latitude) {
        return (latitude - origin.getLatitude()) / DistanceCalculator.getLatitudeDelta(1);
    }

    // Distance from the point to the path that ends at the origin of the projection
    private static double distanceToPath(double x, double y, double startX, double startY) {
        double lengthSquared = startX * startX + startY * startY;
        double ratio = lengthSquared > 0
                ? Math.max(0, Math.min(1, (x * startX + y * startY) / lengthSquared)) : 0;
        return Math.hypot(x - ratio * startX, y - ratio * startY);
    }

}
