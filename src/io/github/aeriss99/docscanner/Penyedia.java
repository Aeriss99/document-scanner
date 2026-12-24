package io.github.aeriss99.docscanner;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Meminjamkan satu file ke aplikasi kamera atau aplikasi tujuan berbagi. Hanya folder cache/bagi. */
public class Penyedia extends ContentProvider {
    static File folder(Context c) {
        File f = new File(c.getCacheDir(), "bagi");
        f.mkdirs();
        return f;
    }

    static Uri uri(File f) {
        return new Uri.Builder().scheme("content").authority("io.github.aeriss99.docscanner.berkas").appendPath(f.getName()).build();
    }

    private File berkas(Uri u) throws FileNotFoundException {
        try {
            File dasar = folder(getContext()).getCanonicalFile();
            File f = new File(dasar, String.valueOf(u.getLastPathSegment())).getCanonicalFile();
            if (!dasar.equals(f.getParentFile())) throw new FileNotFoundException("di luar folder");
            return f;
        } catch (FileNotFoundException e) {
            throw e;
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(berkas(u), ParcelFileDescriptor.parseMode(mode));
    }

    @Override public Cursor query(Uri u, String[] kolom, String s, String[] a, String o) {
        if (kolom == null) kolom = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(kolom, 1);
        try {
            File f = berkas(u);
            Object[] isi = new Object[kolom.length];
            for (int i = 0; i < kolom.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(kolom[i])) isi[i] = f.getName();
                else if (OpenableColumns.SIZE.equals(kolom[i])) isi[i] = f.length();
            }
            c.addRow(isi);
        } catch (FileNotFoundException e) { /* kursor kosong */ }
        return c;
    }

    @Override public String getType(Uri u) {
        String n = String.valueOf(u.getLastPathSegment()).toLowerCase(java.util.Locale.US);
        for (int i = 0; i < Dokumen.FORMAT.length; i++) if (n.endsWith("." + Dokumen.FORMAT[i])) return Dokumen.JENIS[i];
        return "application/octet-stream";
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
