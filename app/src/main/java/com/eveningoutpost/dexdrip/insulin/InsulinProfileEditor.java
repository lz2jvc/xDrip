package com.eveningoutpost.dexdrip.insulin;

import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import com.eveningoutpost.dexdrip.Home;
import com.eveningoutpost.dexdrip.R;
import com.eveningoutpost.dexdrip.utilitymodels.Pref;
import com.eveningoutpost.dexdrip.utils.ActivityWithMenu;

import java.util.ArrayList;
import java.util.List;

public class InsulinProfileEditor extends ActivityWithMenu {

    public static String menu_name = "Insulin Profile Editor";
    private List<CheckBox> checkboxes = new ArrayList<>();
    private Spinner basalSpinner;
    private Spinner bolusSpinner;
    private TextView basalLabel;
    private TextView bolusLabel;
    private CheckBox useBasalActivityCheckbox;
    private final List<String> basalInsulinList = new ArrayList<>();
    private final List<String> bolusInsulinList = new ArrayList<>();
    private ArrayAdapter<String> basalAdapter;
    private ArrayAdapter<String> bolusAdapter;
    private static final long BASAL_THRESHOLD_MIN = 600;

    @Override
    public String getMenuName() {
        return menu_name;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_insulinprofile_editor);

        LinearLayout linearLayout = findViewById(R.id.profile_layout_view);
        basalSpinner = findViewById(R.id.basalSpinner);
        bolusSpinner = findViewById(R.id.bolusSpinner);
        basalLabel = findViewById(R.id.Text2);
        bolusLabel = findViewById(R.id.Text3);
        useBasalActivityCheckbox = findViewById(R.id.useBasalActivityCheckbox);

        useBasalActivityCheckbox.setChecked(Pref.getBooleanDefaultFalse("multiple_insulin_use_basal_activity"));

        basalAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, basalInsulinList);
        basalAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        basalSpinner.setAdapter(basalAdapter);

        bolusAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, bolusInsulinList);
        bolusAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        bolusSpinner.setAdapter(bolusAdapter);

        for (Insulin i : InsulinManager.getAllProfiles()) {
            CheckBox cb = new CheckBox(this);
            cb.setText(i.getDisplayName());
            cb.setTextSize(16f);
            cb.setTag(i);
            cb.setChecked(InsulinManager.isProfileEnabled(i));
            cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                Insulin insulin = (Insulin) buttonView.getTag();
                if (isChecked) {
                    InsulinManager.enableProfile(insulin);
                } else {
                    InsulinManager.disableProfile(insulin);
                }
                buttonView.setChecked(InsulinManager.isProfileEnabled(insulin));
                boolean wasBasalVisible = (useBasalActivityCheckbox.getVisibility() == View.VISIBLE);
                updateSpinnersAndVisibility();
                if (!wasBasalVisible && useBasalActivityCheckbox.getVisibility() == View.VISIBLE) {
                    useBasalActivityCheckbox.setChecked(true);
                }
            });
            linearLayout.addView(cb);
            checkboxes.add(cb);
        }

        basalSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < basalInsulinList.size()) {
                    InsulinManager.setBasalProfile(InsulinManager.getProfile(basalInsulinList.get(position)));
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        bolusSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < bolusInsulinList.size()) {
                    InsulinManager.setBolusProfile(InsulinManager.getProfile(bolusInsulinList.get(position)));
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        updateSpinnersAndVisibility();
    }

    private void updateSpinnersAndVisibility() {
        basalInsulinList.clear();
        bolusInsulinList.clear();

        for (Insulin i : InsulinManager.getAllProfiles()) {
            if (InsulinManager.isProfileEnabled(i)) {
                    if (i.getMaxEffect() > BASAL_THRESHOLD_MIN) {
                    basalInsulinList.add(i.getName());
                } else {
                    bolusInsulinList.add(i.getName());
                }
            }
        }

        basalAdapter.notifyDataSetChanged();
        bolusAdapter.notifyDataSetChanged();

        if (!bolusInsulinList.isEmpty()) {
            Insulin currentBolus = InsulinManager.getBolusProfile();
            int idx = (currentBolus != null) ? bolusInsulinList.indexOf(currentBolus.getName()) : -1;
            if (idx < 0) idx = 0;
            bolusSpinner.setSelection(idx);
            InsulinManager.setBolusProfile(InsulinManager.getProfile(bolusInsulinList.get(idx)));
        }

        if (!basalInsulinList.isEmpty()) {
            Insulin currentBasal = InsulinManager.getBasalProfile();
            int idx = (currentBasal != null) ? basalInsulinList.indexOf(currentBasal.getName()) : -1;
            if (idx < 0) idx = 0;
            basalSpinner.setSelection(idx);
            InsulinManager.setBasalProfile(InsulinManager.getProfile(basalInsulinList.get(idx)));
        }

        int bolusVisibility = (bolusInsulinList.size() >= 2) ? View.VISIBLE : View.GONE;
        bolusLabel.setVisibility(bolusVisibility);
        bolusSpinner.setVisibility(bolusVisibility);

        int basalVisibility = (basalInsulinList.size() >= 2) ? View.VISIBLE : View.GONE;
        basalLabel.setVisibility(basalVisibility);
        basalSpinner.setVisibility(basalVisibility);

        useBasalActivityCheckbox.setVisibility(basalInsulinList.isEmpty() ? View.GONE : View.VISIBLE);
    }

    public void profileCancelButton(View myview) {
        InsulinManager.LoadDisabledProfilesFromPrefs();
        finish();
    }

    public void profileResetButton(View myview) {
        for (CheckBox cb : checkboxes) {
            Insulin insulin = (Insulin) cb.getTag();
            InsulinManager.disableProfile(insulin);
            cb.setChecked(false);
        }
        useBasalActivityCheckbox.setChecked(false);
        updateSpinnersAndVisibility();
    }

    public void profileSaveButton(View myview) {
        InsulinManager.saveDisabledProfilesToPrefs();
        Pref.setBoolean("multiple_insulin_use_basal_activity",
                !basalInsulinList.isEmpty() && useBasalActivityCheckbox.isChecked());
        Home.staticRefreshBGCharts();
        finish();
    }
}
