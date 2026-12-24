package com.eveningoutpost.dexdrip.tidepool;

import com.google.gson.annotations.Expose;
import java.util.HashMap;
import java.util.Map;

public class ENote extends BaseElement {

    @Expose
    public String subType;

    @Expose
    public String status;

    @Expose
    public String reason;

    @Expose
    public Map<String, String> payload;

    public ENote(final long timestamp, final String uuid, final String text) {
        this.type = "deviceEvent";
        this.subType = "status";
        this.status = "resumed";
        this.reason = text;
        this.payload = new HashMap<>();
        this.payload.put("note", text);
        populate(timestamp, uuid);
    }
}
