package com.eveningoutpost.dexdrip.tidepool;

import com.eveningoutpost.dexdrip.models.Profile;
import com.eveningoutpost.dexdrip.models.Treatments;
import com.eveningoutpost.dexdrip.models.UserError;
import com.google.gson.annotations.Expose;

// jamorham

public class EWizard extends BaseElement {
    private static final String TAG = "EWizard";
    @Expose
    public String units = "mg/dL";
    @Expose
    public double carbInput;
    @Expose
    public double insulinCarbRatio;
    @Expose
    public EBolus bolus;

    EWizard() {
        type = "wizard";
    }

       private static boolean isValidCarbTreatment(Treatments item) {
        if (item.carbs <= 0 || item.carbs > 1000) return false;
        return item.insulin >= 0 && item.insulin < 100;
    }

        public static EWizard fromTreatment(final Treatments item) {
        if (!isValidCarbTreatment(item)) return null;
        final EWizard wiz = (EWizard) new EWizard().populate(item.timestamp, item.uuid);
        wiz.carbInput = item.carbs;
        double ratio = Profile.getCarbRatio(item.timestamp);
        wiz.insulinCarbRatio = (ratio > 0 && ratio <= 250) ? ratio : 10;
        double dose = item.insulin > 0 ? item.insulin : 0.0001;
        wiz.bolus = new EBolus(dose, dose, item.timestamp, item.uuid);
            
        return wiz;
    }

}
