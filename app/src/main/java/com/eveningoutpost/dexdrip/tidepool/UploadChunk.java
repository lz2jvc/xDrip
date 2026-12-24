package com.eveningoutpost.dexdrip.tidepool;


import static com.eveningoutpost.dexdrip.models.JoH.dateTimeText;

import com.eveningoutpost.dexdrip.models.APStatus;
import com.eveningoutpost.dexdrip.models.BgReading;
import com.eveningoutpost.dexdrip.models.BloodTest;
import com.eveningoutpost.dexdrip.models.JoH;
import com.eveningoutpost.dexdrip.models.Profile;
import com.eveningoutpost.dexdrip.models.Treatments;
import com.eveningoutpost.dexdrip.models.StepCounter;
import com.eveningoutpost.dexdrip.models.InsulinInjection;
import com.eveningoutpost.dexdrip.models.UserError;
import com.eveningoutpost.dexdrip.utilitymodels.Constants;
import com.eveningoutpost.dexdrip.utilitymodels.PersistentStore;
import com.eveningoutpost.dexdrip.utilitymodels.Pref;
import com.eveningoutpost.dexdrip.utils.LogSlider;
import com.eveningoutpost.dexdrip.utils.NamedSliderProcessor;
import java.util.LinkedList;
import java.util.List;
import java.util.UUID;
import com.eveningoutpost.dexdrip.insulin.ExponentialInsulin;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import lombok.val;

/**
 * jamorham
 * <p>
 * This class gets the next time slice of all data to upload
 */

public class UploadChunk implements NamedSliderProcessor {

    private static final String TAG = "TidepoolUploadChunk";
    private static final String LAST_UPLOAD_END_PREF = "tidepool-last-end";

    private static final long MAX_UPLOAD_SIZE = Constants.DAY_IN_MS * 7; // don't change this
    private static final long DEFAULT_WINDOW_OFFSET = Constants.MINUTE_IN_MS * 15;
    private static final long MAX_LATENCY_THRESHOLD_MINUTES = 1440; // minutes per day

    private static final boolean D = false;

    public static String getNext(final Session session) {
        session.start = getLastEnd();
        session.end = maxWindow(session.start);

        final String result = get(session.start, session.end);
        if (result != null && result.length() < 3) {
            UserError.Log.d(TAG, "No records in this time period, setting start to best end time");
            setLastEnd(Math.max(session.end, getOldestRecordTimeStamp()));
        }
        return result;
    }

    public static String get(final long start, final long end) {

        UserError.Log.d(TAG, "Syncing data between: " + dateTimeText(start) + " -> " + dateTimeText(end));
        if (end <= start) {
            UserError.Log.e(TAG, "End is <= start: " + dateTimeText(start) + " " + dateTimeText(end));
            return null;
        }
        if (end - start > MAX_UPLOAD_SIZE) {
            UserError.Log.e(TAG, "More than max range - rejecting");
            return null;
        }

        final List<BaseElement> records = new LinkedList<>();

        if (!Pref.getBooleanDefaultFalse("tidepool_no_treatments")) {
            records.addAll(getTreatments(start, end));
        }
        records.addAll(getBloodTests(start, end));
        records.addAll(getBasals(start, end));
        records.addAll(getBgReadings(start, end));
        records.addAll(getActivities(start, end));
        return JoH.defaultGsonInstance().toJson(records);
    }

    private static long getWindowSizePreference() {
        try {
            long value = (long) getLatencySliderValue(Pref.getInt("tidepool_window_latency", 0));
            return Math.max(value * Constants.MINUTE_IN_MS, DEFAULT_WINDOW_OFFSET);
        } catch (Exception e) {
            UserError.Log.e(TAG, "Reverting to default of 15 minutes due to Window Size exception: " + e);
            return DEFAULT_WINDOW_OFFSET; // default
        }
    }

    private static long maxWindow(final long last_end) {
        //UserError.Log.d(TAG, "Max window is: " + getWindowSizePreference());
        return Math.min(last_end + MAX_UPLOAD_SIZE, JoH.tsl() - getWindowSizePreference());
    }

    public static long getLastEnd() {
        long result = PersistentStore.getLong(LAST_UPLOAD_END_PREF);
        return Math.max(result, JoH.tsl() - Constants.MONTH_IN_MS * 2);
    }

    public static void setLastEnd(final long when) {
        if (when > getLastEnd()) {
            PersistentStore.setLong(LAST_UPLOAD_END_PREF, when);
            UserError.Log.d(TAG, "Updating last end to: " + dateTimeText(when));
        } else {
            UserError.Log.e(TAG, "Cannot set last end to: " + dateTimeText(when) + " vs " + dateTimeText(getLastEnd()));
        }
    }
    public static void rewindLastEnd(final long targetTime) {
        if (targetTime < getLastEnd()) {
            PersistentStore.setLong(LAST_UPLOAD_END_PREF, targetTime);
            UserError.Log.d(TAG, "Rewinding last end to: " + dateTimeText(targetTime));
        }
    }
    static List<BaseElement> getTreatments(final long start, final long end) {
        List<BaseElement> result = new LinkedList<>();
        final List<Treatments> treatments = Treatments.latestForGraph(1800, start, end);
                  List<EBasal> basals = new LinkedList<>();
        for (Treatments t : treatments) {
            double fastInsulin = 0;
            List<InsulinInjection> list = t.getInsulinInjections();
            if (list != null && !list.isEmpty()) {
                int i = 0;
                for (InsulinInjection inj : list) {
                    if (inj.isBasal()) {
                        long rawDur = (inj.getProfile() != null && inj.getProfile().getMaxEffect() >= Constants.HOUR_IN_MS)
                        ? inj.getProfile().getMaxEffect() : Constants.DAY_IN_MS;
                        long dur = Math.min(rawDur, Constants.DAY_IN_MS);
                        double rate = Math.min(35.0, Math.round((inj.getUnits() / ((double) dur / Constants.HOUR_IN_MS)) * 1000.0) / 1000.0);
                        String title = (inj.getProfile() != null) ? inj.getProfile().getName() : "Basal";
                        String uid = UUID.nameUUIDFromBytes((t.uuid + "-b-" + i).getBytes()).toString();
                        EBasal eb = new EBasal(rate, t.timestamp, dur, uid, title);
                        if (eb.isValid()) basals.add(eb);
                                       } else {
                        fastInsulin += inj.getUnits();
                    }
                    if (inj.getUnits() > 0) {
                        long effectMs = (inj.getProfile() != null && inj.getProfile().getMaxEffect() > 0)
                                ? inj.getProfile().getMaxEffect() : (inj.isBasal() ? Constants.DAY_IN_MS : Constants.HOUR_IN_MS * 4);
                        String insName = (inj.getProfile() != null) ? inj.getProfile().getName() : (inj.isBasal() ? "Basal" : "Bolus");
                        SimpleDateFormat hhmm = new SimpleDateFormat("HH:mm", Locale.US);
                        String startStr = hhmm.format(new Date(t.timestamp));
                        double hoursVal = Math.round((effectMs / (double) Constants.HOUR_IN_MS) * 10.0) / 10.0;
                        String modelTag = Boolean.TRUE.equals(ExponentialInsulin.useExponentialModel()) ? " [Bi-Exp]" : " [Linear]";
                        String timeRange = inj.isBasal()
                                ? (startStr + " (" + hoursVal + "h)")
                                : (startStr + " -> " + hhmm.format(new Date(t.timestamp + effectMs)) + " (" + hoursVal + "h)");
                        String rateTag = "";
                        if (inj.isBasal()) {
                            long dur = Math.min(effectMs, Constants.DAY_IN_MS);
                            double rateVal = Math.round((inj.getUnits() / ((double) dur / Constants.HOUR_IN_MS)) * 100.0) / 100.0;
                            rateTag = " (" + rateVal + " U/hr)";
                        }
                        String noteText = timeRange + " | " + insName + ": " + inj.getUnits() + " U" + rateTag + modelTag;
                        String noteUid = UUID.nameUUIDFromBytes((t.uuid + "-note-" + i).getBytes()).toString();
                        result.add(new ENote(t.timestamp, noteUid, noteText));
                    }
                    i++;
                }
            } else {
                fastInsulin = t.insulin;
            }
              if (t.carbs > 0) {
                double saved = t.insulin;
                t.insulin = fastInsulin;
                EWizard ew = EWizard.fromTreatment(t);
                t.insulin = saved;
                if (ew != null) result.add(ew);
                double absRate = 30;
                try { absRate = Double.parseDouble(Pref.getString("profile_carb_absorption_default", "30").replace(",", ".")); } catch (Exception ignored) {}
                long carbMs = (absRate > 0) ? (long) ((t.carbs / absRate) * Constants.HOUR_IN_MS) : (Constants.HOUR_IN_MS * 3);
                SimpleDateFormat hhmm = new SimpleDateFormat("HH:mm", Locale.US);
                double carbHours = Math.round((carbMs / (double) Constants.HOUR_IN_MS) * 10.0) / 10.0;
                String modelTag = Boolean.TRUE.equals(ExponentialInsulin.useExponentialModel()) ? " [Bi-Exp]" : " [Linear]";
                String carbNote = hhmm.format(new Date(t.timestamp)) + " -> " + hhmm.format(new Date(t.timestamp + carbMs)) + " (" + carbHours + "h) | Carbs: " + t.carbs + " g" + modelTag;
                String carbUid = UUID.nameUUIDFromBytes((t.uuid + "-carb-note").getBytes()).toString();
                result.add(new ENote(t.timestamp, carbUid, carbNote));
            } else if (fastInsulin > 0) {

                double saved = t.insulin;
                t.insulin = fastInsulin;
                EBolus eb = EBolus.fromTreatment(t);
                t.insulin = saved;
                if (eb != null) result.add(eb);
            }
        }
        basals.sort((a, b) -> Long.compare(a.timestamp, b.timestamp));
        for (int i = 0; i < basals.size(); i++) {
            EBasal cur = basals.get(i);
            if (i + 1 < basals.size()) {
                long gap = basals.get(i + 1).timestamp - cur.timestamp;
                if (gap <= 0) continue;
                    if (cur.duration > gap) {
                    if (gap < Constants.HOUR_IN_MS) continue;     
                    cur.duration = gap;
                }
            }
            if (cur.isValid()) result.add(cur);
        }
        
        return result;
    }


    // numeric limits must match max time windows

    static long getOldestRecordTimeStamp() {
        // TODO we could make sure we include records older than the first bg record for completeness

        final long start = 0;
        final long end = JoH.tsl();

        final List<BgReading> bgReadingList = BgReading.latestForGraphAsc(1, start, end);
        if (bgReadingList != null && bgReadingList.size() > 0) {
            return bgReadingList.get(0).timestamp;
        }
        return -1;
    }
    static List<EActivity> getActivities(final long start, final long end) {
        final List<EActivity> activities = new LinkedList<>();
        final List<StepCounter> raw = StepCounter.latestForGraph(5000, start - Constants.DAY_IN_MS, end);
        if (raw == null || raw.isEmpty()) return activities;
        final List<StepCounter> stepsList = StepCounter.deltaListFromMovementList(raw);
        int runningDayTotal = 0;
        long currentDayKey = -1;
        for (StepCounter sc : stepsList) {
            long dayKey = sc.timestamp / Constants.DAY_IN_MS;
            if (dayKey != currentDayKey) {
                currentDayKey = dayKey;
                runningDayTotal = 0;
            }
            if (sc.metric > 0) {
                runningDayTotal += sc.metric;
            }
            if (sc.timestamp >= start && sc.timestamp <= end && sc.metric >= 150) {
                String uid = UUID.nameUUIDFromBytes(("tidepool-steps-" + sc.timestamp).getBytes()).toString();
                activities.add(new EActivity(sc.timestamp, uid, sc.metric, runningDayTotal));
            }
        }
        return activities;
    }
    
    static List<EBloodGlucose> getBloodTests(final long start, final long end) {
        return EBloodGlucose.fromBloodTests(BloodTest.latestForGraph(1800, start, end));
    }

    static List<ESensorGlucose> getBgReadings(final long start, final long end) {
        return ESensorGlucose.fromBgReadings(BgReading.latestForGraphAsc(15000, start, end));
    }

    private static double getRateForApStatus(final APStatus apStatus) {
        if (apStatus.basal_absolute >= 0) {
            return apStatus.basal_absolute;
        }
        return Profile.getBasalRateAbsoluteFromPercent(apStatus.timestamp, apStatus.basal_percent);
    }

    static List<EBasal> getBasals(final long start, final long end) {
        final List<EBasal> basals = new LinkedList<>();
        final List<APStatus> aplistMaster = APStatus.latestForGraph(15000, start - (Constants.HOUR_IN_MS * 3), end, false);
        final List<APStatus> aplist = new LinkedList<>();
        APStatus previous = null;
        for (val apStatus : aplistMaster) {
            if (apStatus.timestamp < start) {
                previous = apStatus;
                continue;
            } else {
                // add opening record starting at start time, using previous record if suitable
                if (previous != null && apStatus.timestamp != start) {
                    previous.timestamp = start;
                    aplist.add(previous);
                    previous = null;
                }
            }
            aplist.add(apStatus);
        }

        // add opening record starting at start time, using previous record if suitable
        // but only if there were no records falling within our actual time span
        if (previous != null && aplist.size() == 0) {
            previous.timestamp = start;
            aplist.add(previous);
        }

        if (aplist.size() > 0) {
            // add closing record up to end time
            val apStatus = aplist.get(aplist.size() - 1);
            if (apStatus.timestamp < end) {
                aplist.add(new APStatus(end, apStatus.basal_percent, apStatus.basal_absolute));
            }
        }
        EBasal current = null;
        for (APStatus apStatus : aplist) {
            final double this_rate = getRateForApStatus(apStatus);

            if (current != null) {
                if (this_rate != current.rate || apStatus.timestamp == end) {
                    current.duration = apStatus.timestamp - current.timestamp;
                    UserError.Log.d(TAG, "Adding current: " + current.toS());
                    if (current.isValid()) {
                        basals.add(current);
                    } else {
                        UserError.Log.e(TAG, "Current basal is invalid: " + current.toS());
                    }
                    current = null;
                } else {
                    UserError.Log.d(TAG, "Same rate as previous basal record: " + current.rate + " " + apStatus.toS());
                }
            }
            if (current == null) {
                current = new EBasal(this_rate, apStatus.timestamp, 0, UUID.nameUUIDFromBytes(("tidepool-basal" + apStatus.timestamp).getBytes()).toString()); // start duration is 0
            }
        }
        if (D) {
            for (val b : basals) {
                UserError.Log.e(TAG, b.toS());
            }
        }
        return basals;
    }

    @Override
    public int interpolate(final String name, final int position) {
        switch (name) {
            case "latency":
                return getLatencySliderValue(position);
        }
        throw new RuntimeException("name not matched in interpolate");
    }

    private static int getLatencySliderValue(final int position) {
        return (int) LogSlider.calc(0, 300, 15, MAX_LATENCY_THRESHOLD_MINUTES, position);
    }
}
