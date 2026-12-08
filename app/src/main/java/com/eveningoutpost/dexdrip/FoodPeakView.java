package com.eveningoutpost.dexdrip;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

public class FoodPeakView extends View {

    private double carbs = 0;
    private double protein = 0;
    private double fat = 0;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint curvePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public FoodPeakView(Context context) {
        super(context);
        init();
    }

    public FoodPeakView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        gridPaint.setColor(Color.parseColor("#33FFFFFF"));
        gridPaint.setStrokeWidth(2f);

        textPaint.setColor(Color.parseColor("#CCFFFFFF"));
        textPaint.setTextSize(26f);

        curvePaint.setStyle(Paint.Style.STROKE);
        curvePaint.setStrokeWidth(6f);

        markerPaint.setStyle(Paint.Style.FILL);
    }

    public void setMacros(double carbs, double protein, double fat) {
        this.carbs = Math.max(0, carbs);
        this.protein = Math.max(0, protein);
        this.fat = Math.max(0, fat);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float padLeft = 24f;
        float padRight = 24f;
        float padTop = 36f;
        float padBottom = 42f;

        float chartW = w - padLeft - padRight;
        float chartH = h - padTop - padBottom;

        // Хоризонтална основа и вертикални маркери през 1 час (0ч, 1ч, 2ч, 3ч, 4ч)
        canvas.drawLine(padLeft, padTop + chartH, padLeft + chartW, padTop + chartH, gridPaint);
        String[] labels = {"0h", "1h", "2h", "3h", "4h"};
        for (int i = 0; i <= 4; i++) {
            float x = padLeft + (chartW * i / 4f);
            canvas.drawLine(x, padTop, x, padTop + chartH, gridPaint);
            float tw = textPaint.measureText(labels[i]);
            canvas.drawText(labels[i], x - tw / 2f, h - 10f, textPaint);
        }

        if (carbs <= 0 && protein <= 0 && fat <= 0) {
            String empty = getContext().getString(R.string.food_peak_empty);
            float ew = textPaint.measureText(empty);
            canvas.drawText(empty, (w - ew) / 2f, padTop + chartH / 2f, textPaint);
            return;
        }

        // Изчисляване на времето на пика (в минути) и остротата според мазнините и белтъчините
        // Бързи въглехидрати: пик около 30-40 мин; с мазнини/белтъчини: разтяга се до 90-180 мин
        double slowFactor = (fat * 1.6) + (protein * 0.7);
        double peakMinutes = 35.0 + Math.min(135.0, slowFactor * 2.2);
        double spread = 25.0 + Math.min(85.0, slowFactor * 1.4);

        // Определяне на цвят според скоростта на пика
        int mainColor;
        String speedLabel;
        if (peakMinutes < 55) {
            mainColor = Color.parseColor("#FF5252"); // Червено - бърз пик
            speedLabel = getContext().getString(R.string.food_peak_fast, (int) peakMinutes);
        } else if (peakMinutes < 95) {
            mainColor = Color.parseColor("#FFB74D"); // Оранжево - среден пик
            speedLabel = getContext().getString(R.string.food_peak_medium, (int) peakMinutes);
        } else {
            mainColor = Color.parseColor("#4CAF50"); // Зелено - бавен/плавен пик
            speedLabel = getContext().getString(R.string.food_peak_slow, (int) peakMinutes);
        }

        curvePaint.setColor(mainColor);
        markerPaint.setColor(mainColor);

        // Надпис за очаквания пик горе вляво
        Paint labelPaint = new Paint(textPaint);
        labelPaint.setColor(mainColor);
        labelPaint.setFakeBoldText(true);
        canvas.drawText(speedLabel, padLeft, 26f, labelPaint);

        // Гаусова/асиметрична крива за 240 минути (4 часа)
        Path curvePath = new Path();
        Path fillPath = new Path();

        int steps = 120;
        float peakX = padLeft;
        float peakY = padTop + chartH;
        double maxVal = 0;

        double[] vals = new double[steps + 1];
        for (int i = 0; i <= steps; i++) {
            double t = (240.0 * i) / steps;
            double sigma = (t < peakMinutes) ? (spread * 0.65) : (spread * 1.25);
            double diff = t - peakMinutes;
            double v = Math.exp(-(diff * diff) / (2.0 * sigma * sigma));
            // Плавно зануляване в началото
            if (t < 15.0) v *= (t / 15.0);
            vals[i] = v;
            if (v > maxVal) maxVal = v;
        }

        // Височината на кривата се мащабира спрямо количеството въглехидрати (до 100g = пълна височина)
        float heightScale = (float) Math.min(1.0, Math.max(0.25, carbs / 80.0));

        fillPath.moveTo(padLeft, padTop + chartH);
        for (int i = 0; i <= steps; i++) {
            float x = padLeft + (chartW * i / steps);
            float norm = (maxVal > 0) ? (float) (vals[i] / maxVal) : 0f;
            float y = (padTop + chartH) - (norm * chartH * 0.85f * heightScale);

            if (i == 0) {
                curvePath.moveTo(x, y);
            } else {
                curvePath.lineTo(x, y);
            }
            fillPath.lineTo(x, y);

            if (Math.abs(((240.0 * i) / steps) - peakMinutes) < 2.5) {
                peakX = x;
                peakY = y;
            }
        }
        fillPath.lineTo(padLeft + chartW, padTop + chartH);
        fillPath.close();

        fillPaint.setShader(new LinearGradient(0, padTop, 0, padTop + chartH,
                Color.argb(90, Color.red(mainColor), Color.green(mainColor), Color.blue(mainColor)),
                Color.TRANSPARENT, Shader.TileMode.CLAMP));

        canvas.drawPath(fillPath, fillPaint);
        canvas.drawPath(curvePath, curvePaint);
        canvas.drawCircle(peakX, peakY, 9f, markerPaint);
    }
}
