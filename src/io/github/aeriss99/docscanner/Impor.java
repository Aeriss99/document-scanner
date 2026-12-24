package io.github.aeriss99.docscanner;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Memasukkan PDF atau foto dari HP ke dokumen. Halaman PDF digambar ulang jadi gambar 200 dpi. */
final class Impor {
    private Impor() {}

    static String nama(Context c, Uri u) {
        String n = null;
        Cursor k = null;
        try {
            k = c.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (k != null && k.moveToFirst()) n = k.getString(0);
        } catch (RuntimeException e) { /* pakai nama cadangan */ }
        finally { if (k != null) k.close(); }
        if (n == null) n = "File";
        int t = n.lastIndexOf('.');
        return t > 0 ? n.substring(0, t) : n;
    }

    /** Mengembalikan ukuran file asal dalam byte. */
    static long masukkan(Context c, Uri u, Dokumen d) throws IOException {
        File f = new File(c.getCacheDir(), "impor_" + System.nanoTime());
        try {
            InputStream i = c.getContentResolver().openInputStream(u);
            if (i == null) throw new IOException(c.getString(R.string.g_foto));
            Dokumen.salin(i, new FileOutputStream(f));
            byte[] awal = new byte[1024];
            FileInputStream b = new FileInputStream(f);
            int n;
            try { n = b.read(awal); } finally { b.close(); }
            if (n > 0 && new String(awal, 0, n, "ISO-8859-1").contains("%PDF")) pdf(c, f, d); else foto(c, f, d);
            return f.length();
        } finally { f.delete(); }
    }

    private static void pdf(Context c, File f, Dokumen d) throws IOException {
        ParcelFileDescriptor p = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer r;
        try { r = new PdfRenderer(p); }
        catch (Exception e) { p.close(); throw new IOException(c.getString(R.string.g_pdf_buka)); }
        try {
            for (int i = 0; i < r.getPageCount(); i++) {
                PdfRenderer.Page h = r.openPage(i);
                Bitmap b;
                try {
                    float k = Math.min(200 / 72f, 2600f / Math.max(h.getWidth(), h.getHeight()));
                    b = Bitmap.createBitmap(Math.max(1, Math.round(h.getWidth() * k)), Math.max(1, Math.round(h.getHeight() * k)), Bitmap.Config.ARGB_8888);
                    b.eraseColor(0xffffffff);
                    h.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                } finally { h.close(); }
                d.tambah(b);
                b.recycle();
            }
        } finally { r.close(); }
    }

    private static void foto(Context c, File f, Dokumen d) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) throw new IOException(c.getString(R.string.g_foto));
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= 2000) s *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = s;
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b == null) throw new IOException(c.getString(R.string.g_foto));
        int a = 1;
        try { a = new ExifInterface(f.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1); } catch (IOException e) { /* bukan JPEG */ }
        float k = Math.min(1f, 2600f / Math.max(b.getWidth(), b.getHeight()));
        Matrix m = new Matrix();
        m.postScale(k, k);
        m.postRotate(a == 6 ? 90 : a == 3 ? 180 : a == 8 ? 270 : 0);
        Bitmap h = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        d.tambah(h);
        if (h != b) b.recycle();
        h.recycle();
    }
}
