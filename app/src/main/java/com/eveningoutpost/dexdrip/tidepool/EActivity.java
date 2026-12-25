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

        @Expose
    public Map<String, Object> distance;

    @Expose
    public Map<String, Object> energy;

    public EActivity(final long startTs, final long endTs, final String uuid, final int steps, final int dailyTotal) {
        this.type = "physicalActivity";
        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm [dd.MM]", Locale.US);
        this.name = fmt.format(new Date(startTs)) + " | +" + steps + " steps (Total: " + dailyTotal + ")";

        int mins = Math.max(5, (int) Math.round((endTs - startTs) / 60000.0));
        double pace = (double) steps / mins;
        this.reportedIntensity = (pace >= 110) ? "high" : ((pace >= 65) ? "moderate" : "low");

        this.duration = new HashMap<>();
        this.duration.put("units", "minutes");
        this.duration.put("value", mins);

        if (steps > 0) {
            this.distance = new HashMap<>();
            this.distance.put("units", "kilometers");
            this.distance.put("value", Math.round(steps * 0.075) / 100.0);

            this.energy = new HashMap<>();
            this.energy.put("units", "kilocalories");
            this.energy.put("value", Math.round(steps * 0.04));
        }

        populate(startTs, uuid);
    }
}
