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

    private String foodName = "Храна";
    private double carbsPer100 = 0;
    private double protPer100 = 0;
    private double fatPer100 = 0;
    private double portionGrams = 100;

    public FoodScannerDialog(Activity activity, OnCarbsSelectedListener listener) {
        this.activity = activity;
        this.listener = listener;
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
        input.setHint("Въведете цифрите от баркода");
        new AlertDialog.Builder(activity)
                .setTitle("Баркод търсене")
                .setView(input)
                .setPositiveButton("Търси", (d, w) -> {
                    String code = input.getText().toString().trim();
                    if (!code.isEmpty()) fetchBarcodeFromOpenFoodFacts(code);
                })
                .setNegativeButton("Отказ", null)
                .show();
    }

    public void startAiPhotoScan() {
        String key = PersistentStore.getString(PREF_GEMINI_KEY);
        if (key == null || !key.startsWith("AIza")) {
            // Първо проверяваме клипборда за вече копиран ключ
            String clipKey = tryReadKeyFromClipboard();
            if (clipKey != null) {
                PersistentStore.setString(PREF_GEMINI_KEY, clipKey);
                Toast.makeText(activity, "AI ключът е засечен и запазен автоматично!", Toast.LENGTH_SHORT).show();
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
                    if (s.startsWith("AIza") && s.length() >= 30 && s.length() <= 60) {
                        return s;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void showApiKeySetupDialog() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(40, 30, 40, 20);

        TextView info = new TextView(activity);
        info.setText("За разпознаване на храна от снимка е нужен безплатен Google AI ключ (вади се за 30 сек. без банкова карта).\n\n1. Натиснете „Вземи безплатен ключ“.\n2. Копирайте ключа (Copy) и се върнете тук – той ще се постави автоматично!");
        info.setTextSize(14f);
        layout.addView(info);

        EditText keyInput = new EditText(activity);
        keyInput.setHint("AIza...");
        keyInput.setSingleLine(true);
        layout.addView(keyInput);

        Button getKeyBtn = new Button(activity);
        getKeyBtn.setText("1. ВЗЕМИ БЕЗПЛАТЕН КЛЮЧ");
        getKeyBtn.setOnClickListener(v -> {
            try {
                Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey"));
                activity.startActivity(browser);
            } catch (Exception e) {
                Toast.makeText(activity, "Отворете https://google.com в браузъра", Toast.LENGTH_LONG).show();
            }
        });
        layout.addView(getKeyBtn);

        Button pasteBtn = new Button(activity);
        pasteBtn.setText("2. ПОСТАВИ ОТ КЛИПБОРДА И СТАРТИРАЙ");
        layout.addView(pasteBtn);

        AlertDialog keyDialog = new AlertDialog.Builder(activity)
                .setTitle("Настройка на AI камера")
                .setView(layout)
                .setPositiveButton("Запази", (d, w) -> {
                    String entered = keyInput.getText().toString().trim();
                    if (entered.startsWith("AIza")) {
                        PersistentStore.setString(PREF_GEMINI_KEY, entered);
                        launchCamera();
                    } else {
                        Toast.makeText(activity, "Невалиден ключ (трябва да започва с AIza)", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отказ", null)
                .create();

        pasteBtn.setOnClickListener(v -> {
            String clip = tryReadKeyFromClipboard();
            if (clip != null) {
                keyInput.setText(clip);
                PersistentStore.setString(PREF_GEMINI_KEY, clip);
                keyDialog.dismiss();
                Toast.makeText(activity, "Ключът е запазен успешно!", Toast.LENGTH_SHORT).show();
                launchCamera();
            } else {
                Toast.makeText(activity, "В клипборда няма копиран ключ AIza...", Toast.LENGTH_SHORT).show();
            }
        });

        keyDialog.show();
    }

    private void launchCamera() {
        try {
            Intent camIntent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            activity.startActivityForResult(camIntent, REQ_FOOD_PHOTO);
        } catch (Exception e) {
            Toast.makeText(activity, "Грешка при отваряне на камерата", Toast.LENGTH_SHORT).show();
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
        Toast.makeText(activity, "Търсене на баркод " + barcode + "...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String url = "https://world.openfoodfacts.org/api/v2/product/" + barcode + ".json";
                Request req = new Request.Builder().url(url).header("User-Agent", "xDrip-FoodScanner/1.0").build();
                try (Response resp = OkHttpWrapper.getClient().newCall(req).execute()) {
                    if (resp.body() == null) throw new Exception("Празен отговор");
                    JSONObject root = new JSONObject(resp.body().string());
                    if (root.optInt("status", 0) != 1) {
                        activity.runOnUiThread(() -> Toast.makeText(activity, "Продуктът не е намерен в базата", Toast.LENGTH_LONG).show());
                        return;
                    }
                    JSONObject prod = root.getJSONObject("product");
                    String name = prod.optString("product_name_bg", prod.optString("product_name", "Продукт " + barcode));
                    if (name.isEmpty()) name = "Продукт " + barcode;
                    JSONObject nutr = prod.optJSONObject("nutriments");
                    double c = nutr != null ? nutr.optDouble("carbohydrates_100g", 0) : 0;
                    double p = nutr != null ? nutr.optDouble("proteins_100g", 0) : 0;
                    double f = nutr != null ? nutr.optDouble("fat_100g", 0) : 0;

                    final String finalName = name;
                    activity.runOnUiThread(() -> showResultPreview(finalName, 100, c, p, f));
                }
            } catch (Exception e) {
                activity.runOnUiThread(() -> Toast.makeText(activity, "Грешка при връзка с базата", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void analyzePhotoWithGemini(Bitmap bitmap) {
        Toast.makeText(activity, "Анализиране на храната...", Toast.LENGTH_SHORT).show();
        String apiKey = PersistentStore.getString(PREF_GEMINI_KEY);
        new Thread(() -> {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, baos);
                String b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                bitmap.recycle();

                String prompt = "Разпознай храната на снимката и оцени грамажа на порцията и стойностите на 100г. Върни САМО JSON: {\"name\":\"име на български\",\"portion_g\":150,\"carbs_100g\":25.0,\"protein_100g\":8.0,\"fat_100g\":5.0}";

                JSONObject inlineData = new JSONObject();
                inlineData.put("mime_type", "image/jpeg");
                inlineData.put("data", b64);

                JSONArray parts = new JSONArray();
                parts.put(new JSONObject().put("text", prompt));
                parts.put(new JSONObject().put("inline_data", inlineData));

                JSONObject bodyJson = new JSONObject();
                bodyJson.put("contents", new JSONArray().put(new JSONObject().put("parts", parts)));
                String url = "https://generativelanguage.googleapis.com" + "/v1beta/models/gemini-2.0-flash:generateContent?key=" + apiKey;
                RequestBody body = RequestBody.create(MediaType.parse("application/json; charset=utf-8"), bodyJson.toString());
                Request req = new Request.Builder().url(url).post(body).build();

                try (Response resp = OkHttpWrapper.getClient().newCall(req).execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) throw new Exception("HTTP " + resp.code());
                    JSONObject root = new JSONObject(resp.body().string());
                    String text = root.getJSONArray("candidates").getJSONObject(0)
                            .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                            .getString("text").replace("```json", "").replace("```", "").trim();

                    JSONObject res = new JSONObject(text);
                    String name = res.optString("name", "Разпозната храна");
                    double portion = res.optDouble("portion_g", 100);
                    double c100 = res.optDouble("carbs_100g", 0);
                    double p100 = res.optDouble("protein_100g", 0);
                    double f100 = res.optDouble("fat_100g", 0);

                    activity.runOnUiThread(() -> showResultPreview(name, portion, c100, p100, f100));
                }
            } catch (Exception e) {
                activity.runOnUiThread(() -> Toast.makeText(activity, "Неуспешен AI анализ. Проверете ключа.", Toast.LENGTH_LONG).show());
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
        titleView = new TextView(activity);
        titleView.setText(foodName);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(19f);
        titleView.setTypeface(null, Typeface.BOLD);
        root.addView(titleView);

        LinearLayout portionRow = new LinearLayout(activity);
        portionRow.setOrientation(LinearLayout.HORIZONTAL);
        portionRow.setGravity(Gravity.CENTER);
        portionRow.setPadding(0, 16, 0, 16);

        Button minusBtn = new Button(activity);
        minusBtn.setText("-10 г");
        minusBtn.setOnClickListener(v -> {
            portionGrams = Math.max(5, portionGrams - 10);
            refreshPreview();
        });

        portionView = new TextView(activity);
        portionView.setTextColor(Color.YELLOW);
        portionView.setTextSize(18f);
        portionView.setTypeface(null, Typeface.BOLD);
        portionView.setPadding(24, 0, 24, 0);

        Button plusBtn = new Button(activity);
        plusBtn.setText("+10 г");
        plusBtn.setOnClickListener(v -> {
            portionGrams += 10;
            refreshPreview();
        });

        portionRow.addView(minusBtn);
        portionRow.addView(portionView);
        portionRow.addView(plusBtn);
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

                Button favBtn = new Button(activity);
        favBtn.setText(activity.getString(R.string.food_save_fav_btn));
        favBtn.setOnClickListener(v -> saveToFavorites());
        root.addView(favBtn);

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
        confirmBtn.setBackgroundColor(Color.parseColor("#2E7D32"));
        confirmBtn.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams btnLp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnLp2.setMargins(10, 0, 0, 0);
        confirmBtn.setLayoutParams(btnLp2);

        actionRow.addView(cancelBtn);
        actionRow.addView(confirmBtn);
        root.addView(actionRow);

        refreshPreview();
        currentDialog = new AlertDialog.Builder(activity).setView(root).create();
        cancelBtn.setOnClickListener(v -> currentDialog.dismiss());
        confirmBtn.setOnClickListener(v -> {
            if (listener != null) listener.onCarbsSelected((carbsPer100 * portionGrams) / 100.0, foodName);
            currentDialog.dismiss();
        });
        currentDialog.show();
    }
    private void refreshPreview() {
        double factor = portionGrams / 100.0;
        double c = carbsPer100 * factor, p = protPer100 * factor, f = fatPer100 * factor;
        portionView.setText(String.format(Locale.US, "Порция: %.0f г", portionGrams));
        macrosView.setText(String.format(Locale.US, "Въглехидрати: %.1f г | Белтъчини: %.1f г | Мазнини: %.1f г", c, p, f));
        peakView.setMacros(c, p, f);
    }

    private void saveToFavorites() {
        try {
            String raw = PersistentStore.getString(PREF_FAVORITES);
            JSONArray arr = (raw == null || raw.isEmpty()) ? new JSONArray() : new JSONArray(raw);
            JSONObject item = new JSONObject();
            item.put("name", foodName); item.put("portion", portionGrams);
            item.put("c100", carbsPer100); item.put("p100", protPer100); item.put("f100", fatPer100);
            arr.put(item);
            PersistentStore.setString(PREF_FAVORITES, arr.toString());
            Toast.makeText(activity, "Запазено в Любими!", Toast.LENGTH_SHORT).show();
        } catch (Exception e) { Toast.makeText(activity, "Грешка при запис", Toast.LENGTH_SHORT).show(); }
    }

    public void showFavoritesDialog() {
        try {
            String raw = PersistentStore.getString(PREF_FAVORITES);
            JSONArray arr = (raw == null || raw.isEmpty()) ? new JSONArray() : new JSONArray(raw);
            if (arr.length() == 0) { Toast.makeText(activity, "Списъкът Любими е празен.", Toast.LENGTH_LONG).show(); return; }
            ScrollView scroll = new ScrollView(activity);
            LinearLayout list = new LinearLayout(activity);
            list.setOrientation(LinearLayout.VERTICAL); list.setPadding(24, 20, 24, 20);
            scroll.addView(list);
            AlertDialog favDialog = new AlertDialog.Builder(activity).setTitle("Любими храни").setView(scroll).setNegativeButton("Затвори", null).create();
            for (int i = 0; i < arr.length(); i++) {
                final int idx = i; JSONObject obj = arr.getJSONObject(i);
                String n = obj.optString("name", "Храна"); double port = obj.optDouble("portion", 100);
                double c100 = obj.optDouble("c100", 0), p100 = obj.optDouble("p100", 0), f100 = obj.optDouble("f100", 0);
                LinearLayout row = new LinearLayout(activity); row.setOrientation(LinearLayout.HORIZONTAL);
                Button selectBtn = new Button(activity);
                selectBtn.setText(String.format(Locale.US, "%s (%.0f г = %.1f г въгл.)", n, port, (c100 * port) / 100.0));
                selectBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                selectBtn.setOnClickListener(v -> { favDialog.dismiss(); showResultPreview(n, port, c100, p100, f100); });
                Button delBtn = new Button(activity); delBtn.setText("✕");
                delBtn.setOnClickListener(v -> { arr.remove(idx); PersistentStore.setString(PREF_FAVORITES, arr.toString()); favDialog.dismiss(); showFavoritesDialog(); });
                row.addView(selectBtn); row.addView(delBtn); list.addView(row);
            }
            favDialog.show();
        } catch (Exception e) { Toast.makeText(activity, "Грешка при зареждане", Toast.LENGTH_SHORT).show(); }
    }
}

