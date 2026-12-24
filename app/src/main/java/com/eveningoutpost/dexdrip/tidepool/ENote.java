package com.eveningoutpost.dexdrip.tidepool;

import com.google.gson.annotations.Expose;
import java.util.HashMap;
import java.util.Map;

public class ENote extends BaseElement {

    @Expose
    public Map<String, Object> dose;

    @Expose
    public Map<String, Object> formulation;

    public ENote(final long timestamp, final String uuid, final String text) {
        this.type = "insulin";
        this.dose = new HashMap<>();
        this.dose.put("total", 0.0);
        this.dose.put("units", "Units");
        this.formulation = new HashMap<>();
        this.formulation.put("name", text);
        populate(timestamp, uuid);
    }
}
