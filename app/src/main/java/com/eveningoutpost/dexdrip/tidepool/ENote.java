package com.eveningoutpost.dexdrip.tidepool;

import com.google.gson.annotations.Expose;

public class ENote extends BaseElement {

    @Expose
    public String activityType;

    @Expose
    public String activityTypeOther;

    public ENote(final long timestamp, final String uuid, final String text) {
        this.type = "physicalActivity";
        this.activityType = "other";
        this.activityTypeOther = (text != null && text.length() > 100) ? text.substring(0, 100) : text;
        populate(timestamp, uuid);
    }
}
