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
        textPaint.setTextSize(30f);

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
        float padTop = 46f;
        float padBottom = 46f;

        float chartW = w - padLeft - padRight;
        float chartH = h - padTop - padBottom;

               canvas.drawLine(padLeft, padTop + chartH, padLeft + chartW, padTop + chartH, gridPaint);

        if (carbs <= 0 && protein <= 0 && fat <= 0) {
            for (int i = 0; i <= 4; i++) {
                float x = padLeft + (chartW * i / 4f);
                canvas.drawLine(x, padTop, x, padTop + chartH, gridPaint);
                String lbl = i + "h";
                canvas.drawText(lbl, x - textPaint.measureText(lbl) / 2f, h - 10f, textPaint);
            }
            String empty = getContext().getString(R.string.food_peak_empty);
            canvas.drawText(empty, (w - textPaint.measureText(empty)) / 2f, padTop + chartH / 2f, textPaint);
            return;
        }

        double slowFactor = (fat * 1.5) + (protein * 0.65);
        double peakMinutes = 35.0 + Math.min(135.0, slowFactor * 2.2);
        double spread = 24.0 + Math.min(62.0, slowFactor * 0.9);

        double endMinutes = peakMinutes + (2.35 * spread * 1.15);
        int maxHours = (endMinutes <= 240.0) ? 4 : Math.min(10, (int) Math.ceil(endMinutes / 60.0));
        double maxMinutes = maxHours * 60.0;

        boolean hideOdd = (chartW / maxHours) < (textPaint.measureText("10h") + 14f);
        for (int i = 0; i <= maxHours; i++) {
            float x = padLeft + (chartW * i / (float) maxHours);
            canvas.drawLine(x, padTop, x, padTop + chartH, gridPaint);
            if (!hideOdd || i % 2 == 0) {
                String lbl = i + "h";
                canvas.drawText(lbl, x - textPaint.measureText(lbl) / 2f, h - 10f, textPaint);
            }
        }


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
       labelPaint.setTextSize(36f);
       labelPaint.setFakeBoldText(true);
       canvas.drawText(speedLabel, padLeft, 34f, labelPaint);
        
        // Гаусова/асиметрична крива за 240 минути (4 часа)
        Path curvePath = new Path();
        Path fillPath = new Path();

        int steps = 120;
        float peakX = padLeft;
        float peakY = padTop + chartH;
        double maxVal = 0;

        double[] vals = new double[steps + 1];
        for (int i = 0; i <= steps; i++) {
            double t = (maxMinutes * i) / steps;
            double sigma = (t < peakMinutes) ? (spread * 0.65) : (spread * 1.15);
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

            if (Math.abs(((maxMinutes * i) / steps) - peakMinutes) < (maxMinutes / steps)) {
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
