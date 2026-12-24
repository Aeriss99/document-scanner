package io.github.aeriss99.docscanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import android.util.Base64;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Satu dokumen = satu folder berisi nama.txt dan hal_0001.jpg, hal_0002.jpg, dan seterusnya.
 * Halaman kartu identitas bernama hal_0001_kartu.jpg; di PDF ukurannya sama dengan kartu asli.
 */
final class Dokumen {
    static final int ASLI = 0, SEDANG = 1, KECIL = 2;
    static final double TINGGI_KARTU = 53.98; // mm, ukuran KTP dan SIM; lebarnya mengikuti gambar (satu atau dua sisi)
    static final int BATAS_KECIL = 300 * 1000;

    final File folder;

    Dokumen(File folder) { this.folder = folder; }

    static File induk(Context c) {
        File f = new File(c.getFilesDir(), "dokumen");
        f.mkdirs();
        return f;
    }

    static Dokumen baru(Context c, String nama) throws IOException {
        File f = new File(induk(c), String.valueOf(System.currentTimeMillis()));
        if (!f.mkdirs()) throw new IOException("Folder tidak bisa dibuat");
        Dokumen d = new Dokumen(f);
        d.gantiNama(nama);
        return d;
    }

    static List<Dokumen> semua(Context c) {
        List<Dokumen> r = new ArrayList<Dokumen>();
        File[] isi = induk(c).listFiles();
        if (isi != null) for (File f : isi) {
            Dokumen d = new Dokumen(f);
            if (f.isDirectory() && !d.halaman().isEmpty()) r.add(d);
        }
        Collections.sort(r, new Comparator<Dokumen>() {
            public int compare(Dokumen a, Dokumen b) { return b.folder.getName().compareTo(a.folder.getName()); }
        });
        return r;
    }

    String nama() {
        try {
            String s = new String(baca(new File(folder, "nama.txt")), "UTF-8").trim();
            return s.isEmpty() ? "Tanpa nama" : s;
        } catch (IOException e) { return "Tanpa nama"; }
    }

    void gantiNama(String s) throws IOException {
        FileOutputStream o = new FileOutputStream(new File(folder, "nama.txt"));
        try { o.write(s.getBytes("UTF-8")); } finally { o.close(); }
    }

    long waktu() {
        try { return Long.parseLong(folder.getName()); } catch (NumberFormatException e) { return folder.lastModified(); }
    }

    List<File> halaman() {
        List<File> r = new ArrayList<File>();
        File[] isi = folder.listFiles();
        if (isi != null) { Arrays.sort(isi); for (File f : isi) if (f.getName().startsWith("hal_") && f.getName().endsWith(".jpg")) r.add(f); }
        return r;
    }

    static boolean kartu(File f) { return f.getName().endsWith("_kartu.jpg"); }

    private File berikutnya(boolean kartu) {
        List<File> h = halaman();
        int n = h.isEmpty() ? 0 : Integer.parseInt(h.get(h.size() - 1).getName().substring(4, 8));
        return new File(folder, String.format(java.util.Locale.US, "hal_%04d" + (kartu ? "_kartu" : "") + ".jpg", n + 1));
    }

    void tambah(Bitmap b) throws IOException { tambah(b, false); }

    void tambah(Bitmap b, boolean kartu) throws IOException {
        File jadi = berikutnya(kartu), sementara = new File(folder, "sementara");
        OutputStream o = new BufferedOutputStream(new FileOutputStream(sementara));
        try { b.compress(Bitmap.CompressFormat.JPEG, 93, o); } finally { o.close(); }
        if (!sementara.renameTo(jadi)) throw new IOException("Halaman tidak tersimpan");
    }

    /** Menukar urutan dua halaman; penanda kartu ikut pindah. */
    static void tukar(File a, File b) throws IOException {
        File d = a.getParentFile(), t = new File(d, "tukar");
        String na = a.getName().substring(0, 8), nb = b.getName().substring(0, 8);
        File ab = new File(d, nb + a.getName().substring(8)), ba = new File(d, na + b.getName().substring(8));
        if (!a.renameTo(t) || !b.renameTo(ba) || !t.renameTo(ab)) throw new IOException("Urutan gagal diubah");
    }

    void salinDari(Dokumen lain) throws IOException {
        for (File f : lain.halaman()) salin(new FileInputStream(f), new FileOutputStream(berikutnya(kartu(f))));
    }

    void hapus() {
        File[] isi = folder.listFiles();
        if (isi != null) for (File f : isi) f.delete();
        folder.delete();
    }

    /** Membuat PDF di folder berbagi. */
    File pdf(Context c, int ukuran, String sandi) throws IOException {
        synchronized (Dokumen.class) { return buatPdf(c, ukuran, sandi); }
    }

    /** Untuk printer: kartu ditaruh di tengah A4 supaya tercetak pada ukuran asli, tidak dibesarkan printer. */
    File pdfCetak(File f) throws IOException {
        synchronized (Dokumen.class) { tulisPdf(f, 0, 0, null, true); }
        return f;
    }

    private File buatPdf(Context c, int ukuran, String sandi) throws IOException {
        String aman = nama().replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        File f = new File(Penyedia.folder(c), (aman.isEmpty() ? "Dokumen" : aman) + ".pdf");
        if (ukuran == ASLI) tulisPdf(f, 0, 0, sandi, false);
        else if (ukuran == SEDANG) tulisPdf(f, 1754, 72, sandi, false);
        else {
            int[][] coba = {{1600, 60}, {1400, 50}, {1240, 42}, {1100, 34}, {960, 26}};
            for (int[] k : coba) { tulisPdf(f, k[0], k[1], sandi, false); if (f.length() <= BATAS_KECIL) break; }
        }
        return f;
    }

    private void tulisPdf(File f, int sisi, int mutu, String sandi, boolean cetak) throws IOException {
        OutputStream o = new BufferedOutputStream(new FileOutputStream(f));
        try {
            TulisPdf p = new TulisPdf(o, sandi);
            for (File h : halaman()) {
                if (sisi == 0) {
                    BitmapFactory.Options u = new BitmapFactory.Options();
                    u.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(h.getPath(), u);
                    p.tambah(baca(h), u.outWidth, u.outHeight, kartu(h) ? TINGGI_KARTU * u.outWidth / u.outHeight : 0, cetak);
                    continue;
                }
                Bitmap b = BitmapFactory.decodeFile(h.getPath());
                if (b == null) throw new IOException("Halaman rusak");
                float k = Math.min(1f, (float) sisi / Math.max(b.getWidth(), b.getHeight()));
                Bitmap s = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
                ByteArrayOutputStream j = new ByteArrayOutputStream();
                s.compress(Bitmap.CompressFormat.JPEG, mutu, j);
                p.tambah(j.toByteArray(), s.getWidth(), s.getHeight(), kartu(h) ? TINGGI_KARTU * s.getWidth() / s.getHeight() : 0, cetak);
                if (s != b) s.recycle();
                b.recycle();
            }
            p.tutup();
        } finally { o.close(); }
    }

    static final String[] FORMAT = {"pdf", "jpg", "png", "webp", "svg"};
    static final String[] JENIS = {"application/pdf", "image/jpeg", "image/png", "image/webp", "image/svg+xml"};

    /**
     * Tiap halaman jadi satu file gambar di folder berbagi. format: 1 JPG, 2 PNG, 3 WEBP, 4 SVG.
     * Ukuran mengikuti pilihan Asli/Sedang/Kecil. SVG berisi foto halaman pada ukuran kertas sebenarnya (mm).
     */
    List<File> gambar(Context c, int format, int ukuran) throws IOException {
        synchronized (Dokumen.class) {
            String aman = nama().replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
            if (aman.isEmpty()) aman = "Dokumen";
            List<File> hal = halaman(), r = new ArrayList<File>();
            int sisi = ukuran == ASLI ? 0 : ukuran == SEDANG ? 1754 : 1240, mutu = ukuran == ASLI ? 95 : ukuran == SEDANG ? 85 : 70;
            for (int i = 0; i < hal.size(); i++) {
                File h = hal.get(i);
                File f = new File(Penyedia.folder(c), aman + (hal.size() > 1 ? " " + (i + 1) : "") + "." + FORMAT[format]);
                Bitmap b = BitmapFactory.decodeFile(h.getPath());
                if (b == null) throw new IOException("Halaman rusak");
                float k = sisi == 0 ? 1f : Math.min(1f, (float) sisi / Math.max(b.getWidth(), b.getHeight()));
                Bitmap s = k >= 1f ? b : Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
                OutputStream o = new BufferedOutputStream(new FileOutputStream(f));
                try {
                    if (format == 1) s.compress(Bitmap.CompressFormat.JPEG, mutu, o);
                    else if (format == 2) s.compress(Bitmap.CompressFormat.PNG, 100, o);
                    else if (format == 3) s.compress(Bitmap.CompressFormat.WEBP, mutu, o);
                    else tulisSvg(o, s, mutu, kartu(h));
                } finally { o.close(); }
                if (s != b) s.recycle();
                b.recycle();
                r.add(f);
            }
            return r;
        }
    }

    private static void tulisSvg(OutputStream o, Bitmap b, int mutu, boolean kartu) throws IOException {
        int w = b.getWidth(), h = b.getHeight();
        double lebar, tinggi;
        if (kartu) { tinggi = TINGGI_KARTU; lebar = TINGGI_KARTU * w / h; }
        else {
            // Sama seperti PDF: A4 kalau rasionya dekat A4, selain itu seukuran gambar dengan skala A4.
            double pw = w > h ? 297 : 210, ph = w > h ? 210 : 297, k = Math.min(pw / w, ph / h);
            lebar = w * k; tinggi = h * k;
            if (lebar >= pw * 0.93 && tinggi >= ph * 0.93) { lebar = pw; tinggi = ph; }
        }
        ByteArrayOutputStream j = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, mutu, j);
        String l = String.format(Locale.US, "%.2f", lebar), t = String.format(Locale.US, "%.2f", tinggi);
        String kepala = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\"" + l + "mm\" height=\"" + t + "mm\" viewBox=\"0 0 " + l + " " + t + "\">\n"
                + "<rect width=\"100%\" height=\"100%\" fill=\"#ffffff\"/>\n"
                + "<image width=\"" + l + "\" height=\"" + t + "\" preserveAspectRatio=\"xMidYMid meet\" xlink:href=\"data:image/jpeg;base64,";
        o.write(kepala.getBytes("UTF-8"));
        o.write(Base64.encode(j.toByteArray(), Base64.NO_WRAP));
        o.write("\"/>\n</svg>\n".getBytes("UTF-8"));
    }

    static byte[] baca(File f) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        salin(new FileInputStream(f), o);
        return o.toByteArray();
    }

    static void salin(InputStream i, OutputStream o) throws IOException {
        try {
            byte[] b = new byte[65536];
            for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
        } finally { i.close(); o.close(); }
    }
}
