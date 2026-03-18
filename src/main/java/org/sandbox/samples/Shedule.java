package org.sandbox.samples;

import java.util.List;
import java.util.Map;

class Schedule {
    Long restId;
    Map<String, List<Interval>> scheduleMap;

    public Schedule(Long id, Map<String, List<Interval>> timings) {
        this.restId = id;
        scheduleMap = timings;
    }
}

class Interval {
    String startTime;
    String endTime;

    public Interval(String time1, String time2) {
        this.startTime = time1;
        this.endTime = time2;
    }
}


class Task {
    boolean isWorking(Schedule schedule) {
        var daySchedule = schedule.scheduleMap.get(currDay());
        if (daySchedule == null) {
            return false;
        }

        for (var interv : daySchedule) {
            if (isBetween(currTime(), interv.startTime, interv.endTime)) {
                return true;
            }
        }

        return false;
    }

    boolean isBetween(String currTime, String startTime, String endTime) {
        if (endTime.compareTo(startTime) < 0) { // interv: 11:00 - 01:00
            return isBetween(currTime, startTime, "23:59") ||
                    isBetween(currTime, "00:00", endTime);
        }
        // currTime >= startTime && currTime <= endTime
        return currTime.compareTo(startTime) >= 0 &&
                currTime.compareTo(endTime) <= 0;
    }

    String currDay() {
        return "Wednesday";
    }

    String currTime() {
        return "19:15";
    }
}

class Main {
    public static void main(String[] args) {
        List<Interval> intervals = List.of(
                new Interval("10:00", "13:00"),
                new Interval("14:00", "01:00")
        );
        Schedule schedule = new Schedule(1L,
                Map.of("Wednesday", intervals)
        );

        System.out.println(new Task().isWorking(schedule));
    }
}