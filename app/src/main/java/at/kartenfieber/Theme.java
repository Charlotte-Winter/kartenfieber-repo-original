package at.kartenfieber;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

/** Neon-Design: alle Farben, Buttons und Karten. */
final class Theme {
    static final int PINK = 0xFFFF2E78, CYAN = 0xFF00D4FF, PANEL = 0x33FFFFFF;

    static int color(char c) {
        switch (c) {
            case 'R': return 0xFFFF3B5C;
            case 'G': return 0xFF19D98B;
            case 'B': return 0xFF2F8CFF;
            case 'Y': return 0xFFFFC53D;
            default: return 0xFF8E4DFF;
        }
    }

    static GradientDrawable background() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B0820, 0xFF1D1147, 0xFF3A0F4E});
    }

    static GradientDrawable box(int fill, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        return d;
    }

    static void button(Button b) {
        float dp = b.getResources().getDisplayMetrics().density;
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{PINK, 0xFF7B3DFF});
        d.setCornerRadius(28 * dp);
        d.setStroke(Math.round(dp), 0x88FFFFFF);
        b.setBackground(d);
        b.setTextColor(Color.WHITE);
        b.setTextSize(17);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(Math.round(54 * dp));
    }

    static void title(TextView t) {
        t.setTextSize(40);
        t.setTypeface(Typeface.create("sans-serif-black", Typeface.ITALIC));
        t.setShadowLayer(30, 0, 0, PINK);
    }

    /** Selbst gezeichnete Spielkarte. */
    static class Card extends View {
        private final String card;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Card(Context context, String card, boolean bright) {
            super(context);
            this.card = card;
            setAlpha(bright ? 1f : 0.4f);
            setContentDescription(card);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = w * 0.16f, m = w * 0.06f;
            char c = card.charAt(0);
            RectF face = new RectF(m, m, w - m, h - m);

            // Leuchtrand
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(color(c));
            for (int i = 3; i > 0; i--) {
                paint.setStrokeWidth(m * i * 0.65f);
                paint.setAlpha(50);
                canvas.drawRoundRect(face, r, r, paint);
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
            int[] colors = c == 'W'
                    ? new int[]{color('R'), color('Y'), color('G'), color('B')}
                    : new int[]{color(c), dark(color(c))};
            paint.setShader(new LinearGradient(0, 0, w, h, colors, null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(face, r, r, paint);
            paint.setShader(null);

            // Dunkle Raute in der Mitte
            paint.setColor(0xCC0B0820);
            canvas.save();
            canvas.rotate(45, w / 2, h / 2);
            float d = w * 0.27f;
            canvas.drawRoundRect(new RectF(w / 2 - d, h / 2 - d, w / 2 + d, h / 2 + d), r, r, paint);
            canvas.restore();

            String label = label(card.charAt(1));
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif-black", Typeface.ITALIC));
            paint.setTextSize(w * 0.40f);
            canvas.drawText(label, w / 2, h / 2 - (paint.ascent() + paint.descent()) / 2, paint);
            paint.setTextSize(w * 0.19f);
            canvas.drawText(label, w * 0.23f, h * 0.18f, paint);
            canvas.drawText(label, w * 0.77f, h * 0.90f, paint);
        }

        private static int dark(int color) {
            return Color.rgb(Color.red(color) / 2, Color.green(color) / 2, Color.blue(color) / 2);
        }

        private static String label(char v) {
            switch (v) {
                case 'S': return "⊘";
                case 'V': return "⇄";
                case 'D': return "+2";
                case 'W': return "★";
                case 'F': return "+4";
                case '-': return "?";
                default: return String.valueOf(v);
            }
        }
    }
}
