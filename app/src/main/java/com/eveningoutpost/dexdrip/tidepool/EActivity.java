package com.eveningoutpost.dexdrip.tidepool;

import com.google.gson.annotations.Expose;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class EActivity extends BaseElement {

    @Expose
    public String name;

    @Expose
    public String reportedIntensity;

    @Expose
    public Map<String, Object> duration;

    public EActivity(final long timestamp, final String uuid, final int steps, final int dailyTotal) {
        this.type = "physicalActivity";
        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm [dd.MM]", Locale.US);
        this.name = fmt.format(new Date(timestamp)) + " | +" + steps + " steps (Total: " + dailyTotal + ")";
        this.reportedIntensity = (steps >= 1500) ? "high" : ((steps >= 500) ? "medium" : "low");
        int mins = Math.max(5, Math.round(steps / 100.0f));
        this.duration = new HashMap<>();
        this.duration.put("units", "minutes");
        this.duration.put("value", mins);
        populate(timestamp, uuid);
    }
}
