package io.github.aeriss99.docscanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

/** Foto dengan 4 titik sudut yang bisa digeser. */
public class SudutView extends View {
    final Bitmap foto;
    final float[] sudut;
    private final Matrix m = new Matrix();
    private final Paint garis = new Paint(Paint.ANTI_ALIAS_FLAG), isi = new Paint(Paint.ANTI_ALIAS_FLAG), halus = new Paint(Paint.FILTER_BITMAP_FLAG);
    private float skala = 1, geserX, geserY, selisihX, selisihY;
    private int pegang = -1;
    private final float dp;

    SudutView(Context c, Bitmap foto, float[] sudut) {
        super(c);
        this.foto = foto;
        this.sudut = sudut;
        dp = getResources().getDisplayMetrics().density;
        setContentDescription(c.getString(R.string.geser_sudut));
    }

    @Override protected void onSizeChanged(int w, int h, int a, int b) {
        float tepi = 24 * dp;
        skala = Math.min((w - 2 * tepi) / foto.getWidth(), (h - 2 * tepi) / foto.getHeight());
        geserX = (w - foto.getWidth() * skala) / 2;
        geserY = (h - foto.getHeight() * skala) / 2;
        m.setScale(skala, skala);
        m.postTranslate(geserX, geserY);
    }

    private float lx(int i) { return sudut[i * 2] * skala + geserX; }
    private float ly(int i) { return sudut[i * 2 + 1] * skala + geserY; }

    @Override protected void onDraw(Canvas c) {
        c.drawBitmap(foto, m, halus);
        Path p = new Path();
        p.moveTo(lx(0), ly(0));
        for (int i = 1; i < 4; i++) p.lineTo(lx(i), ly(i));
        p.close();
        isi.setStyle(Paint.Style.FILL);
        isi.setColor(0x28ffd447);
        c.drawPath(p, isi);
        garis.setStyle(Paint.Style.STROKE);
        garis.setStrokeWidth(3 * dp);
        garis.setColor(0xffffd447);
        c.drawPath(p, garis);
        for (int i = 0; i < 4; i++) {
            isi.setColor(0xffffffff);
            c.drawCircle(lx(i), ly(i), 11 * dp, isi);
            c.drawCircle(lx(i), ly(i), 11 * dp, garis);
        }
        if (pegang >= 0) kacaPembesar(c);
    }

    private void kacaPembesar(Canvas c) {
        float r = 56 * dp, x = lx(pegang) < getWidth() / 2f ? getWidth() - r - 12 * dp : r + 12 * dp, y = r + 12 * dp;
        c.save();
        Path lingkaran = new Path();
        lingkaran.addCircle(x, y, r, Path.Direction.CW);
        c.clipPath(lingkaran);
        c.drawColor(0xff11163a);
        c.translate(x, y);
        c.scale(2.5f, 2.5f);
        c.translate(-lx(pegang), -ly(pegang));
        c.drawBitmap(foto, m, halus);
        c.restore();
        c.drawCircle(x, y, r, garis);
        c.drawLine(x - 9 * dp, y, x + 9 * dp, y, garis);
        c.drawLine(x, y - 9 * dp, x, y + 9 * dp, garis);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                float dekat = 56 * dp;
                pegang = -1;
                for (int i = 0; i < 4; i++) {
                    float d = (float) Math.hypot(lx(i) - x, ly(i) - y);
                    if (d < dekat) { dekat = d; pegang = i; }
                }
                if (pegang < 0) return false;
                selisihX = lx(pegang) - x;
                selisihY = ly(pegang) - y;
                break;
            case MotionEvent.ACTION_MOVE:
                if (pegang < 0) return false;
                sudut[pegang * 2] = Math.max(0, Math.min(foto.getWidth() - 1, (x + selisihX - geserX) / skala));
                sudut[pegang * 2 + 1] = Math.max(0, Math.min(foto.getHeight() - 1, (y + selisihY - geserY) / skala));
                break;
            default:
                pegang = -1;
        }
        invalidate();
        return true;
    }
}
