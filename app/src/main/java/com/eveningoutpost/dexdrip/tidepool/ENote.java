package com.eveningoutpost.dexdrip.tidepool;

import com.google.gson.annotations.Expose;

public class ENote extends BaseElement {

    @Expose
    public String messagetext;

    public ENote(final long timestamp, final String uuid, final String text) {
        this.type = "note";
        this.messagetext = text;
        populate(timestamp, uuid);
    }
}
