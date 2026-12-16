package com.eveningoutpost.dexdrip.insulin;

import android.util.Log;

import androidx.annotation.Keep;

import com.eveningoutpost.dexdrip.R;
import com.eveningoutpost.dexdrip.utilitymodels.Pref;
import com.eveningoutpost.dexdrip.xdrip;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.annotations.Expose;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;

public class InsulinManager {
    private static final String TAG = "InsulinManager";
    private static ArrayList<Insulin> profiles;
    private static volatile Insulin basalProfile, bolusProfile;
    private static Boolean lastUseExponential = null;

    @Keep
    class insulinDataWrapper {
        @Expose
        public ArrayList<insulinData> profiles;

        insulinDataWrapper() {
            profiles = new ArrayList<insulinData>();
        }

        public ArrayList<Insulin> getInsulinProfiles() {
            if (!checkUniquenessPPN())
                return null;
            ArrayList<Insulin> ret = new ArrayList<Insulin>();
                       for (insulinData d : profiles) {
                Insulin insulin;
                boolean useExp = Boolean.TRUE.equals(ExponentialInsulin.useExponentialModel());
                String lowerName = d.name.toLowerCase();
                if (useExp && (lowerName.equals("fiasp") || lowerName.equals("novorapid") || lowerName.equals("humalog"))) {
                    JsonObject expData = new JsonObject();
                    expData.addProperty("peak", lowerName.equals("fiasp") ? 55 : 75);
                    expData.addProperty("duration", lowerName.equals("fiasp") ? 300 : 360);
                    insulin = new ExponentialInsulin(d.name, d.displayName, d.PPN, d.concentration, expData);
                    Log.d(TAG, "initialized bi-exponential insulin " + d.displayName);
                } else {
                    switch (d.Curve.type.toLowerCase()) {
                        case "linear trapezoid":
                            insulin = new LinearTrapezoidInsulin(d.name, d.displayName, d.PPN, d.concentration, d.Curve.data);
                            Log.d(TAG, "initialized linear trapezoid insulin " + d.displayName);
                            break;
                        case "exponential":
                            insulin = new ExponentialInsulin(d.name, d.displayName, d.PPN, d.concentration, d.Curve.data);
                            Log.d(TAG, "initialized exponential insulin " + d.displayName);
                            break;
                        default:
                            Log.d(TAG, "UNKNOWN Curve-Type " + d.Curve.type);
                            return null;
                    }
                }
                ret.add(insulin);
            }
            return ret;
        }

        private Boolean checkUniquenessPPN() {
            Log.d(TAG, "checking for uniqueness");
            ArrayList<String> PPNs = new ArrayList<String>();
            for (insulinData d : profiles)
                for (String ppn : d.PPN)
                    if (PPNs.contains(ppn)) {
                        Log.d(TAG, "pharmacy product number duplicated " + ppn + ". That's not allowed!");
                        return false;
                    } else PPNs.add(ppn);
            Log.d(TAG, "pharmacy product numbers unique");
            return true;
        }
    }

    @Keep
    class insulinCurve {
        @Expose
        public String type;
        @Expose
        public JsonObject data;
    }

    @Keep
    class insulinData {
        @Expose
        public String displayName;
        @Expose
        public String name;
        @Expose
        public ArrayList<String> PPN;
        @Expose
        public String concentration;
        @Expose
        public insulinCurve Curve;
    }

    private static String readTextFile(InputStream inputStream) {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        if (inputStream != null) {
            byte buf[] = new byte[1024];
            int len;
            try {
                while ((len = inputStream.read(buf)) != -1) {
                    outputStream.write(buf, 0, len);
                }
                outputStream.close();
                inputStream.close();
            } catch (IOException e) {

            }
        }
        return outputStream.toString();
    }

    private static void initializeInsulinManager(InputStream in_s) {
        Log.d(TAG, "Initialize insulin profiles");
        insulinDataWrapper iDW;
        try {
            String input = readTextFile(in_s);
            Log.d(TAG,"read text bytes: " + input.length());
            Gson gson = new Gson();
            iDW = gson.fromJson(input, insulinDataWrapper.class);
            profiles = iDW.getInsulinProfiles();
            Log.d(TAG, "Loaded Insulin Profiles: " + Integer.toString(profiles.size()));
            LoadDisabledProfilesFromPrefs();
            Log.d(TAG, "InsulinManager initialized from config file and Prefs");
        } catch (Exception e) {
            e.printStackTrace();
            Log.d(TAG, "Got exception during insulin load: " + e.toString());
        }
    }

        private static void checkInitialized() {
        boolean currentExp = Boolean.TRUE.equals(ExponentialInsulin.useExponentialModel());
        if (profiles == null || lastUseExponential == null || lastUseExponential != currentExp) {
            lastUseExponential = currentExp;
            getDefaultInstance();
        }
    }

    // populate the data set with predefined resource as otherwise the static reference could be lost
    // as we are not really safely handling it
    public static ArrayList<Insulin> getDefaultInstance() {
        return getInstance(xdrip.getAppContext().getResources().openRawResource(R.raw.insulin_profiles));
    }

    // before this can be public, the issue of what to do if profiles is null needs to be resolved.
    private static ArrayList<Insulin> getInstance(InputStream in_s) {
        initializeInsulinManager(in_s);
        return profiles;
    }

    public static Insulin getBasalProfile() {
        return basalProfile;
    }

    public static void setBasalProfile(Insulin p) {
        basalProfile = p;
    }

    public static Insulin getBolusProfile() {
        checkInitialized();
        if (bolusProfile == null && profiles != null && !profiles.isEmpty()) {
            // profiles loaded but the pointer was never set (partial init / publish race):
            // fall back to the same default LoadDisabledProfilesFromPrefs() uses, so a legacy
            // dose never produces an empty injection list and IoB never silently reads zero.
            bolusProfile = profiles.get(0);
        }
        return bolusProfile;
    }

    public static void setBolusProfile(Insulin p) {
        bolusProfile = p;
    }

    public static ArrayList<Insulin> getAllProfiles() {
        checkInitialized();
        return profiles;
    }

    public static Insulin getProfile(int i) {
        checkInitialized();
        if (profiles == null) {
            Log.d(TAG, "InsulinManager seems not load Profiles beforehand");
            return null;
        }
        ArrayList<Insulin> t = new ArrayList<Insulin>();
        for (Insulin ins : profiles)
            if (isProfileEnabled(ins))
                t.add(ins);
        if (i >= t.size())
            return null;
        return t.get(i);
    }

    public static Insulin getProfile(String name) {
        checkInitialized();
        if (profiles == null) {
            Log.d(TAG, "InsulinManager seems not load Profiles beforehand");
            return null;
        }
        name = name.toLowerCase();
                if (name.endsWith("-exp")) {
            name = name.substring(0, name.length() - 4);
        }
        // TODO consider hashmap maybe? how many could be iterated here?
        for (Insulin i : profiles) {
            if (i.getName().toLowerCase().equals(name))
                return i;
        }
        return null;
    }

    public static long getMaxEffect(Boolean enabled) {
        checkInitialized();
        long max = 0;
        for (Insulin i : profiles)
            if (!enabled || i.isEnabled())
                if (max < i.getMaxEffect())
                    max = i.getMaxEffect();
        return max;
    }

    public static Boolean isProfileEnabled(Insulin i) {
        return i.isEnabled();
    }

      public static void disableProfile(Insulin i) {
        if (isProfileEnabled(i) && (countEnabledProfiles() > 0))
            i.disable();
    }

    public static void enableProfile(Insulin i) {
        if ((!isProfileEnabled(i)) && (countEnabledProfiles() < 3))
            i.enable();
    }

    public static int countEnabledProfiles() {
        checkInitialized();
        int ret = 0;
        for (Insulin ins : profiles)
            if (isProfileEnabled(ins))
                ret++;
        return ret;
    }

    public static void LoadDisabledProfilesFromPrefs() {
        checkInitialized();
        String json = Pref.getString("saved_disabled_insulinprofiles_json", "__NOT_SET__");
        if (json.equals("__NOT_SET__")) {
            for (Insulin i : profiles)
                i.disable();
        } else {
            for (Insulin i : profiles)
                i.enable();
            Log.d(TAG, "Loaded disabled insulin Profiles from Prefs: " + json);
            String[] disabled = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create().fromJson(json, String[].class);
            if (disabled != null) {
                for (String d : disabled) {
                    Insulin ins = getProfile(d);
                    if (ins != null)
                        disableProfile(ins);
                }
            }
        }
        String prof = Pref.getString("saved_basal_insulinprofiles", "");
        Log.d(TAG, "Loaded basal insulin Profiles from Prefs: " + prof);
        basalProfile = getProfile(prof);
        if (basalProfile == null && !profiles.isEmpty())
            basalProfile = profiles.get(0);
        prof = Pref.getString("saved_bolus_insulinprofiles", "");
        Log.d(TAG, "Loaded bolus insulin Profiles from Prefs: " + prof);
        bolusProfile = getProfile(prof);
        if (bolusProfile == null && !profiles.isEmpty())
            bolusProfile = profiles.get(0);
    }

    public static void saveDisabledProfilesToPrefs() {
        checkInitialized();
        ArrayList<String> disabled = new ArrayList<String>();
        int enabledCount = 0;
        for (Insulin i : profiles) {
            if (!isProfileEnabled(i))
                disabled.add(i.getName());
            else
                enabledCount++;
        }
        String json = new GsonBuilder().create().toJson(disabled);
        Pref.setString("saved_disabled_insulinprofiles_json", json);
        Log.d(TAG, "Saved disabled insulin Profiles to Prefs: " + json);
        if (basalProfile != null) {
            Pref.setString("saved_basal_insulinprofiles", basalProfile.getName());
            Log.d(TAG, "Saved basal insulin Profiles to Prefs: " + basalProfile.getName());
        }
        if (bolusProfile != null) {
            Pref.setString("saved_bolus_insulinprofiles", bolusProfile.getName());
            Log.d(TAG, "Saved bolus insulin Profiles to Prefs: " + bolusProfile.getName());
        }
        Pref.setBoolean("multiple_insulin_types", enabledCount > 0);
    }
}
