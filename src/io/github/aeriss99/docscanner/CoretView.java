package io.github.aeriss99.docscanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/**
 * Satu kanvas untuk tiga kegiatan: menggambar tanda tangan (foto null),
 * menghapus noda (teken null), dan menempatkan tanda tangan di halaman.
 */
public class CoretView extends View {
    static final int TINTA = 0xff14238c;
    private final Bitmap foto;
    private final Path teken;
    private final float tebalTeken;
    private final List<Path> coretan = new ArrayList<Path>();
    private final Matrix m = new Matrix();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF batas = new RectF();
    private final ScaleGestureDetector cubit;
    private final float dp;
    private float skala = 1, geserX, geserY, akhirX, akhirY;
    private float tx, ty, ts = 0; // letak tanda tangan dalam koordinat foto
    private boolean siap;

    CoretView(Context c, Bitmap foto, Path teken, float tebalTeken) {
        super(c);
        this.foto = foto;
        this.teken = teken;
        this.tebalTeken = tebalTeken;
        dp = getResources().getDisplayMetrics().density;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        cubit = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                ts = Math.max(0.05f, Math.min(8f, ts * d.getScaleFactor()));
                invalidate();
                return true;
            }
        });
        if (teken != null) teken.computeBounds(batas, true);
    }

    @Override protected void onSizeChanged(int w, int h, int a, int b) {
        if (foto == null) return;
        skala = Math.min((w - 32 * dp) / foto.getWidth(), (h - 32 * dp) / foto.getHeight());
        geserX = (w - foto.getWidth() * skala) / 2;
        geserY = (h - foto.getHeight() * skala) / 2;
        m.setScale(skala, skala);
        m.postTranslate(geserX, geserY);
        if (teken != null && !siap) {
            ts = foto.getWidth() * 0.32f / Math.max(1, batas.width());
            tx = foto.getWidth() * 0.68f;
            ty = foto.getHeight() * 0.80f;
            siap = true;
        }
    }

    boolean adaCoretan() { return !coretan.isEmpty(); }

    void urungkan() {
        if (!coretan.isEmpty()) coretan.remove(coretan.size() - 1);
        invalidate();
    }

    float tebal() { return 3.2f * dp; }

    Path gabungan() {
        Path g = new Path();
        for (Path c : coretan) g.addPath(c);
        return g;
    }

    /** Hasil akhir pada ukuran penuh. */
    Bitmap hasil() {
        Bitmap b = foto.copy(Bitmap.Config.ARGB_8888, true);
        lukis(new Canvas(b));
        return b;
    }

    private float lebarHapus() { return foto.getWidth() * 0.035f; }

    private void lukis(Canvas c) {
        p.setStyle(Paint.Style.STROKE);
        if (teken == null) {
            p.setColor(0xffffffff);
            p.setStrokeWidth(lebarHapus());
            for (Path h : coretan) c.drawPath(h, p);
        } else {
            c.save();
            c.translate(tx, ty);
            c.scale(ts, ts);
            c.translate(-batas.centerX(), -batas.centerY());
            p.setColor(TINTA);
            p.setStrokeWidth(tebalTeken);
            c.drawPath(teken, p);
            c.restore();
        }
    }

    @Override protected void onDraw(Canvas c) {
        if (foto == null) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0xffc5cbe6);
            p.setStrokeWidth(1.5f * dp);
            c.drawLine(28 * dp, getHeight() * 0.72f, getWidth() - 28 * dp, getHeight() * 0.72f, p);
            p.setColor(TINTA);
            p.setStrokeWidth(tebal());
            for (Path t : coretan) c.drawPath(t, p);
            return;
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xffffffff);
        c.drawBitmap(foto, m, p);
        c.save();
        c.concat(m);
        c.clipRect(0, 0, foto.getWidth(), foto.getHeight());
        lukis(c);
        if (teken != null) {
            float w = batas.width() * ts / 2 + 20 / skala, h = batas.height() * ts / 2 + 20 / skala;
            p.setColor(0xffffd447);
            p.setStrokeWidth(2 * dp / skala);
            c.drawRect(tx - w, ty - h, tx + w, ty + h, p);
        }
        c.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = (e.getX() - geserX) / skala, y = (e.getY() - geserY) / skala;
        if (teken != null) {
            cubit.onTouchEvent(e);
            int aksi = e.getActionMasked();
            if (aksi == MotionEvent.ACTION_MOVE && !cubit.isInProgress() && e.getPointerCount() == 1) {
                tx = Math.max(0, Math.min(foto.getWidth(), tx + x - akhirX));
                ty = Math.max(0, Math.min(foto.getHeight(), ty + y - akhirY));
                invalidate();
            }
            if (aksi == MotionEvent.ACTION_POINTER_UP) { // hindari lompatan saat satu jari diangkat
                int sisa = e.getActionIndex() == 0 ? 1 : 0;
                x = (e.getX(sisa) - geserX) / skala;
                y = (e.getY(sisa) - geserY) / skala;
            }
            akhirX = x;
            akhirY = y;
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            Path b = new Path();
            b.moveTo(x, y);
            b.lineTo(x + 0.1f, y);
            coretan.add(b);
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !coretan.isEmpty()) {
            Path b = coretan.get(coretan.size() - 1);
            b.quadTo(akhirX, akhirY, (akhirX + x) / 2, (akhirY + y) / 2);
        }
        akhirX = x;
        akhirY = y;
        invalidate();
        return true;
    }
}
