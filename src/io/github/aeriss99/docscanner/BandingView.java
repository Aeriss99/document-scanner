package io.github.aeriss99.docscanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Perbandingan sebelum dan sesudah dengan garis yang bisa digeser. */
public class BandingView extends View {
    private final Bitmap sebelum, sesudah;
    private final Matrix m = new Matrix();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF bidang = new RectF();
    private final String tSebelum, tSesudah;
    private final float dp;
    private Shader latar;
    float letak;

    BandingView(Context c, Bitmap sebelum, Bitmap sesudah, float letak, Typeface huruf) {
        super(c);
        this.sebelum = sebelum;
        this.sesudah = sesudah;
        this.letak = letak;
        dp = getResources().getDisplayMetrics().density;
        tSebelum = c.getString(R.string.sebelum);
        tSesudah = c.getString(R.string.sesudah);
        p.setTypeface(huruf);
        setContentDescription(tSebelum + ", " + tSesudah);
    }

    @Override protected void onSizeChanged(int w, int h, int a, int b) {
        float k = Math.min((w - 40 * dp) / sesudah.getWidth(), (h - 60 * dp) / sesudah.getHeight());
        float lw = sesudah.getWidth() * k, lh = sesudah.getHeight() * k, x = (w - lw) / 2, y = (h - 16 * dp - lh) / 2;
        bidang.set(x, y, x + lw, y + lh);
        m.setScale(k, k);
        m.postTranslate(x, y);
        latar = new LinearGradient(0, 0, 0, h, 0xffe3e8ff, 0xffcfd8ff, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas c) {
        p.setShader(latar);
        c.drawRect(0, 0, getWidth(), getHeight(), p);
        p.setShader(null);
        for (int i = 6; i > 0; i--) { // bayangan lembut
            p.setColor(0x0811163a);
            c.drawRoundRect(bidang.left - i * dp, bidang.top, bidang.right + i * dp, bidang.bottom + 2 * i * dp, 6 * dp, 6 * dp, p);
        }
        p.setColor(0xffffffff);
        c.drawBitmap(sesudah, m, p);
        float x = bidang.left + bidang.width() * letak;
        c.save();
        c.clipRect(bidang.left, bidang.top, x, bidang.bottom);
        c.drawBitmap(sebelum, m, p);
        c.restore();
        p.setColor(0xffffd447);
        c.drawRect(x - 2 * dp, bidang.top, x + 2 * dp, bidang.bottom, p);
        float y = bidang.centerY();
        c.drawCircle(x, y, 22 * dp, p);
        p.setColor(0xff11163a);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.4f * dp);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int s = -1; s <= 1; s += 2) {
            c.drawLine(x + s * 9 * dp, y, x + s * 4 * dp, y - 5 * dp, p);
            c.drawLine(x + s * 9 * dp, y, x + s * 4 * dp, y + 5 * dp, p);
        }
        p.setStyle(Paint.Style.FILL);
        label(c, tSebelum, true, 0xff11163a, 0xffffffff);
        label(c, tSesudah, false, 0xffffd447, 0xff11163a);
    }

    private void label(Canvas c, String s, boolean kiri, int warna, int tinta) {
        p.setTextSize(13 * dp);
        float w = p.measureText(s) + 24 * dp, y = getHeight() - 36 * dp, x = kiri ? 20 * dp : getWidth() - 20 * dp - w;
        p.setColor(warna);
        c.drawRoundRect(x, y, x + w, y + 28 * dp, 14 * dp, 14 * dp, p);
        p.setColor(tinta);
        c.drawText(s, x + 12 * dp, y + 18.5f * dp, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        letak = Math.max(0, Math.min(1, (e.getX() - bidang.left) / Math.max(1, bidang.width())));
        invalidate();
        return true;
    }
}
