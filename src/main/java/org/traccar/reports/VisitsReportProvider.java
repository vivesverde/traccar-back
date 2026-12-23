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
package org.traccar.reports;

import jakarta.inject.Inject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traccar.geofence.GeofenceCircle;
import org.traccar.geofence.GeofenceGeometry.Coordinate;
import org.traccar.model.Device;
import org.traccar.model.Geofence;
import org.traccar.model.Position;
import org.traccar.model.Server;
import org.traccar.model.User;
import org.traccar.reports.common.VisitDetector;
import org.traccar.storage.Storage;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import java.text.ParseException;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * Geofences (clients) that any vehicle passed by in a period.
 */
public class VisitsReportProvider {

    private static final Logger LOGGER = LoggerFactory.getLogger(VisitsReportProvider.class);

    // A day can last 25 hours where daylight saving time is used
    private static final long MAX_PERIOD_MILLIS = 25 * 60 * 60 * 1000;

    // Shared with the automatic confirmation of the web application
    private static final String RADIUS_ATTRIBUTE = "routeAutoConfirmRadius";
    private static final double DEFAULT_RADIUS_METERS = 20;
    private static final double MIN_RADIUS_METERS = 10;
    private static final double MAX_RADIUS_METERS = 100;

    private final Storage storage;

    @Inject
    public VisitsReportProvider(Storage storage) {
        this.storage = storage;
    }

    /**
     * Every device counts, even those the user has no access to. Otherwise, clients that were attended would be
     * reported as unattended. Only identifiers of geofences the user has access to are returned.
     */
    public Collection<Long> getObjects(long userId, Date from, Date to) throws StorageException {
        if (from == null || to == null || to.before(from) || to.getTime() - from.getTime() > MAX_PERIOD_MILLIS) {
            throw new IllegalArgumentException("Period has to be one day at most");
        }

        VisitDetector detector = new VisitDetector(getPoints(userId), getRadius());
        for (Device device : storage.getObjects(Device.class, new Request(new Columns.Include("id")))) {
            detector.startTrack();
            try (var positions = storage.getObjectsStream(Position.class, new Request(
                    new Columns.Include("fixTime", "valid", "latitude", "longitude", "accuracy"),
                    new Condition.And(
                            new Condition.Equals("deviceId", device.getId()),
                            new Condition.Between("fixTime", from, to)),
                    new Order("fixTime")))) {
                positions.forEach(detector::process);
            }
        }
        return detector.getVisited();
    }

    private Map<Long, Coordinate> getPoints(long userId) throws StorageException {
        Map<Long, Coordinate> points = new HashMap<>();
        for (Geofence geofence : storage.getObjects(Geofence.class, new Request(
                new Columns.Include("id", "area"),
                new Condition.Permission(User.class, userId, Geofence.class)))) {
            String area = geofence.getArea();
            if (area != null && area.startsWith("CIRCLE")) {
                try {
                    points.put(geofence.getId(), new GeofenceCircle(area).getCenter());
                } catch (ParseException e) {
                    LOGGER.warn("Geofence {} has an invalid area", geofence.getId());
                }
            }
        }
        return points;
    }

    private double getRadius() throws StorageException {
        Server server = storage.getObject(Server.class, new Request(new Columns.All()));
        double radius = server.getDouble(RADIUS_ATTRIBUTE);
        return radius >= MIN_RADIUS_METERS && radius <= MAX_RADIUS_METERS ? radius : DEFAULT_RADIUS_METERS;
    }

}
