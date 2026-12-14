package com.eveningoutpost.dexdrip;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.eveningoutpost.dexdrip.utilitymodels.OkHttpWrapper;
import com.eveningoutpost.dexdrip.utilitymodels.PersistentStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.Locale;

import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class FoodScannerDialog {

    public interface OnCarbsSelectedListener {
        void onCarbsSelected(double carbsGrams, String foodSummary);
    }

    public static final int REQ_BARCODE_SCAN = 49311;
    public static final int REQ_FOOD_PHOTO = 49312;

    private static final String PREF_GEMINI_KEY = "food_scanner_gemini_api_key";
    private static final String PREF_FAVORITES = "food_scanner_favorites_json";

    private final Activity activity;
    private final OnCarbsSelectedListener listener;

    private AlertDialog currentDialog;
    private TextView titleView;
    private TextView macrosView;
    private TextView portionView;
    private FoodPeakView peakView;

    private String foodName = "";
    private double carbsPer100 = 0;
    private double protPer100 = 0;
    private double fatPer100 = 0;
    private double portionGrams = 100;
    private static final String PREF_LAST_UNSAVED = "food_scanner_last_unsaved";
    private static final String PREF_BASKET_JSON = "food_scanner_basket_json";
    private boolean isSavedInFavs = false;
    private boolean isTotalMode = false;
    private TextView itemModeView, totalModeView;
    private Button favBtnRef;

    public static void clearBasket() {
        PersistentStore.setString(PREF_BASKET_JSON, "");
    }

    private JSONArray getBasket() {
        try {
            String raw = PersistentStore.getString(PREF_BASKET_JSON);
            return (raw == null || raw.isEmpty()) ? new JSONArray() : new JSONArray(raw);
        } catch (Exception e) { return new JSONArray(); }
    }


    public static boolean hasLastUnsaved() {
        String raw = PersistentStore.getString(PREF_LAST_UNSAVED);
        return raw != null && !raw.isEmpty();
    }

    public FoodScannerDialog(Activity activity, OnCarbsSelectedListener listener) {
        this.activity = activity;
        this.listener = listener;
    }
    public void openLastUnsaved() {
        try {
            String raw = PersistentStore.getString(PREF_LAST_UNSAVED);
            if (raw == null || raw.isEmpty()) return;
            JSONObject obj = new JSONObject(raw);
            isSavedInFavs = false;
            showResultPreview(obj.optString("name", ""), obj.optDouble("portion", 100),
                    obj.optDouble("c100", 0), obj.optDouble("p100", 0), obj.optDouble("f100", 0));
        } catch (Exception ignored) {}
    }

    public void startBarcodeScan() {
        try {
            Intent intent = new Intent("com.google.zxing.client.android.SCAN");
            intent.putExtra("SCAN_MODE", "PRODUCT_MODE");
            activity.startActivityForResult(intent, REQ_BARCODE_SCAN);
        } catch (Exception e) {
            // Ако външният ZXing не е наличен, отваряме вградения скенер или ръчно въвеждане на баркод
            try {
                Class<?> captureClass = Class.forName("com.journeyapps.barcodescanner.CaptureActivity");
                Intent intent = new Intent(activity, captureClass);
                activity.startActivityForResult(intent, REQ_BARCODE_SCAN);
            } catch (Exception ex) {
                promptManualBarcode();
            }
        }
    }

    private void promptManualBarcode() {
        EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint(R.string.food_barcode_prompt_hint);
        new AlertDialog.Builder(activity)
                .setTitle(R.string.food_barcode_prompt_title)
                .setView(input)
                .setPositiveButton(R.string.food_search_btn, (d, w) -> {
                    String code = input.getText().toString().trim();
                    if (!code.isEmpty()) fetchBarcodeFromOpenFoodFacts(code);
                })
                .setNegativeButton(R.string.food_cancel_btn, null)
                .show();
    }

    public void startAiPhotoScan() {
        String key = PersistentStore.getString(PREF_GEMINI_KEY);
        if (key == null || (!key.startsWith("AIza") && !key.startsWith("AQ."))) {
            String clipKey = tryReadKeyFromClipboard();
            if (clipKey != null) {
                PersistentStore.setString(PREF_GEMINI_KEY, clipKey);
                Toast.makeText(activity, R.string.food_key_auto_saved, Toast.LENGTH_SHORT).show();
                launchCamera();
                return;
            }
            showApiKeySetupDialog();
        } else {
            launchCamera();
        }
  }

    private String tryReadKeyFromClipboard() {
        try {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence text = cm.getPrimaryClip().getItemAt(0).getText();
                if (text != null) {
                    String s = text.toString().trim();
                    int idx = s.indexOf("AIza") >= 0 ? s.indexOf("AIza") : s.indexOf("AQ.");
                    if (idx >= 0) {
                        String clean = s.substring(idx, Math.min(idx + 100, s.length())).trim();
                        if (clean.length() >= 30) return clean;
                    }

                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

       public void showApiKeySetupDialog() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 30, 40, 20);

        TextView info = new TextView(activity);
        info.setText(R.string.food_key_dialog_info);
        info.setTextSize(14f);
        layout.addView(info);

        EditText keyInput = new EditText(activity);
        keyInput.setHint("AIza...");
        keyInput.setSingleLine(true);
        layout.addView(keyInput);

        Button getKeyBtn = new Button(activity);
        getKeyBtn.setText(R.string.food_key_get_btn);
        getKeyBtn.setOnClickListener(v -> {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")));
            } catch (Exception e) {
                Toast.makeText(activity, "https://aistudio.google.com/apikey", Toast.LENGTH_LONG).show();
            }
        });
        layout.addView(getKeyBtn);

        Button pasteBtn = new Button(activity);
        pasteBtn.setText(R.string.food_key_paste_btn);
        layout.addView(pasteBtn);

        AlertDialog keyDialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.food_key_dialog_title)
                .setView(layout)
                .setPositiveButton(R.string.food_save_btn, (d, w) -> {
                String entered = keyInput.getText().toString().trim();
                    int idx = entered.indexOf("AIza") >= 0 ? entered.indexOf("AIza") : entered.indexOf("AQ.");
                    if (idx >= 0) {
                        String cleanKey = entered.substring(idx, Math.min(idx + 100, entered.length())).trim();
                        PersistentStore.setString(PREF_GEMINI_KEY, cleanKey);
                        launchCamera();
                    } else {
                        Toast.makeText(activity, R.string.food_key_invalid, Toast.LENGTH_SHORT).show();
                    }

                })
                .setNegativeButton(R.string.food_cancel_btn, null)
                .create();

        pasteBtn.setOnClickListener(v -> {
            keyInput.requestFocus();
            String clip = tryReadKeyFromClipboard();
            if (clip != null) {
                keyInput.setText(clip);
                PersistentStore.setString(PREF_GEMINI_KEY, clip);
                keyDialog.dismiss();
                Toast.makeText(activity, R.string.food_key_auto_saved, Toast.LENGTH_SHORT).show();
                launchCamera();
            } else {
                Toast.makeText(activity, R.string.food_key_clip_empty, Toast.LENGTH_SHORT).show();
            }
        });
        keyDialog.show();
    }

        private void launchCamera() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(activity, android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            androidx.core.app.ActivityCompat.requestPermissions(activity,
                    new String[]{android.Manifest.permission.CAMERA}, REQ_FOOD_PHOTO);
            return;
        }
        try {
            Intent camIntent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            activity.startActivityForResult(camIntent, REQ_FOOD_PHOTO);
        } catch (Exception e) {
            Toast.makeText(activity, R.string.food_cam_error, Toast.LENGTH_SHORT).show();
        }
    }

    public boolean handleActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_BARCODE_SCAN) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                String barcode = data.getStringExtra("SCAN_RESULT");
                if (barcode != null && !barcode.isEmpty()) {
                    fetchBarcodeFromOpenFoodFacts(barcode);
                }
            }
            return true;
        } else if (requestCode == REQ_FOOD_PHOTO) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getExtras() != null) {
                Bitmap photo = (Bitmap) data.getExtras().get("data");
                if (photo != null) {
                    analyzePhotoWithGemini(photo);
                }
            }
            return true;
        }
        return false;
    }

    private void fetchBarcodeFromOpenFoodFacts(String barcode) {
    Toast.makeText(activity, activity.getString(R.string.food_barcode_searching, barcode), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String url = "https://world.openfoodfacts.org/api/v2/product/" + barcode + ".json";
                Request req = new Request.Builder().url(url).header("User-Agent", "xDrip-FoodScanner/1.0").build();
                               try (Response resp = OkHttpWrapper.getClient().newCall(req).execute()) {
                    if (resp.body() == null) throw new Exception("Empty response");
                    JSONObject root = new JSONObject(resp.body().string());
                    if (root.optInt("status", 0) != 1) {
                        activity.runOnUiThread(() -> Toast.makeText(activity,R.string.food_barcode_not_found, Toast.LENGTH_LONG).show());
                        return;
                    }
                    JSONObject prod = root.getJSONObject("product");
                   String langKey = "bg".equals(Locale.getDefault().getLanguage()) ? "product_name_bg" : "product_name";
                   String name = prod.optString(langKey, prod.optString("product_name", ""));
                   if (name.isEmpty()) name = activity.getString(R.string.food_default_name) + " " + barcode;

                    JSONObject nutr = prod.optJSONObject("nutriments");
                    double c = nutr != null ? nutr.optDouble("carbohydrates_100g", 0) : 0;
                    double p = nutr != null ? nutr.optDouble("proteins_100g", 0) : 0;
                    double f = nutr != null ? nutr.optDouble("fat_100g", 0) : 0;

                    final String finalName = name;
                    activity.runOnUiThread(() -> { isSavedInFavs = false; showResultPreview(finalName, 100, c, p, f); });
                }
            } catch (Exception e) {
                activity.runOnUiThread(() -> Toast.makeText(activity, R.string.food_net_error, Toast.LENGTH_SHORT).show());
            }
        }).start();
    }
        private String fetchBestFlashModel(String apiKey) {
        String cached = PersistentStore.getString("food_scanner_gemini_model");
        if (cached != null && !cached.isEmpty()) return cached;
        try {
            String url = "https://generativelanguage.googleapis." + "com/v1beta/models?key=" + apiKey;
            Request req = new Request.Builder().url(url).get().build();
            try (Response resp = OkHttpWrapper.getClient().newCall(req).execute()) {
                if (resp.isSuccessful() && resp.body() != null) {
                    JSONObject root = new JSONObject(resp.body().string());
                    JSONArray models = root.getJSONArray("models");
                    String best = null;
                    for (int i = 0; i < models.length(); i++) {
                        JSONObject m = models.getJSONObject(i);
                        String name = m.optString("name", "").replace("models/", "");
                        String methods = m.optString("supportedGenerationMethods", "");
                        if (name.matches("gemini-[0-9.]+-flash-lite") && methods.contains("generateContent")) {
                            best = name;
                        }
                    }
                    if (best != null) {
                        PersistentStore.setString("food_scanner_gemini_model", best);
                        return best;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "gemini-2.5-flash-lite";
    }

    private void analyzePhotoWithGemini(Bitmap bitmap) {
        activity.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); android.app.ProgressDialog pd = new android.app.ProgressDialog(activity); pd.setMessage(activity.getString(R.string.food_ai_analyzing)); pd.setCancelable(false); pd.show();
        String apiKey = PersistentStore.getString(PREF_GEMINI_KEY);
        new Thread(() -> {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, baos);
                String b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                bitmap.recycle();

                String lang = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH);
                           String prompt = "Identify the food in the photo and estimate portion weight in grams and macros per 100g. "
                    + "If cutlery is visible next to the food, identify its type and use its standard size as a scale reference: "
                    + "dinner fork or tablespoon = 20 cm, dessert fork or teaspoon = 14 cm (do not mistake small dessert plates for full dinner plates), "
                    + "dinner knife = 22 cm, dessert/butter knife = 17 cm. "
                    + "Estimate portion weight conservatively for a realistic single serving rather than oversized restaurant platters, "
                    + "and do not overestimate partial items (e.g., half a sandwich, a single slice, or a small glass). "
                    + "Reply ONLY with JSON (food name in " + lang + "): "
                    + "{\"name\":\"food name\",\"portion_g\":150,\"carbs_100g\":25.0,\"protein_100g\":8.0,\"fat_100g\":5.0}";

                JSONObject inlineData = new JSONObject();
                inlineData.put("mime_type", "image/jpeg");
                inlineData.put("data", b64);

                JSONArray parts = new JSONArray();
                parts.put(new JSONObject().put("text", prompt));
                parts.put(new JSONObject().put("inline_data", inlineData));

                JSONObject bodyJson = new JSONObject();
                bodyJson.put("contents", new JSONArray().put(new JSONObject().put("parts", parts))); 
                String url = "https://generativelanguage.googleapis.com" + "/v1beta/models/" + fetchBestFlashModel(apiKey) + ":generateContent?key=" + apiKey;
                RequestBody body = RequestBody.create(MediaType.parse("application/json; charset=utf-8"), bodyJson.toString());
                Request req = new Request.Builder().url(url).post(body).build();

                               okhttp3.OkHttpClient c = OkHttpWrapper.getClient().newBuilder().callTimeout(30, java.util.concurrent.TimeUnit.SECONDS).readTimeout(25, java.util.concurrent.TimeUnit.SECONDS).connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS).build();
                Response resp = c.newCall(req).execute();
                if (resp.code() == 503) { resp.close(); Thread.sleep(2000); resp = c.newCall(req).execute(); }
                try (Response r2 = resp) {
                    if (!r2.isSuccessful() || r2.body() == null) throw new Exception("HTTP " + r2.code());
                    JSONObject root = new JSONObject(r2.body().string());
                    String text = root.getJSONArray("candidates").getJSONObject(0)
                            .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                            .getString("text").replace("```json", "").replace("```", "").trim();

                    JSONObject res = new JSONObject(text);
                    String name = res.optString("name", activity.getString(R.string.food_default_name));
                    double portion = res.optDouble("portion_g", 100);
                    double c100 = res.optDouble("carbs_100g", 0);
                    double p100 = res.optDouble("protein_100g", 0);
                    double f100 = res.optDouble("fat_100g", 0);
                    isSavedInFavs = false;
                    activity.runOnUiThread(() -> { pd.dismiss(); activity.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); showResultPreview(name, portion, c100, p100, f100); });
                }
            } catch (Exception e) {
                activity.runOnUiThread(() -> { pd.dismiss(); activity.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); PersistentStore.setString("food_scanner_gemini_model", ""); Toast.makeText(activity, activity.getString(R.string.food_ai_error) + " (" + e.getMessage() + ")", Toast.LENGTH_LONG).show(); });
            }
        }).start();
    }

    public void showResultPreview(String name, double portion, double c100, double p100, double f100) {
        this.foodName = name;
        this.portionGrams = Math.max(5, portion);
        this.carbsPer100 = Math.max(0, c100);
        this.protPer100 = Math.max(0, p100);
        this.fatPer100 = Math.max(0, f100);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(36, 28, 36, 20);
        root.setBackgroundColor(Color.parseColor("#1E1E1E"));
        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        titleView = new TextView(activity);
        int bCount = getBasket().length();
        titleView.setSingleLine(true);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        titleView.setTextSize(17f);
        titleView.setTypeface(null, Typeface.BOLD);
        topRow.addView(titleView);
        if (bCount > 0) {
            titleView.setText(activity.getString(R.string.food_basket_count_fmt, bCount + 1));
            titleView.setTextColor(Color.parseColor("#64B5F6"));
            titleView.setOnClickListener(v -> showBasketDialog());
        } else {
            titleView.setText(foodName);
            titleView.setTextColor(Color.WHITE);
        }
                final boolean[] totalMode = {false};
        if (bCount > 0) {
            TextView numTab = new TextView(activity), totTab = new TextView(activity);
            numTab.setText("#" + (bCount + 1)); numTab.setTextSize(16f); numTab.setTypeface(null, Typeface.BOLD);
            numTab.setPadding(18, 6, 18, 6); numTab.setTextColor(Color.YELLOW);
            totTab.setText(R.string.food_total_tab); totTab.setTextSize(16f); totTab.setTypeface(null, Typeface.BOLD);
            totTab.setPadding(18, 6, 18, 6); totTab.setTextColor(Color.LTGRAY);
            numTab.setOnClickListener(v -> { totalMode[0] = false; numTab.setTextColor(Color.YELLOW); totTab.setTextColor(Color.LTGRAY); refreshPreview(false); });
            totTab.setOnClickListener(v -> { totalMode[0] = true; totTab.setTextColor(Color.YELLOW); numTab.setTextColor(Color.LTGRAY); refreshPreview(true); });
            topRow.addView(numTab); topRow.addView(totTab);
        }
        root.addView(topRow);

        LinearLayout portionRow = new LinearLayout(activity);
        portionRow.setOrientation(LinearLayout.HORIZONTAL);
        portionRow.setGravity(Gravity.CENTER);
        portionRow.setPadding(0, 16, 0, 16);

        Button minusBtn = new Button(activity);
        minusBtn.setText("-10 g");
        minusBtn.setOnClickListener(v -> {
            if (totalMode[0]) scaleAllPortions(-10);
            else portionGrams = Math.max(5, portionGrams - 10);
            refreshPreview(totalMode[0]);
        });
        portionView = new TextView(activity);
        portionView.setTextColor(Color.YELLOW); portionView.setTextSize(18f);
        portionView.setTypeface(null, Typeface.BOLD); portionView.setPadding(24, 0, 24, 0);
        Button plusBtn = new Button(activity);
        plusBtn.setText("+10 g");
        plusBtn.setOnClickListener(v -> {
            if (totalMode[0]) scaleAllPortions(10);
            else portionGrams += 10;
            refreshPreview(totalMode[0]);
        });
        portionRow.addView(minusBtn); portionRow.addView(portionView); portionRow.addView(plusBtn);
        root.addView(portionRow);

        macrosView = new TextView(activity);
        macrosView.setTextColor(Color.WHITE);
        macrosView.setTextSize(16f);
        macrosView.setGravity(Gravity.CENTER);
        macrosView.setPadding(0, 4, 0, 16);
        root.addView(macrosView);

        peakView = new FoodPeakView(activity);
        peakView.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 300));
        root.addView(peakView);

            LinearLayout midRow = new LinearLayout(activity);
        midRow.setOrientation(LinearLayout.HORIZONTAL);
        midRow.setBaselineAligned(false);
        favBtnRef = new Button(activity);
        favBtnRef.setTextSize(13f);
        favBtnRef.setPadding(8, 2, 8, 2);
        refreshFavButton();
        LinearLayout.LayoutParams mLp1 = new LinearLayout.LayoutParams(0, 145, 1f);
        mLp1.setMargins(0, 0, 8, 0);
        favBtnRef.setLayoutParams(mLp1);
        favBtnRef.setOnClickListener(v -> {
            if (isSavedInFavs) { currentDialog.dismiss(); showFavoritesDialog(); }
            else saveToFavorites();
        });
        Button addMoreBtn = new Button(activity);
        addMoreBtn.setText(activity.getString(R.string.food_add_more_btn));
        addMoreBtn.setTextSize(13f);
        addMoreBtn.setPadding(8, 2, 8, 2);
        addMoreBtn.setBackgroundColor(Color.parseColor("#1976D2"));
        addMoreBtn.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams mLp2 = new LinearLayout.LayoutParams(0, 145, 1f);
        mLp2.setMargins(8, 0, 0, 0);
        addMoreBtn.setLayoutParams(mLp2);
        addMoreBtn.setOnClickListener(v -> addCurrentToBasket());
        midRow.addView(favBtnRef);
        midRow.addView(addMoreBtn);
        root.addView(midRow);

        LinearLayout actionRow = new LinearLayout(activity);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(0, 16, 0, 0);

        Button cancelBtn = new Button(activity);
        cancelBtn.setText(activity.getString(R.string.food_cancel_btn));
        cancelBtn.setBackgroundColor(Color.parseColor("#424242"));
        cancelBtn.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams btnLp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnLp1.setMargins(0, 0, 10, 0);
        cancelBtn.setLayoutParams(btnLp1);

        Button confirmBtn = new Button(activity);
        confirmBtn.setText(activity.getString(R.string.food_fill_xdrip_btn));
        confirmBtn.setAllCaps(false);
        confirmBtn.setBackgroundColor(Color.parseColor("#2E7D32"));
        confirmBtn.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams btnLp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnLp2.setMargins(10, 0, 0, 0);
        confirmBtn.setLayoutParams(btnLp2);

        actionRow.addView(cancelBtn);
        actionRow.addView(confirmBtn);
        root.addView(actionRow);

        refreshPreview(false);
        currentDialog = new AlertDialog.Builder(activity).setView(root).setCancelable(false).create();
        currentDialog.setCanceledOnTouchOutside(false);
        activity.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        currentDialog.setOnDismissListener(d -> activity.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
                cancelBtn.setOnClickListener(v -> { clearBasket(); currentDialog.dismiss(); });
        confirmBtn.setOnClickListener(v -> {
            double[] sum = getCombinedTotals();
            double totalC = sum[0] + calcFpu(sum[1], sum[2]);
            if (!isSavedInFavs && getBasket().length() == 0) {
                try {
                    JSONObject obj = new JSONObject();
                    obj.put("name", foodName); obj.put("portion", portionGrams);
                    obj.put("c100", carbsPer100); obj.put("p100", protPer100); obj.put("f100", fatPer100);
                    PersistentStore.setString(PREF_LAST_UNSAVED, obj.toString());
                } catch (Exception ignored) {}
            }
            clearBasket();
            if (listener != null) listener.onCarbsSelected(totalC, foodName);
            currentDialog.dismiss();
        });
        currentDialog.show();
    }

    private double calcFpu(double prot, double fat) {
        double kcal = (prot * 4.0) + (fat * 9.0);
        return (kcal >= 100.0) ? (kcal / 100.0) * 5.0 : 0.0;
    }

    private void refreshFavButton() {
        if (favBtnRef == null) return;
        favBtnRef.setBackgroundColor(Color.parseColor(isSavedInFavs ? "#EEEEEE" : "#FF9800"));
        favBtnRef.setTextColor(Color.parseColor(isSavedInFavs ? "#222222" : "#FFFFFF"));
        favBtnRef.setText(isSavedInFavs ? activity.getString(R.string.food_saved_fav_btn) : activity.getString(R.string.food_save_fav_btn));
    }
      private void scaleAllPortions(double deltaGrams) {
        double[] sum = getCombinedTotals();
        double totalW = sum[3];
        if (totalW <= 0) return;
        double newTotal = Math.max(10, totalW + deltaGrams);
        double ratio = newTotal / totalW;
        portionGrams = Math.max(5, portionGrams * ratio);
        try {
            JSONArray arr = getBasket();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) o.put("portion", Math.max(5, o.optDouble("portion", 0) * ratio));
            }
            PersistentStore.setString(PREF_BASKET_JSON, arr.toString());
        } catch (Exception ignored) {}
    }

        private void refreshPreview(boolean isTotal) {
        double c, p, f, w;
        if (isTotal) {
            double[] sum = getCombinedTotals();
            c = sum[0]; p = sum[1]; f = sum[2]; w = sum[3];
        } else {
            double factor = portionGrams / 100.0;
            c = carbsPer100 * factor; p = protPer100 * factor; f = fatPer100 * factor; w = portionGrams;
        }
        double fpu = calcFpu(p, f);
        portionView.setText(activity.getString(R.string.food_portion_fmt, w));
        String baseText = activity.getString(R.string.food_macros_fmt, c, p, f);
        macrosView.setText(fpu > 0 ? baseText + String.format(Locale.US, " (+%.1f FPU = %.1f)", fpu, c + fpu) : baseText);
        peakView.setMacros(c + fpu, p, f);
    }

       private double[] getCombinedTotals() {
        double factor = portionGrams / 100.0;
        double c = carbsPer100 * factor, p = protPer100 * factor, f = fatPer100 * factor, w = portionGrams;
        JSONArray arr = getBasket();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            double pt = o.optDouble("portion", 0);
            w += pt; c += (o.optDouble("c100", 0) * pt) / 100.0;
            p += (o.optDouble("p100", 0) * pt) / 100.0; f += (o.optDouble("f100", 0) * pt) / 100.0;
        }
        return new double[]{c, p, f, w};
    }

    private void addCurrentToBasket() {
        try {
            JSONArray arr = getBasket();
            JSONObject item = new JSONObject();
            item.put("name", foodName); item.put("portion", portionGrams);
            item.put("c100", carbsPer100); item.put("p100", protPer100); item.put("f100", fatPer100);
            arr.put(item);
            PersistentStore.setString(PREF_BASKET_JSON, arr.toString());
            Toast.makeText(activity, activity.getString(R.string.food_added_to_basket_fmt, arr.length()), Toast.LENGTH_SHORT).show();
            currentDialog.dismiss();
        } catch (Exception ignored) {}
    }
           private void showBasketDialog() {
        try {
            JSONArray arr = getBasket();
            ScrollView scroll = new ScrollView(activity);
            LinearLayout list = new LinearLayout(activity);
            list.setOrientation(LinearLayout.VERTICAL); list.setPadding(20, 16, 20, 16);
            scroll.addView(list);
            AlertDialog dlg = new AlertDialog.Builder(activity).setCancelable(false).setTitle(R.string.food_basket_dialog_title)
                    .setView(scroll)
                    .setNeutralButton(R.string.food_basket_clear_all_btn, (d, w) -> {
                        clearBasket(); currentDialog.dismiss();
                    })
                    .setPositiveButton(R.string.food_close_btn, null).create();
             LinearLayout hdr = new LinearLayout(activity); hdr.setOrientation(LinearLayout.HORIZONTAL); hdr.setPadding(4, 4, 4, 10);
            TextView h1 = new TextView(activity); h1.setText(R.string.food_basket_col_product); h1.setTextColor(Color.DKGRAY); h1.setTypeface(null, Typeface.BOLD);
            h1.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.5f));
            hdr.addView(h1);
            int[] colRes = {R.string.food_col_carbs, R.string.food_col_prot, R.string.food_col_fat};
            for (int r : colRes) {
                TextView hc = new TextView(activity); hc.setText(r); hc.setTextColor(Color.DKGRAY); hc.setTypeface(null, Typeface.BOLD);
                hc.setGravity(Gravity.CENTER); hc.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.55f));
                hdr.addView(hc);
            }
            TextView hDel = new TextView(activity); hDel.setLayoutParams(new LinearLayout.LayoutParams(90, LinearLayout.LayoutParams.WRAP_CONTENT));
            hdr.addView(hDel); list.addView(hdr);

            int totalItems = arr.length() + 1;
            for (int i = 0; i < totalItems; i++) {
                final int idx = i;
                boolean isLast = (i == arr.length());
                JSONObject o = isLast ? null : arr.getJSONObject(i);
                String nm = isLast ? foodName : o.optString("name", "");
                double pt = isLast ? portionGrams : o.optDouble("portion", 0);
                double cb = ((isLast ? carbsPer100 : o.optDouble("c100", 0)) * pt) / 100.0;
                double pr = ((isLast ? protPer100 : o.optDouble("p100", 0)) * pt) / 100.0;
                double ft = ((isLast ? fatPer100 : o.optDouble("f100", 0)) * pt) / 100.0;

                View line = new View(activity); line.setBackgroundColor(Color.LTGRAY);
                line.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2));
                list.addView(line);

                LinearLayout row = new LinearLayout(activity); row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(4, 12, 4, 12);
                TextView tvName = new TextView(activity); tvName.setTextColor(Color.BLACK); tvName.setTextSize(14f);
                tvName.setText(activity.getString(R.string.food_basket_name_fmt, i + 1, nm, pt));
                tvName.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.5f));
                row.addView(tvName);
                double[] vals = {cb, pr, ft};
                for (double v : vals) {
                    TextView tvV = new TextView(activity); tvV.setTextColor(Color.BLACK); tvV.setTextSize(14f);
                    tvV.setText(String.format(Locale.US, "%.1f", v)); tvV.setGravity(Gravity.CENTER);
                    tvV.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.55f));
                    row.addView(tvV);
                }
                    Button del = new Button(activity); del.setText("✕"); del.setPadding(0, 0, 0, 0);
                    del.setLayoutParams(new LinearLayout.LayoutParams(90, 90));
                    del.setOnClickListener(v -> {
                    dlg.dismiss(); currentDialog.dismiss();
                    if (isLast) {
                        JSONObject prev = arr.optJSONObject(arr.length() - 1);
                        arr.remove(arr.length() - 1); PersistentStore.setString(PREF_BASKET_JSON, arr.toString());
                        if (prev != null) showResultPreview(prev.optString("name", ""), prev.optDouble("portion", 100), prev.optDouble("c100", 0), prev.optDouble("p100", 0), prev.optDouble("f100", 0));
                    } else {
                        arr.remove(idx); PersistentStore.setString(PREF_BASKET_JSON, arr.toString());
                        showResultPreview(foodName, portionGrams, carbsPer100, protPer100, fatPer100);
                    }
                });
                row.addView(del); list.addView(row);
            }

            View boldLine = new View(activity); boldLine.setBackgroundColor(Color.DKGRAY);
            boldLine.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 4));
            list.addView(boldLine);

            double[] sum = getCombinedTotals();
            LinearLayout tRow = new LinearLayout(activity);
            tRow.setOrientation(LinearLayout.HORIZONTAL);
            tRow.setPadding(4, 14, 4, 4);
            TextView tLbl = new TextView(activity);
            tLbl.setTextColor(Color.BLACK);
            tLbl.setTextSize(14f);
            tLbl.setTypeface(null, Typeface.BOLD);
            tLbl.setText(activity.getString(R.string.food_basket_total_lbl_fmt, sum[3]));
            tLbl.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.5f));
            tRow.addView(tLbl);
            double[] tVals = {sum[0], sum[1], sum[2]};
            for (double v : tVals) {
                TextView tv = new TextView(activity);
                tv.setTextColor(Color.BLACK);
                tv.setTextSize(14f);
                tv.setTypeface(null, Typeface.BOLD);
                tv.setText(String.format(Locale.US, "%.1f", v));
                tv.setGravity(Gravity.CENTER);
                tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.55f));
                tRow.addView(tv);
            }
            TextView tPad = new TextView(activity); tPad.setLayoutParams(new LinearLayout.LayoutParams(90, LinearLayout.LayoutParams.WRAP_CONTENT));
            tRow.addView(tPad); list.addView(tRow);
            double fpu = calcFpu(sum[1], sum[2]);
            if (fpu > 0) {
                TextView fpuTv = new TextView(activity); fpuTv.setTextColor(Color.DKGRAY);
                fpuTv.setTextSize(13f); fpuTv.setGravity(Gravity.END); fpuTv.setPadding(4, 2, 16, 4);
                fpuTv.setText(activity.getString(R.string.food_basket_fpu_note_fmt, fpu, sum[0] + fpu));
                list.addView(fpuTv);
            }
            dlg.show();
            if (dlg.getWindow() != null) dlg.getWindow().setLayout((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.95), android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            Button clearBtn = dlg.getButton(AlertDialog.BUTTON_NEUTRAL);
            if (clearBtn != null) clearBtn.setTextColor(Color.parseColor("#EF5350"));
        } catch (Exception ignored) {}
    }

    private void saveToFavorites() {
        try {
            String raw = PersistentStore.getString(PREF_FAVORITES);
            JSONArray arr = (raw == null || raw.isEmpty()) ? new JSONArray() : new JSONArray(raw);
            JSONObject item = new JSONObject();
            item.put("name", foodName); item.put("portion", portionGrams);
            item.put("c100", carbsPer100); item.put("p100", protPer100); item.put("f100", fatPer100);
            java.util.List<JSONObject> list = new java.util.ArrayList<>(); for (int i = 0; i < arr.length(); i++) list.add(arr.getJSONObject(i)); list.add(item); java.text.Collator col = java.text.Collator.getInstance(); col.setStrength(java.text.Collator.PRIMARY); java.util.Collections.sort(list, (a, b) -> col.compare(a.optString("name", ""), b.optString("name", ""))); arr = new JSONArray(list);
            PersistentStore.setString(PREF_FAVORITES, arr.toString());
            Toast.makeText(activity, R.string.food_fav_saved, Toast.LENGTH_SHORT).show();
            isSavedInFavs = true;
            PersistentStore.setString(PREF_LAST_UNSAVED, "");
            refreshFavButton();

        } catch (Exception e) { Toast.makeText(activity, R.string.food_net_error, Toast.LENGTH_SHORT).show(); }
    }

    public void showFavoritesDialog() {
        try {
            String raw = PersistentStore.getString(PREF_FAVORITES);
            JSONArray arr = (raw == null || raw.isEmpty()) ? new JSONArray() : new JSONArray(raw);
            if (arr.length() == 0) { Toast.makeText(activity, R.string.food_fav_empty, Toast.LENGTH_LONG).show(); return; }
            ScrollView scroll = new ScrollView(activity);
            LinearLayout list = new LinearLayout(activity);
            list.setOrientation(LinearLayout.VERTICAL); list.setPadding(24, 20, 24, 20);
            scroll.addView(list);
            AlertDialog favDialog = new AlertDialog.Builder(activity).setTitle(R.string.food_fav_title).setView(scroll).setNegativeButton(R.string.food_close_btn, null).create();
            for (int i = 0; i < arr.length(); i++) {
                final int idx = i; JSONObject obj = arr.getJSONObject(i);
                String n = obj.optString("name", activity.getString(R.string.food_default_name)); double port = obj.optDouble("portion", 100);
                double c100 = obj.optDouble("c100", 0), p100 = obj.optDouble("p100", 0), f100 = obj.optDouble("f100", 0);
                LinearLayout row = new LinearLayout(activity); row.setOrientation(LinearLayout.HORIZONTAL);
                Button selectBtn = new Button(activity);
                String suffix = "bg".equals(Locale.getDefault().getLanguage()) ? "гр. = %.1f гр. въгл." : "g = %.1f g carbs"; selectBtn.setText(String.format(Locale.US, "%s (%.0f " + suffix + ")", n, port, (c100 * port) / 100.0));
                selectBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                selectBtn.setOnClickListener(v -> { favDialog.dismiss(); isSavedInFavs = true; showResultPreview(n, port, c100, p100, f100); });
                Button delBtn = new Button(activity); delBtn.setText("✕");
                delBtn.setOnClickListener(v -> { arr.remove(idx); PersistentStore.setString(PREF_FAVORITES, arr.toString()); favDialog.dismiss(); showFavoritesDialog(); });
                row.addView(selectBtn); row.addView(delBtn); list.addView(row);
            }
            favDialog.show();
        } catch (Exception e) { Toast.makeText(activity, R.string.food_net_error, Toast.LENGTH_SHORT).show(); }
    }
}

