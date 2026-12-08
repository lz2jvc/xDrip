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
                Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse("https://google.com"));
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
                String url = "https://openfoodfacts.org" + barcode + ".json";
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
