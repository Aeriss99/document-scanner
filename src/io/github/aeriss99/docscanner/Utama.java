package io.github.aeriss99.docscanner;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Semua layar aplikasi. Satu Activity, tiap layar satu metode. */
public class Utama extends Dasar {
    private static final int MINTA_KAMERA = 1, MINTA_GALERI = 2, MINTA_SIMPAN = 3, MINTA_IZIN = 4, MINTA_GABUNG = 5, MINTA_KOMPRES = 6;
    private static final int BERANDA = 0, SEMUA = 1, POTONG = 2, FILTER = 3, CORET = 4, KTP = 5, DETAIL = 6, ATUR = 7, KAMERA = 8, GABUNG = 9;

    private int layar = BERANDA;

    // Harus selamat saat Android menutup aplikasi sewaktu kamera terbuka
    private String fotoKamera, folderDokumen, ktpDepan, fileSimpan;
    private boolean modeKtp;

    private final ArrayList<Uri> antrean = new ArrayList<Uri>();
    private Bitmap foto, lurus, tersaring, ktpBelakang;
    private float[] sudut;
    private int filter = Mesin.MURNI, ukuran = Dokumen.SEDANG, tujuanKtp = 0, urutanHitung;
    private boolean dicoret;
    private float letakBanding = 0.42f;
    private String tulisanLain = "", sandi;
    private KameraView kamera;
    private boolean lampu, otomatis = true, aktif;
    private long ukuranAwal;

    /** Satu baris di layar Gabung: hasil scan, atau file dari HP. */
    private static class Bahan { Dokumen dok; Uri uri; String nama; }
    private final ArrayList<Bahan> bahan = new ArrayList<Bahan>();

    // ================================================================ siklus hidup

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        File[] sisa = Penyedia.folder(this).listFiles();
        if (sisa != null) for (File f : sisa) if (System.currentTimeMillis() - f.lastModified() > 24 * 3600 * 1000L) f.delete();
        beranda(); // dulu, karena beranda() mengosongkan status
        if (b != null) {
            fotoKamera = b.getString("foto");
            folderDokumen = b.getString("dok");
            ktpDepan = b.getString("depan");
            fileSimpan = b.getString("simpan");
            modeKtp = b.getBoolean("ktp");
        }
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("foto", fotoKamera);
        b.putString("dok", folderDokumen);
        b.putString("depan", ktpDepan);
        b.putString("simpan", fileSimpan);
        b.putBoolean("ktp", modeKtp);
    }

    @Override protected void onResume() {
        super.onResume();
        aktif = true;
        if (layar == KAMERA && kamera != null) kamera.mulai();
    }

    @Override protected void onPause() {
        aktif = false;
        if (kamera != null) kamera.berhenti();
        super.onPause();
    }

    @Override void tampil(View v, int warnaStatus, boolean ikonGelap) {
        if (layar != KAMERA && kamera != null) { kamera.berhenti(); kamera = null; }
        super.tampil(v, warnaStatus, ikonGelap);
    }

    @Override public void onBackPressed() {
        if (sibuk) return;
        switch (layar) {
            case BERANDA: super.onBackPressed(); break;
            case CORET: layarFilter(); break;
            case ATUR: detail(dokumen()); break;
            case FILTER: case KTP:
                tanya(getString(R.string.buang), R.string.buang_ya, new Runnable() { public void run() { keluar(); } });
                break;
            case KAMERA: keluar(); break;
            case POTONG: if (lurus != null && !modeKtp) layarFilter(); else keluar(); break;
            default: beranda();
        }
    }

    private void keluar() {
        antrean.clear();
        buangGambar();
        if (layar != DETAIL && folderDokumen != null && !dokumen().halaman().isEmpty()) detail(dokumen());
        else beranda();
    }

    @Override void saatGagal() {
        if (layar == BERANDA) beranda();
        else if (layar == KAMERA) layarKamera();
        else if (layar == FILTER && tersaring == null) keluar();
    }

    private Dokumen dokumen() { return new Dokumen(new File(folderDokumen)); }

    private void buangGambar() { foto = null; lurus = null; tersaring = null; ktpBelakang = null; dicoret = false; }

    private void buangFoto() { foto = null; lurus = null; tersaring = null; dicoret = false; }

    private void mulaiBaru() {
        ukuranAwal = 0;
        bahan.clear();
        folderDokumen = null;
        ktpDepan = null;
        modeKtp = false;
        antrean.clear();
        buangGambar();
    }

    // ================================================================ beranda

    private void beranda() {
        layar = BERANDA;
        mulaiBaru();
        LinearLayout v = tumpuk(PUTIH);
        FrameLayout atas = new FrameLayout(this);

        LinearLayout kop = tumpuk(0);
        kop.setBackground(lembar(BIRU, 32, false));
        kop.setPadding(dp(20), dp(16), dp(20), dp(88));
        LinearLayout b = baris();
        b.addView(teks(R.string.nama, 17, PUTIH, HITAM), bagi(-2, 0, 8));
        b.addView(bulat(R.drawable.ic_cari, R.string.cari, BIRU_MUDA, PUTIH, 22, new Runnable() { public void run() { semua(true); } }), ukur(44, 44, 0, 0, 8, 0));
        b.addView(bulat(R.drawable.ic_atur, R.string.pengaturan, BIRU_MUDA, PUTIH, 22, new Runnable() { public void run() { pengaturan(); } }), ukur(44, 44, 0, 0, 0, 0));
        kop.addView(b);
        TextView judul = teks(R.string.mau, 30, PUTIH, HITAM);
        judul.setLetterSpacing(-0.02f);
        judul.setLineSpacing(0, 0.95f);
        kop.addView(judul, ukur(-1, -2, 0, 12, 0, 0));
        atas.addView(kop, new FrameLayout.LayoutParams(-1, -2));

        // Kartu KTP menumpuk di tepi bawah kop
        FrameLayout ktp = new FrameLayout(this);
        ImageView gambar = new ImageView(this);
        gambar.setImageResource(R.drawable.kartu);
        ktp.addView(gambar, letak(176, 134, Gravity.END | Gravity.BOTTOM, 0, 0, 0, 0));
        LinearLayout tk = tumpuk(0);
        tk.addView(teks(R.string.scan_ktp, 21, TINTA, HITAM));
        tk.addView(teks(R.string.ktp_ket, 14, TINTA, BIASA), ukur(-1, -2, 0, 6, 0, 0));
        ktp.addView(tk, letak(158, -2, Gravity.START | Gravity.TOP, 20, 20, 0, 0));
        tekan(ktp, KUNING, 26, new Runnable() { public void run() { mulaiKtp(); } });
        ktp.setClipToOutline(true);
        ktp.setElevation(dp(8));
        LinearLayout susun = tumpuk(0);
        susun.addView(atas);
        LinearLayout.LayoutParams pk = ukur(-1, 134, 20, -68, 20, 0);
        susun.addView(ktp, pk);

        LinearLayout pintas = baris();
        pintas.setGravity(Gravity.TOP);
        pintas.addView(aksi(R.drawable.ic_galeri, getString(R.string.galeri), new Runnable() { public void run() { galeri(); } }), bagi(-2, 0, 0));
        pintas.addView(aksi(R.drawable.ic_gabung, getString(R.string.gabung), new Runnable() { public void run() { mulaiBaru(); gabung(); } }), bagi(-2, 0, 0));
        pintas.addView(aksi(R.drawable.ic_kompres, getString(R.string.kompres), new Runnable() { public void run() { kompres(); } }), bagi(-2, 0, 0));
        susun.addView(pintas, ukur(-1, -2, 20, 18, 20, 0));

        LinearLayout j = baris();
        j.addView(teks(R.string.terakhir, 18, TINTA, HITAM), bagi(-2, 0, 8));
        TextView lihat = teks(R.string.semua, 14, BIRU, TEBAL);
        lihat.setGravity(Gravity.CENTER_VERTICAL);
        lihat.setPadding(dp(8), 0, dp(8), 0);
        j.addView(tekan(lihat, 0, 12, new Runnable() { public void run() { semua(false); } }), ukur(-2, 44, 0, 0, 0, 0));
        susun.addView(j, ukur(-1, -2, 20, 14, 12, 0));

        List<Dokumen> d = Dokumen.semua(this);
        if (d.isEmpty()) {
            TextView k = tengah(teks(R.string.kosong, 15, REDUP, BIASA));
            k.setBackground(bidang(MUDA, 20));
            k.setPadding(dp(24), dp(32), dp(24), dp(32));
            susun.addView(k, ukur(-1, -2, 20, 4, 20, 24));
        } else {
            HorizontalScrollView g = new HorizontalScrollView(this);
            g.setHorizontalScrollBarEnabled(false);
            LinearLayout deret = baris();
            deret.setGravity(Gravity.TOP);
            deret.setPadding(dp(14), 0, dp(14), dp(24));
            for (int i = 0; i < Math.min(8, d.size()); i++) deret.addView(ubin(d.get(i)), ukur(138, -2, 6, 0, 6, 0));
            g.addView(deret);
            susun.addView(g);
        }
        ScrollView gulung = new ScrollView(this);
        gulung.setVerticalScrollBarEnabled(false);
        gulung.addView(susun);
        v.addView(gulung, sisa());
        tampil(denganNavigasi(v, true), BIRU, false);
    }

    private View ubin(final Dokumen d) {
        List<File> h = d.halaman();
        LinearLayout u = tumpuk(0);
        FrameLayout w = new FrameLayout(this);
        w.setBackground(bidang(MUDA, 20));
        ImageView g = new ImageView(this);
        g.setBackgroundColor(PUTIH);
        g.setAdjustViewBounds(true);
        g.setMaxHeight(dp(138));
        g.setElevation(dp(5));
        muat(g, h.get(0), 420);
        w.addView(g, letak(-2, 138, Gravity.CENTER, 12, 0, 12, 0));
        u.addView(w, ukur(-1, 168, 0, 0, 0, 0));
        TextView n = teks(d.nama(), 15, TINTA, TEBAL);
        n.setMaxLines(1);
        n.setEllipsize(TextUtils.TruncateAt.END);
        u.addView(n, ukur(-1, -2, 2, 10, 2, 0));
        u.addView(teks(jumlah(h.size()), 13, REDUP, BIASA), ukur(-1, -2, 2, 1, 2, 4));
        return tekan(u, 0, 20, new Runnable() { public void run() { sandi = null; ukuranAwal = 0; ukuran = Dokumen.SEDANG; detail(d); } });
    }

    private View denganNavigasi(View isi, boolean diBeranda) {
        FrameLayout f = new FrameLayout(this);
        f.addView(isi, letak(-1, -1, Gravity.TOP, 0, 0, 0, 76));
        LinearLayout n = baris();
        n.setBackgroundColor(PUTIH);
        n.setElevation(dp(12));
        n.addView(navigasi(R.drawable.ic_home, R.string.beranda, diBeranda, new Runnable() { public void run() { beranda(); } }), bagi(-1, 20, 0));
        n.addView(new View(this), ukur(96, 1, 0, 0, 0, 0));
        n.addView(navigasi(R.drawable.ic_folder, R.string.dokumen, !diBeranda, new Runnable() { public void run() { semua(false); } }), bagi(-1, 0, 20));
        f.addView(n, letak(-1, 76, Gravity.BOTTOM, 0, 0, 0, 0));
        ImageView s = ikon(R.drawable.ic_scan, KUNING);
        s.setPadding(dp(21), dp(21), dp(21), dp(21));
        s.setContentDescription(getString(R.string.scan));
        tekan(s, BIRU, 28, new Runnable() { public void run() { mulaiBaru(); kamera(); } });
        s.setElevation(dp(16));
        f.addView(s, letak(76, 76, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 34));
        return f;
    }

    private View navigasi(int id, int s, boolean aktif, Runnable r) {
        LinearLayout l = tumpuk(0);
        l.setGravity(Gravity.CENTER);
        l.addView(ikon(id, aktif ? BIRU : REDUP), ukur(24, 24, 0, 0, 0, 0));
        l.addView(tengah(teks(s, 13, aktif ? BIRU : REDUP, aktif ? TEBAL : BIASA)), ukur(-1, -2, 0, 3, 0, 0));
        l.setSelected(aktif);
        return tekan(l, 0, 16, r);
    }

    // ================================================================ semua dokumen

    private void semua(boolean fokusCari) {
        layar = SEMUA;
        mulaiBaru();
        LinearLayout v = tumpuk(PUTIH);
        LinearLayout kop = tumpuk(0);
        kop.setBackground(lembar(BIRU, 32, false));
        kop.setPadding(dp(20), dp(20), dp(20), dp(24));
        kop.addView(teks(R.string.dokumen, 28, PUTIH, HITAM));
        final EditText e = new EditText(this);
        e.setHint(R.string.cari);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTypeface(huruf(BIASA));
        e.setTextColor(TINTA);
        e.setHintTextColor(REDUP);
        e.setBackground(bidang(PUTIH, 16));
        e.setPadding(dp(16), 0, dp(16), 0);
        kop.addView(e, ukur(-1, 50, 0, 16, 0, 0));
        v.addView(kop);
        final LinearLayout isi = tumpuk(0);
        isi.setPadding(dp(14), dp(18), dp(14), dp(48));
        ScrollView g = new ScrollView(this);
        g.addView(isi);
        v.addView(g, sisa());
        isiSemua(isi, "");
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { isiSemua(isi, s.toString().trim().toLowerCase(lokal())); }
        });
        tampil(denganNavigasi(v, false), BIRU, false);
        if (fokusCari) e.post(new Runnable() { public void run() {
            e.requestFocus();
            android.view.inputmethod.InputMethodManager m = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (m != null) m.showSoftInput(e, 0);
        } });
    }

    private void isiSemua(LinearLayout isi, String kata) {
        isi.removeAllViews();
        LinearLayout baris = null;
        int n = 0;
        for (Dokumen d : Dokumen.semua(this)) {
            if (!d.nama().toLowerCase(lokal()).contains(kata)) continue;
            if (n % 2 == 0) { baris = baris(); baris.setGravity(Gravity.TOP); isi.addView(baris, ukur(-1, -2, 0, 0, 0, 16)); }
            baris.addView(ubin(d), bagi(-2, 6, 6));
            n++;
        }
        if (n % 2 == 1) baris.addView(new View(this), bagi(1, 6, 6));
        if (n == 0) isi.addView(tengah(teks(kata.isEmpty() ? R.string.kosong : R.string.tak_ada, 15, REDUP, BIASA)), ukur(-1, -2, 16, 32, 16, 0));
    }

    static final String PEMBUAT = "Aeriss99 (Lingga Ardyansyah)", INSTAGRAM = "lingga_ardyansyh",
            REPO = "https://github.com/Aeriss99/document-scanner";

    private void bukaTautan(String url) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        i.addCategory(Intent.CATEGORY_BROWSABLE);
        buka(i, 0, R.string.g_tautan);
    }

    private void pengaturan() {
        LinearLayout l = tumpuk(0);
        l.setPadding(dp(24), dp(12), dp(24), 0);
        l.addView(teks(R.string.bahasa, 14, REDUP, TEBAL), ukur(-1, -2, 0, 0, 0, 8));
        final AlertDialog[] kotak = new AlertDialog[1];
        String kini = bahasa(this);
        final String[] kode = {"", "in", "en"};
        String[] nama = {getString(R.string.ikut_hp), "Bahasa Indonesia", "English"};
        for (int i = 0; i < 3; i++) {
            final String k = kode[i];
            l.addView(pilihan(nama[i], k.equals(kini), BIRU, PUTIH, MUDA, new Runnable() { public void run() {
                getSharedPreferences("atur", MODE_PRIVATE).edit().putString("bahasa", k).apply();
                kotak[0].dismiss();
                recreate();
            } }), ukur(-1, 48, 0, 0, 0, 8));
        }
        l.addView(teks(R.string.privasi, 14, TINTA, BIASA), ukur(-1, -2, 0, 10, 0, 0));
        // Pembuat dan tautan. Aplikasi tetap tanpa izin internet: tautan dibuka di browser HP.
        l.addView(teks(R.string.dibuat_oleh, 14, REDUP, TEBAL), ukur(-1, -2, 0, 18, 0, 4));
        l.addView(teks(PEMBUAT, 16, TINTA, HITAM), ukur(-1, -2, 0, 0, 0, 2));
        l.addView(teks(R.string.dukung_ket, 13, REDUP, BIASA), ukur(-1, -2, 0, 0, 0, 10));
        l.addView(pil(getString(R.string.beri_bintang), KUNING, TINTA, new Runnable() { public void run() { bukaTautan(REPO); } }), ukur(-1, 46, 0, 0, 0, 8));
        l.addView(pil(getString(R.string.instagram, INSTAGRAM), MUDA, BIRU, new Runnable() { public void run() { bukaTautan("https://instagram.com/" + INSTAGRAM); } }), ukur(-1, 46, 0, 0, 0, 0));
        String versi = "";
        try { versi = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { /* tidak penting */ }
        l.addView(teks(getString(R.string.versi, versi), 13, REDUP, BIASA), ukur(-1, -2, 0, 10, 0, 0));
        l.setPadding(dp(24), dp(12), dp(24), dp(8));
        ScrollView gulir = new ScrollView(this);
        gulir.addView(l);
        kotak[0] = new AlertDialog.Builder(this).setTitle(R.string.pengaturan).setView(gulir).setPositiveButton(R.string.tutup, null).show();
    }

    // ================================================================ gabung dan kompres

    private String[] daftarNama(List<Dokumen> d) {
        String[] n = new String[d.size()];
        for (int i = 0; i < n.length; i++) n[i] = d.get(i).nama();
        return n;
    }

    private void pilihHasilScan(final Hasil h) {
        final List<Dokumen> d = Dokumen.semua(this);
        if (d.isEmpty()) { pesan(R.string.kosong); return; }
        new AlertDialog.Builder(this).setTitle(R.string.pilih_dok).setNegativeButton(R.string.batal, null)
                .setItems(daftarNama(d), new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int i) { h.siap(d.get(i)); } }).show();
    }

    private void pilihFile(boolean banyak, int kode) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, banyak);
        buka(i, kode, R.string.g_file);
    }

    private void kompres() {
        mulaiBaru();
        new AlertDialog.Builder(this).setTitle(R.string.kompres_ket).setNegativeButton(R.string.batal, null)
                .setItems(new String[]{getString(R.string.file_hp), getString(R.string.dok_app)}, new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int i) {
                    if (i == 0) { pilihFile(false, MINTA_KOMPRES); return; }
                    pilihHasilScan(new Hasil() { public void siap(Object o) { ukuran = Dokumen.KECIL; sandi = null; detail((Dokumen) o); } });
                } }).show();
    }

    private void kompresFile(final Uri u) {
        final Bahan b = bahanDari(u);
        kerja(R.string.p_impor, new Kerja() { public Object kerjakan() throws Exception {
            Dokumen d = Dokumen.baru(Utama.this, b.nama);
            try { return new Object[]{d, Impor.masukkan(Utama.this, u, d)}; }
            catch (Exception e) { d.hapus(); throw e; }
        } }, new Hasil() { public void siap(Object o) {
            ukuran = Dokumen.KECIL;
            sandi = null;
            ukuranAwal = (Long) ((Object[]) o)[1];
            detail((Dokumen) ((Object[]) o)[0]);
        } });
    }

    private Bahan bahanDari(Uri u) {
        Bahan b = new Bahan();
        b.uri = u;
        b.nama = Impor.nama(this, u);
        return b;
    }

    private void gabung() {
        layar = GABUNG;
        LinearLayout v = tumpuk(PUTIH);
        v.addView(kepala(getString(R.string.gabung), null, null));
        v.addView(teks(R.string.gabung_ket, 15, REDUP, BIASA), ukur(-1, -2, 20, 0, 20, 14));
        LinearLayout t = baris();
        t.addView(aksi(R.drawable.ic_folder, getString(R.string.file_hp), new Runnable() { public void run() { pilihFile(true, MINTA_GABUNG); } }), bagi(-2, 0, 0));
        t.addView(aksi(R.drawable.ic_scan, getString(R.string.dok_app), new Runnable() { public void run() {
            pilihHasilScan(new Hasil() { public void siap(Object o) {
                Bahan b = new Bahan();
                b.dok = (Dokumen) o;
                b.nama = b.dok.nama();
                bahan.add(b);
                gabung();
            } });
        } }), bagi(-2, 0, 0));
        v.addView(t, ukur(-1, -2, 20, 0, 20, 14));
        LinearLayout isi = tumpuk(0);
        isi.setPadding(dp(20), 0, dp(20), dp(16));
        for (int i = 0; i < bahan.size(); i++) {
            final int n = i;
            LinearLayout b = baris();
            b.setBackground(bidang(MUDA, 18));
            b.setPadding(dp(16), dp(8), dp(6), dp(8));
            TextView nm = teks((i + 1) + ".  " + bahan.get(i).nama, 15, TINTA, TEBAL);
            nm.setMaxLines(2);
            nm.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            b.addView(nm, bagi(-2, 0, 4));
            if (i > 0) b.addView(bulat(R.drawable.ic_naik, R.string.naik, 0, BIRU, 22, new Runnable() { public void run() { bahan.add(n - 1, bahan.remove(n)); gabung(); } }), ukur(44, 44, 0, 0, 0, 0));
            b.addView(bulat(R.drawable.ic_tutup, R.string.hapus, 0, REDUP, 22, new Runnable() { public void run() { bahan.remove(n); gabung(); } }), ukur(44, 44, 0, 0, 0, 0));
            isi.addView(b, ukur(-1, -2, 0, 0, 0, 8));
        }
        ScrollView g = new ScrollView(this);
        g.addView(isi);
        v.addView(g, sisa());
        if (bahan.size() > 1) v.addView(utama(getString(R.string.gabung_n, bahan.size()), R.drawable.ic_gabung, new Runnable() { public void run() { jalankanGabung(); } }), ukur(-1, 60, 20, 8, 20, 20));
        tampil(v, PUTIH, true);
    }

    private void jalankanGabung() {
        final ArrayList<Bahan> b = new ArrayList<Bahan>(bahan);
        kerja(R.string.p_impor, new Kerja() { public Object kerjakan() throws Exception {
            Dokumen d = Dokumen.baru(Utama.this, namaBaru(R.string.nama_gabung));
            try { for (Bahan x : b) if (x.dok != null) d.salinDari(x.dok); else Impor.masukkan(Utama.this, x.uri, d); }
            catch (Exception e) { d.hapus(); throw e; }
            return d;
        } }, new Hasil() { public void siap(Object o) { mulaiBaru(); sandi = null; ukuran = Dokumen.SEDANG; detail((Dokumen) o); } });
    }

    private String namaBaru(int pola) { return getString(pola, tanggal(System.currentTimeMillis(), "d MMM yyyy HH.mm")); }

    // ================================================================ ambil gambar

    private void mulaiKtp() {
        mulaiBaru();
        modeKtp = true;
        kamera();
    }

    private void kamera() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) layarKamera();
        else requestPermissions(new String[]{android.Manifest.permission.CAMERA}, MINTA_IZIN);
    }

    @Override public void onRequestPermissionsResult(int kode, String[] izin, int[] hasil) {
        if (kode != MINTA_IZIN) return;
        if (hasil.length > 0 && hasil[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) { layarKamera(); return; }
        new AlertDialog.Builder(this).setMessage(R.string.izin_kamera).setNegativeButton(R.string.batal, null)
                .setPositiveButton(R.string.buka_atur, klik(new Runnable() { public void run() {
                    buka(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)), 0, R.string.g_umum);
                } })).show();
    }

    private void layarKamera() {
        layar = KAMERA;
        buangFoto();
        if (kamera != null) kamera.berhenti();
        FrameLayout v = new FrameLayout(this);
        v.setBackgroundColor(TINTA);
        LinearLayout l = tumpuk(0);

        FrameLayout bidik = new FrameLayout(this);
        final TextView pil = tengah(teks(getString(R.string.k_cari, getString(modeKtp ? R.string.benda_ktp : R.string.benda_dok)), 14, TINTA, TEBAL));
        final View tombolLampu = bulat(R.drawable.ic_kilat, R.string.lampu, lampu ? KUNING : 0xb811163a, lampu ? TINTA : PUTIH, 22, null);
        tombolLampu.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
            lampu = !lampu;
            ((ImageView) x).setColorFilter(lampu ? TINTA : PUTIH);
            x.setBackground(bidang(lampu ? KUNING : 0xb811163a, 22));
            if (kamera != null) kamera.lampu(lampu);
        } });
        kamera = new KameraView(this, modeKtp ? ktpDepan != null : folderDokumen != null, new KameraView.Pendengar() {
            public void keadaan(int k) {
                if (k == GANTI) { pil.setText(modeKtp ? R.string.k_balik : R.string.k_ganti); return; }
                String benda = getString(modeKtp ? R.string.benda_ktp : R.string.benda_dok);
                switch (k) {
                    case CARI: pil.setText(getString(R.string.k_cari, benda)); break;
                    case DEKAT: pil.setText(getString(R.string.k_dekat, benda)); break;
                    case MUNDUR: pil.setText(getString(R.string.k_mundur, benda)); break;
                    case GELAP: pil.setText(R.string.k_gelap); break;
                    case GERAK: pil.setText(R.string.k_gerak); break;
                    case FOKUS: pil.setText(getString(R.string.k_fokus, benda)); break;
                    case BURAM: pil.setText(R.string.k_buram); break;
                    case TAHAN: pil.setText(otomatis ? getString(modeKtp ? R.string.k_tahan_ktp : R.string.k_tahan) : getString(R.string.k_siap)); break;
                    default: pil.setText(R.string.k_ambil);
                }
            }
            public void siap(boolean ada) {
                tombolLampu.setVisibility(ada ? View.VISIBLE : View.INVISIBLE);
                if (ada && lampu) kamera.lampu(true);
            }
            public void foto(byte[] jpeg, float[] sudut) { if (!sibuk) terimaFoto(jpeg, sudut); }
            public void gagal() { kamera = null; kameraBawaan(); }
        });
        kamera.otomatis(otomatis);
        bidik.addView(kamera, new FrameLayout.LayoutParams(-1, -2));
        pil.setBackground(bidang(KUNING, 18));
        pil.setPadding(dp(16), dp(9), dp(16), dp(9));
        bidik.addView(bulat(R.drawable.ic_tutup, R.string.tutup, 0xb811163a, PUTIH, 22, new Runnable() { public void run() { onBackPressed(); } }), letak(44, 44, Gravity.START | Gravity.TOP, 16, 14, 0, 0));
        bidik.addView(pil, letak(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, 17, 0, 0));
        bidik.addView(tombolLampu, letak(44, 44, Gravity.END | Gravity.TOP, 0, 14, 16, 0));
        l.addView(bidik, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout bawah = tumpuk(0);
        bawah.setGravity(Gravity.CENTER);
        LinearLayout tab = baris();
        tab.setGravity(Gravity.CENTER);
        if (modeKtp) {
            tab.addView(pil(getString(ktpDepan == null ? R.string.ktp_depan : R.string.ktp_belakang), 0xff2a326b, PUTIH, new Runnable() { public void run() {} }), ukur(-2, 44, 4, 0, 4, 0));
            if (ktpDepan != null) tab.addView(pil(getString(R.string.satu_sisi), KUNING, TINTA, new Runnable() { public void run() { ktpBelakang = null; tujuanKtp = 0; layarKtp(); } }), ukur(-2, 44, 4, 0, 4, 0));
        } else if (folderDokumen == null) {
            tab.addView(pil("KTP / ID", 0, 0xffc5cbef, new Runnable() { public void run() { mulaiKtp(); } }), ukur(-2, 44, 4, 0, 4, 0));
            tab.addView(pil(getString(R.string.dokumen), 0xff2a326b, PUTIH, new Runnable() { public void run() {} }), ukur(-2, 44, 4, 0, 4, 0));
        }
        final TextView au = (TextView) pil(getString(otomatis ? R.string.auto : R.string.manual), 0, otomatis ? KUNING : 0xffc5cbef, null);
        au.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
            otomatis = !otomatis;
            au.setText(otomatis ? R.string.auto : R.string.manual);
            au.setTextColor(otomatis ? KUNING : 0xffc5cbef);
            if (kamera != null) kamera.otomatis(otomatis);
        } });
        tab.addView(au, ukur(-2, 44, 4, 0, 4, 0));
        bawah.addView(tab);
        LinearLayout b = baris();
        FrameLayout ki = new FrameLayout(this), te = new FrameLayout(this), ka = new FrameLayout(this);
        if (!modeKtp && folderDokumen == null) ki.addView(bulat(R.drawable.ic_galeri, R.string.galeri, 0xff2a326b, PUTIH, 18, new Runnable() { public void run() { galeri(); } }), letak(54, 54, Gravity.CENTER, 0, 0, 0, 0));
        View cincin = new View(this);
        cincin.setBackground(bidang(PUTIH, 44));
        te.addView(cincin, letak(88, 88, Gravity.CENTER, 0, 0, 0, 0));
        View celah = new View(this);
        celah.setBackground(bidang(TINTA, 40));
        te.addView(celah, letak(80, 80, Gravity.CENTER, 0, 0, 0, 0));
        View rana = new View(this);
        rana.setContentDescription(getString(R.string.ambil));
        te.addView(tekan(rana, KUNING, 35, new Runnable() { public void run() { if (kamera != null) kamera.potret(); } }), letak(70, 70, Gravity.CENTER, 0, 0, 0, 0));
        if (folderDokumen != null && !modeKtp) {
            List<File> h = dokumen().halaman();
            if (!h.isEmpty()) {
                ImageView g = new ImageView(this);
                g.setBackgroundColor(PUTIH);
                g.setScaleType(ImageView.ScaleType.CENTER_CROP);
                g.setContentDescription(jumlah(h.size()));
                muat(g, h.get(h.size() - 1), 240);
                g.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { if (!sibuk) keluar(); } });
                ka.addView(g, letak(48, 64, Gravity.CENTER, 0, 0, 0, 0));
                TextView n = tengah(teks(String.valueOf(h.size()), 14, PUTIH, HITAM));
                n.setBackground(bidang(BIRU, 13));
                n.setMinWidth(dp(26));
                ka.addView(n, letak(-2, 26, Gravity.CENTER, 26, 0, 0, 34 + 26));
            }
        }
        b.addView(ki, bagi(92, 0, 0));
        b.addView(te, bagi(92, 0, 0));
        b.addView(ka, bagi(92, 0, 0));
        bawah.addView(b, ukur(-1, -2, 16, 10, 16, 0));
        l.addView(bawah, sisa());
        v.addView(l, new FrameLayout.LayoutParams(-1, -1));
        tampil(v, TINTA, false);
        if (aktif) kamera.mulai();
    }

    private void terimaFoto(final byte[] jpeg, final float[] s) {
        final File f = new File(Penyedia.folder(this), "kamera_" + System.currentTimeMillis() + ".jpg");
        if (kamera != null) kamera.berhenti();
        kerja(R.string.p_bersih, new Kerja() { public Object kerjakan() throws Exception {
            FileOutputStream o = new FileOutputStream(f);
            try { o.write(jpeg); } finally { o.close(); }
            return null;
        } }, new Hasil() { public void siap(Object o) { bacaFoto(f, s); } });
    }

    /** Cadangan kalau kamera sendiri tidak bisa dibuka di HP ini. */
    private void kameraBawaan() {
        File f = new File(Penyedia.folder(this), "kamera_" + System.currentTimeMillis() + ".jpg");
        fotoKamera = f.getPath();
        Uri u = Penyedia.uri(f);
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        i.putExtra(MediaStore.EXTRA_OUTPUT, u);
        i.setClipData(ClipData.newRawUri("", u));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        buka(i, MINTA_KAMERA, R.string.g_kamera);
    }

    private void galeri() {
        mulaiBaru();
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        buka(i, MINTA_GALERI, R.string.g_galeri);
    }

    private void buka(Intent i, int kode, int gagal) {
        try { if (kode == 0) startActivity(i); else startActivityForResult(i, kode); }
        catch (ActivityNotFoundException e) { pesan(gagal); }
    }

    @Override protected void onActivityResult(int kode, int hasil, Intent data) {
        super.onActivityResult(kode, hasil, data);
        if (kode == MINTA_KAMERA) {
            File f = fotoKamera == null ? null : new File(fotoKamera);
            if (hasil != RESULT_OK || f == null || f.length() == 0) {
                if (f != null) f.delete();
                keluar();
                return;
            }
            bacaFoto(f, null);
        } else if (kode == MINTA_GABUNG && hasil == RESULT_OK && data != null) {
            ClipData c = data.getClipData();
            if (c != null) for (int i = 0; i < c.getItemCount(); i++) bahan.add(bahanDari(c.getItemAt(i).getUri()));
            else if (data.getData() != null) bahan.add(bahanDari(data.getData()));
            gabung();
        } else if (kode == MINTA_KOMPRES && hasil == RESULT_OK && data != null && data.getData() != null) {
            kompresFile(data.getData());
        } else if (kode == MINTA_GALERI && hasil == RESULT_OK && data != null) {
            antrean.clear();
            ClipData c = data.getClipData();
            if (c != null) for (int i = 0; i < c.getItemCount(); i++) antrean.add(c.getItemAt(i).getUri());
            else if (data.getData() != null) antrean.add(data.getData());
            dariAntrean();
        } else if (kode == MINTA_SIMPAN && hasil == RESULT_OK && data != null && data.getData() != null && fileSimpan != null) {
            final Uri tujuan = data.getData();
            final File asal = new File(fileSimpan);
            kerja(R.string.p_simpan, new Kerja() { public Object kerjakan() throws Exception {
                OutputStream o = getContentResolver().openOutputStream(tujuan);
                if (o == null) throw new IOException(getString(R.string.g_umum));
                Dokumen.salin(new FileInputStream(asal), o);
                return null;
            } }, new Hasil() { public void siap(Object o) { pesan(R.string.tersimpan); } });
        }
    }

    private void dariAntrean() {
        if (antrean.isEmpty()) return;
        final Uri u = antrean.remove(0);
        kerja(R.string.p_buka, new Kerja() { public Object kerjakan() throws Exception {
            File f = new File(Penyedia.folder(Utama.this), "galeri_" + System.currentTimeMillis() + ".jpg");
            InputStream i = getContentResolver().openInputStream(u);
            if (i == null) throw new IOException(getString(R.string.g_foto));
            Dokumen.salin(i, new FileOutputStream(f));
            return f;
        } }, new Hasil() { public void siap(Object o) { bacaFoto((File) o, null); } });
    }

    /** Membaca foto lalu langsung memotong. Layar sudut hanya muncul kalau tepinya tidak ketemu. */
    private void bacaFoto(final File f, final float[] perkiraan) {
        buangFoto();
        kerja(R.string.p_bersih, new Kerja() { public Object kerjakan() throws Exception {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0) throw new IOException(getString(R.string.g_foto));
            int sisi = Math.max(o.outWidth, o.outHeight), s = 1;
            while (sisi / (s * 2) >= 2400) s *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = s;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b == null) throw new IOException(getString(R.string.g_foto));
            int arah = 1;
            try { arah = new ExifInterface(f.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1); } catch (IOException e) { /* bukan JPEG */ }
            float putar = arah == 6 ? 90 : arah == 3 ? 180 : arah == 8 ? 270 : 0;
            float k = Math.min(1f, 3200f / Math.max(b.getWidth(), b.getHeight()));
            if (putar != 0 || k < 1) {
                Matrix m = new Matrix();
                m.postScale(k, k);
                m.postRotate(putar);
                Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                if (r != b) b.recycle();
                b = r;
            }
            f.delete();
            int w = b.getWidth(), h = b.getHeight();
            int[] px = new int[w * h];
            b.getPixels(px, 0, w, 0, 0, w, h);
            float[] q = Mesin.cariKertas(px, w, h);
            if (q != null && q[8] < 0.40f) q = null;
            if (perkiraan != null) {
                // Dari kamera aplikasi: kotak yang terlihat di layar saat memotret yang dipakai, dirapatkan ke tepi
                // di foto besar. Hasil cari ulang hanya dipakai kalau hampir sama dengan kotak itu.
                float[] p = new float[8];
                for (int n = 0; n < 8; n++) p[n] = perkiraan[n] * (n % 2 == 0 ? w : h);
                float beda = 0, diag = (float) Math.hypot(w, h);
                if (q != null) for (int n = 0; n < 4; n++) beda = Math.max(beda, (float) Math.hypot(q[n * 2] - p[n * 2], q[n * 2 + 1] - p[n * 2 + 1]) / diag);
                if (q == null || beda > 0.04f) q = Mesin.rapikan(px, w, h, p);
            }
            return new Object[]{b, q == null ? Mesin.cariSudut(px, w, h) : java.util.Arrays.copyOf(q, 8), q != null};
        } }, new Hasil() { public void siap(Object o) { foto = (Bitmap) ((Object[]) o)[0]; sudut = (float[]) ((Object[]) o)[1];
            if ((Boolean) ((Object[]) o)[2]) luruskan(); else { pesan(R.string.tak_ketemu); potong(); }
        } });
    }

    // ================================================================ potong

    private void potong() {
        layar = POTONG;
        LinearLayout v = tumpuk(TINTA);
        LinearLayout k = baris();
        k.setPadding(dp(16), dp(14), dp(16), dp(4));
        k.addView(bulat(R.drawable.ic_kembali, R.string.kembali, 0xff2a326b, PUTIH, 22, new Runnable() { public void run() { onBackPressed(); } }), ukur(44, 44, 0, 0, 0, 0));
        FrameLayout t = new FrameLayout(this);
        TextView j = tengah(teks(modeKtp ? (ktpDepan == null ? R.string.ktp_depan : R.string.ktp_belakang) : R.string.pas_sudut, 14, TINTA, TEBAL));
        j.setBackground(bidang(KUNING, 18));
        j.setPadding(dp(16), dp(8), dp(16), dp(8));
        t.addView(j, letak(-2, -2, Gravity.CENTER, 0, 0, 0, 0));
        k.addView(t, bagi(-2, 0, 44));
        v.addView(k);
        v.addView(new SudutView(this, foto, sudut), sisa());
        v.addView(tengah(teks(R.string.geser_sudut, 14, 0xffc5cbef, BIASA)), ukur(-1, -2, 20, 8, 20, 0));
        LinearLayout b = baris();
        b.addView(tekan(tengah(teks(R.string.ulang, 16, PUTIH, TEBAL)), 0xff2a326b, 20, new Runnable() { public void run() { kamera(); } }), bagi(60, 0, 5));
        b.addView(tekan(tengah(teks(R.string.lanjut, 16, TINTA, TEBAL)), KUNING, 20, new Runnable() { public void run() { luruskan(); } }), bagi(60, 5, 0));
        v.addView(b, ukur(-1, -2, 20, 14, 20, 20));
        tampil(v, TINTA, false);
    }

    private void luruskan() {
        final float[] q = sudut.clone();
        kerja(R.string.p_bersih, new Kerja() { public Object kerjakan() throws Exception {
            int w = foto.getWidth(), h = foto.getHeight();
            int[] u;
            if (modeKtp) {
                int[] a = Mesin.ukuranHasil(q, 1348); // 400 dpi
                u = a[0] >= a[1] ? new int[]{1348, 850} : new int[]{850, 1348};
            } else u = Mesin.ukuranHasil(q, 2339);
            int[] px = new int[w * h];
            foto.getPixels(px, 0, w, 0, 0, w, h);
            px = Mesin.luruskan(px, w, h, q, u[0], u[1]);
            if (modeKtp) {
                if (u[1] > u[0]) { px = Mesin.putar90(px, u[0], u[1]); u = new int[]{u[1], u[0]}; }
                px = Mesin.halus(px, u[0], u[1]); // warna kartu dan foto tetap, bayangan hilang
                return Bitmap.createBitmap(px, u[0], u[1], Bitmap.Config.ARGB_8888);
            }
            Bitmap a = Bitmap.createBitmap(px, u[0], u[1], Bitmap.Config.ARGB_8888);
            return new Bitmap[]{a, Bitmap.createBitmap(Mesin.saring(px, u[0], u[1], Mesin.MURNI), u[0], u[1], Bitmap.Config.ARGB_8888)};
        } }, new Hasil() { public void siap(Object o) {
            if (modeKtp) { sisiKtp((Bitmap) o); return; }
            lurus = ((Bitmap[]) o)[0];
            tersaring = ((Bitmap[]) o)[1];
            filter = Mesin.MURNI;
            dicoret = false;
            letakBanding = 0.42f;
            layarFilter();
        } });
    }

    // ================================================================ rapikan

    private void layarFilter() {
        layar = FILTER;
        LinearLayout v = tumpuk(PUTIH);
        int sisaFoto = antrean.size();
        LinearLayout k = (LinearLayout) kepala(getString(R.string.rapikan), sisaFoto > 0 ? getString(R.string.berikut, sisaFoto) : getString(R.string.simpan), new Runnable() { public void run() { simpanHalaman(false); } });
        if (sisaFoto == 0) k.addView(pil("+ " + getString(R.string.hal_lagi), MUDA, BIRU, new Runnable() { public void run() { simpanHalaman(true); } }), 2, ukur(-2, 44, 0, 0, 8, 0));
        v.addView(k);
        final BandingView g = new BandingView(this, lurus, tersaring, letakBanding, huruf(TEBAL));
        v.addView(g, sisa());
        LinearLayout f = baris();
        int[] nama = {R.string.murni, R.string.asli, R.string.abu, R.string.hp};
        int[] jenis = {Mesin.MURNI, Mesin.ASLI, Mesin.ABU, Mesin.HITAM_PUTIH};
        for (int i = 0; i < jenis.length; i++) {
            final int mode = jenis[i];
            TextView t = (TextView) pilihan(getString(nama[i]), mode == filter, BIRU, PUTIH, MUDA, new Runnable() { public void run() {
                letakBanding = g.letak;
                if (mode != filter) bilaCoretan(new Runnable() { public void run() { gantiFilter(mode); } });
            } });
            t.setPadding(dp(18), 0, dp(18), 0);
            f.addView(t, ukur(-2, 46, 4, 0, 4, 0));
        }
        HorizontalScrollView gf = new HorizontalScrollView(this);
        gf.setHorizontalScrollBarEnabled(false);
        f.setPadding(dp(12), 0, dp(12), 0);
        gf.addView(f);
        v.addView(gf, ukur(-1, -2, 0, 14, 0, 0));
        LinearLayout a = baris();
        a.addView(alat(R.drawable.ic_potong, R.string.potong, new Runnable() { public void run() {
            bilaCoretan(new Runnable() { public void run() { potong(); } });
        } }), bagi(64, 0, 0));
        a.addView(alat(R.drawable.ic_putar, R.string.putar, new Runnable() { public void run() { letakBanding = g.letak; putar(); } }), bagi(64, 0, 0));
        a.addView(alat(R.drawable.ic_noda, R.string.noda, new Runnable() { public void run() { letakBanding = g.letak; hapusNoda(); } }), bagi(64, 0, 0));
        a.addView(alat(R.drawable.ic_teken, R.string.teken, new Runnable() { public void run() { letakBanding = g.letak; buatTeken(); } }), bagi(64, 0, 0));
        v.addView(a, ukur(-1, -2, 12, 10, 12, 14));
        tampil(v, PUTIH, true);
    }

    private void bilaCoretan(Runnable r) {
        if (dicoret) tanya(getString(R.string.coret_hilang), R.string.lanjut, r); else r.run();
    }

    private View kepala(String judul, String kanan, Runnable r) {
        LinearLayout l = baris();
        l.setPadding(dp(10), dp(12), dp(16), dp(12));
        l.addView(bulat(R.drawable.ic_kembali, R.string.kembali, 0, TINTA, 22, new Runnable() { public void run() { onBackPressed(); } }), ukur(44, 44, 0, 0, 0, 0));
        l.addView(teks(judul, 17, TINTA, HITAM), bagi(-2, 6, 6));
        if (kanan != null) l.addView(pil(kanan, BIRU, PUTIH, r), ukur(-2, 44, 0, 0, 0, 0));
        return l;
    }

    private void gantiFilter(final int mode) {
        kerja(R.string.p_tunggu, new Kerja() { public Object kerjakan() {
            int w = lurus.getWidth(), h = lurus.getHeight();
            int[] px = new int[w * h];
            lurus.getPixels(px, 0, w, 0, 0, w, h);
            return Bitmap.createBitmap(Mesin.saring(px, w, h, mode), w, h, Bitmap.Config.ARGB_8888);
        } }, new Hasil() { public void siap(Object o) { filter = mode; dicoret = false; tersaring = (Bitmap) o; layarFilter(); } });
    }

    private void putar() {
        kerja(R.string.p_tunggu, new Kerja() { public Object kerjakan() {
            Matrix m = new Matrix();
            m.postRotate(90);
            return new Bitmap[]{
                    Bitmap.createBitmap(lurus, 0, 0, lurus.getWidth(), lurus.getHeight(), m, true),
                    Bitmap.createBitmap(tersaring, 0, 0, tersaring.getWidth(), tersaring.getHeight(), m, true)};
        } }, new Hasil() { public void siap(Object o) { lurus = ((Bitmap[]) o)[0]; tersaring = ((Bitmap[]) o)[1]; layarFilter(); } });
    }

    private void hapusNoda() {
        layar = CORET;
        final CoretView c = new CoretView(this, tersaring, null, 0);
        layarCoret(c, R.string.noda, R.string.noda_ket, getString(R.string.simpan), true, new Runnable() { public void run() {
            if (c.adaCoretan()) terapkan(c); else layarFilter();
        } });
    }

    private void buatTeken() {
        layar = CORET;
        final CoretView c = new CoretView(this, null, null, 0);
        c.setBackground(bidang(PUTIH, 24));
        layarCoret(c, R.string.teken, R.string.teken_buat, getString(R.string.lanjut), true, new Runnable() { public void run() {
            if (!c.adaCoretan()) { pesan(R.string.teken_dulu); return; }
            final Path t = c.gabungan();
            final CoretView p = new CoretView(Utama.this, tersaring, t, c.tebal());
            layarCoret(p, R.string.teken, R.string.teken_ket, getString(R.string.pasang), false, new Runnable() { public void run() { terapkan(p); } });
        } });
    }

    private void layarCoret(final CoretView c, int judul, int ket, String tombol, boolean bisaUrung, Runnable selesai) {
        LinearLayout v = tumpuk(PUTIH);
        v.addView(kepala(getString(judul), tombol, selesai));
        LinearLayout alas = tumpuk(0xffdfe5ff);
        if (c.getBackground() != null) { // kotak tanda tangan
            alas.setGravity(Gravity.CENTER);
            alas.addView(c, ukur(-1, 260, 20, 0, 20, 0));
        } else alas.addView(c, new LinearLayout.LayoutParams(-1, -1));
        v.addView(alas, sisa());
        LinearLayout b = baris();
        b.addView(teks(ket, 15, REDUP, BIASA), bagi(-2, 0, 12));
        if (bisaUrung) b.addView(bulat(R.drawable.ic_batal, R.string.urung, MUDA, BIRU, 18, new Runnable() { public void run() { c.urungkan(); } }), ukur(52, 52, 0, 0, 0, 0));
        b.setMinimumHeight(dp(52));
        v.addView(b, ukur(-1, -2, 20, 16, 20, 20));
        tampil(v, PUTIH, true);
    }

    private void terapkan(final CoretView c) {
        kerja(R.string.p_tunggu, new Kerja() { public Object kerjakan() { return c.hasil(); } },
                new Hasil() { public void siap(Object o) { tersaring = (Bitmap) o; dicoret = true; layarFilter(); } });
    }

    private void simpanHalaman(final boolean lagi) {
        final Bitmap b = tersaring;
        kerja(R.string.p_simpan, new Kerja() { public Object kerjakan() throws Exception {
            Dokumen d = folderDokumen == null ? Dokumen.baru(Utama.this, namaBaru(R.string.nama_scan)) : dokumen();
            d.tambah(b);
            return d;
        } }, new Hasil() { public void siap(Object o) {
            Dokumen d = (Dokumen) o;
            if (folderDokumen == null) { ukuran = Dokumen.SEDANG; sandi = null; }
            folderDokumen = d.folder.getPath();
            buangGambar();
            if (lagi) kamera(); else if (!antrean.isEmpty()) dariAntrean(); else detail(d);
        } });
    }

    // ================================================================ KTP

    private void sisiKtp(final Bitmap b) {
        if (ktpDepan != null) {
            ktpBelakang = b;
            foto = null;
            tujuanKtp = 0;
            layarKtp();
            return;
        }
        kerja(R.string.p_simpan, new Kerja() { public Object kerjakan() throws Exception {
            File f = new File(getCacheDir(), "ktp_depan.png");
            OutputStream o = new FileOutputStream(f);
            try { b.compress(Bitmap.CompressFormat.PNG, 100, o); } finally { o.close(); }
            return f.getPath();
        } }, new Hasil() { public void siap(Object o) { ktpDepan = (String) o; kamera(); } });
    }

    private String tulisanKtp() {
        int[] t = {R.string.kos_t, R.string.kerja_t, R.string.bank_t};
        return tujuanKtp < 3 ? getString(t[tujuanKtp]) : tujuanKtp == 3 ? tulisanLain : "";
    }

    private void layarKtp() {
        layar = KTP;
        FrameLayout v = new FrameLayout(this);
        v.setBackgroundColor(KUNING);
        LinearLayout l = tumpuk(0);
        l.addView(bulat(R.drawable.ic_kembali, R.string.kembali, 0, TINTA, 22, new Runnable() { public void run() { onBackPressed(); } }), ukur(44, 44, 10, 10, 0, 0));
        l.addView(teks(R.string.ktp_siap, 29, TINTA, HITAM), ukur(-1, -2, 24, 2, 24, 0));
        l.addView(teks(R.string.ktp_siap_ket, 15, TINTA, BIASA), ukur(-1, -2, 24, 4, 24, 0));
        final ImageView g = new ImageView(this);
        g.setScaleType(ImageView.ScaleType.FIT_CENTER);
        g.setContentDescription(getString(R.string.ktp_siap));
        FrameLayout w = new FrameLayout(this);
        w.addView(g, letak(-1, -1, Gravity.CENTER, 20, 20, 20, 24));
        l.addView(w, sisa());

        LinearLayout p = tumpuk(0);
        p.setBackground(lembar(PUTIH, 32, true));
        p.setElevation(dp(12));
        p.setPadding(dp(20), dp(22), dp(20), dp(20));
        p.addView(teks(R.string.untuk_apa, 18, TINTA, HITAM));
        p.addView(teks(R.string.untuk_ket, 14, REDUP, BIASA), ukur(-1, -2, 0, 4, 0, 14));
        LinearLayout c = baris();
        int[] nama = {R.string.kos, R.string.kerja, R.string.bank, R.string.lain, R.string.polos};
        for (int i = 0; i < 5; i++) {
            final int n = i;
            c.addView(pilihan(getString(nama[i]), i == tujuanKtp, TINTA, PUTIH, MUDA, new Runnable() { public void run() {
                if (n == 3) tulisSendiri(); else { tujuanKtp = n; layarKtp(); }
            } }), bagi(48, i == 0 ? 0 : 3, i == 4 ? 0 : 3));
        }
        p.addView(c);
        LinearLayout b = baris();
        b.addView(bulat(R.drawable.ic_putar, R.string.ulang, MUDA, BIRU, 20, new Runnable() { public void run() { mulaiKtp(); } }), ukur(60, 60, 0, 0, 10, 0));
        b.addView(utama(getString(R.string.simpan_pdf), R.drawable.ic_unduh, new Runnable() { public void run() { simpanKtp(); } }), bagi(60, 0, 0));
        p.addView(b, ukur(-1, -2, 0, 14, 0, 0));
        l.addView(p);
        v.addView(l, new FrameLayout.LayoutParams(-1, -1));
        tampil(v, KUNING, true);
        diam(new Kerja() { public Object kerjakan() throws Exception { return lembarKtp(0.5f); } }, new Hasil() { public void siap(Object o) { g.setImageBitmap((Bitmap) o); } });
    }

    private void tulisSendiri() {
        final EditText e = new EditText(this);
        e.setHint(R.string.lain_contoh);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setText(tulisanLain);
        new AlertDialog.Builder(this).setTitle(R.string.untuk_apa).setView(bungkus(e)).setNegativeButton(R.string.batal, null)
                .setPositiveButton(R.string.pasang, klik(new Runnable() { public void run() {
                    tulisanLain = e.getText().toString().trim();
                    tujuanKtp = tulisanLain.isEmpty() ? 4 : 3;
                    layarKtp();
                } })).show();
    }

    /** Kartu pada 400 dpi x skala: 85,6 x 54 mm. Dua sisi disusun bersampingan dengan jarak 3 mm. */
    private Bitmap lembarKtp(float k) throws IOException {
        Bitmap depan = BitmapFactory.decodeFile(ktpDepan);
        if (depan == null) throw new IOException(getString(R.string.g_umum));
        Bitmap[] sisi = ktpBelakang == null ? new Bitmap[]{depan} : new Bitmap[]{depan, ktpBelakang};
        float lebar = 1348, tinggi = 850, jarak = 47;
        float semua = lebar * sisi.length + jarak * (sisi.length - 1);
        Bitmap hasil = Bitmap.createBitmap(Math.round(semua * k), Math.round(tinggi * k), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(hasil);
        c.drawColor(PUTIH);
        c.scale(k, k);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        String t = tulisanKtp();
        for (int i = 0; i < sisi.length; i++) {
            float x = i * (lebar + jarak);
            RectF r = new RectF(x, 0, x + lebar, tinggi);
            p.setAlpha(255);
            c.drawBitmap(sisi[i], null, r, p);
            if (t.isEmpty()) continue;
            p.setColor(0xffc2321a);
            p.setAlpha(185);
            p.setTypeface(huruf(HITAM));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(108);
            p.setTextSize(Math.min(108, 108 * lebar * 0.88f / Math.max(1, p.measureText(t))));
            c.save();
            c.rotate(-15, r.centerX(), r.centerY());
            c.drawText(t, r.centerX(), r.centerY() + p.getTextSize() / 3, p);
            c.restore();
        }
        return hasil;
    }

    private void simpanKtp() {
        kerja(R.string.p_susun, new Kerja() { public Object kerjakan() throws Exception {
            Bitmap kartu = lembarKtp(1);
            Dokumen d = Dokumen.baru(Utama.this, namaBaru(R.string.nama_ktp));
            d.tambah(kartu, true);
            new File(ktpDepan).delete();
            return d;
        } }, new Hasil() { public void siap(Object o) { mulaiBaru(); sandi = null; ukuran = Dokumen.SEDANG; detail((Dokumen) o); } });
    }

    // ================================================================ simpan dan bagikan

    private void detail(final Dokumen d) {
        layar = DETAIL;
        folderDokumen = d.folder.getPath();
        modeKtp = false;
        final List<File> hal = d.halaman();
        FrameLayout v = new FrameLayout(this);
        v.setBackgroundColor(PUTIH);
        LinearLayout l = tumpuk(0);

        FrameLayout atas = new FrameLayout(this);
        atas.setBackgroundColor(BIRU);
        LinearLayout k = baris();
        k.addView(bulat(R.drawable.ic_kembali, R.string.kembali, 0, PUTIH, 22, new Runnable() { public void run() { onBackPressed(); } }), ukur(44, 44, 0, 0, 0, 0));
        k.addView(new View(this), bagi(1, 0, 0));
        k.addView(bulat(R.drawable.ic_hapus, R.string.hapus, BIRU_MUDA, PUTIH, 22, new Runnable() { public void run() {
            tanya(getString(R.string.hapus_dok, d.nama()), R.string.hapus, new Runnable() { public void run() { d.hapus(); beranda(); } });
        } }), ukur(44, 44, 0, 0, 8, 0));
        k.addView(bulat(R.drawable.ic_tambah, R.string.tambah, BIRU_MUDA, PUTIH, 22, new Runnable() { public void run() { kamera(); } }), ukur(44, 44, 0, 0, 8, 0));
        k.addView(pil(getString(R.string.atur), BIRU_MUDA, PUTIH, new Runnable() { public void run() { atur(); } }), ukur(-2, 44, 0, 0, 0, 0));
        atas.addView(k, letak(-1, 44, Gravity.TOP, 12, 12, 16, 0));
        // Tumpukan sampai 3 halaman; yang pertama paling depan
        int[] urut = {2, 1, 0};
        for (int i : urut) {
            if (i >= hal.size()) continue;
            ImageView g = new ImageView(this);
            g.setAdjustViewBounds(true);
            g.setMaxWidth(dp(190));
            g.setBackgroundColor(PUTIH);
            g.setElevation(dp(i == 0 ? 10 : 6));
            muat(g, hal.get(i), 640);
            if (i > 0) { g.setRotation(i == 1 ? 10 : -10); g.setTranslationX(dp(i == 1 ? 84 : -84)); }
            else { g.setContentDescription(d.nama()); g.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { if (!sibuk) kirim(d, 1); } }); }
            atas.addView(g, letak(-2, i == 0 ? 206 : 172, Gravity.CENTER_HORIZONTAL | Gravity.TOP, 0, i == 0 ? 68 : 88, 0, 0));
        }
        l.addView(atas, ukur(-1, 316, 0, 0, 0, 0));

        LinearLayout s = tumpuk(0);
        s.setBackground(lembar(PUTIH, 32, true));
        s.setElevation(dp(14));
        s.setPadding(dp(20), dp(20), dp(20), dp(8));
        LinearLayout n = baris();
        TextView nama = teks(d.nama(), 23, TINTA, HITAM);
        nama.setMaxLines(2);
        nama.setEllipsize(TextUtils.TruncateAt.END);
        n.addView(nama, bagi(-2, 0, 8));
        n.addView(bulat(R.drawable.ic_edit, R.string.ganti_nama, MUDA, BIRU, 22, new Runnable() { public void run() { gantiNama(d); } }), ukur(44, 44, 0, 0, 0, 0));
        s.addView(n);
        s.addView(teks(getString(R.string.di_hp, jumlah(hal.size())), 14, REDUP, BIASA), ukur(-1, -2, 0, 2, 0, 0));

        LinearLayout kotak = tumpuk(0);
        kotak.setBackground(bidang(MUDA, 24));
        kotak.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout u = baris();
        final TextView ket = teks(new int[]{R.string.k_asli, R.string.k_sedang, R.string.k_kecil}[ukuran], 14, REDUP, BIASA);
        u.addView(ket, bagi(-2, 0, 12));
        if (ukuranAwal > 0) ket.setText(getString(R.string.semula, besarFile(ukuranAwal)));
        final TextView besar = teks("...", 24, BIRU, HITAM);
        u.addView(besar);
        kotak.addView(u);
        LinearLayout pilih = baris();
        int[] nm = {R.string.asli, R.string.sedang, R.string.kecil};
        for (int i = 0; i < 3; i++) {
            final int x = i;
            pilih.addView(pilihan(getString(nm[i]), i == ukuran, KUNING, TINTA, PUTIH, new Runnable() { public void run() { ukuran = x; detail(d); } }), bagi(46, i == 0 ? 0 : 3, i == 2 ? 0 : 3));
        }
        kotak.addView(pilih, ukur(-1, -2, 0, 12, 0, 0));
        s.addView(kotak, ukur(-1, -2, 0, 16, 0, 0));

        LinearLayout a = baris();
        a.setGravity(Gravity.TOP);
        a.addView(aksi(R.drawable.ic_unduh, getString(R.string.unduh), new Runnable() { public void run() { kirim(d, 2); } }), bagi(-2, 0, 0));
        a.addView(aksi(R.drawable.ic_kunci, getString(sandi == null ? R.string.kunci : R.string.terkunci), new Runnable() { public void run() { kunci(d); } }), bagi(-2, 0, 0));
        a.addView(aksi(R.drawable.ic_galeri, getString(R.string.jpg), new Runnable() { public void run() { pilihFormat(d, false); } }), bagi(-2, 0, 0));
        a.addView(aksi(R.drawable.ic_cetak, getString(R.string.cetak), new Runnable() { public void run() { cetak(d); } }), bagi(-2, 0, 0));
        s.addView(a, ukur(-1, -2, 0, 14, 0, 0));
        LinearLayout.LayoutParams ps = ukur(-1, -2, 0, -32, 0, 0);
        l.addView(s, ps);
        ScrollView g = new ScrollView(this);
        g.setVerticalScrollBarEnabled(false);
        g.setFillViewport(true);
        g.addView(l);
        v.addView(g, letak(-1, -1, Gravity.TOP, 0, 0, 0, 92));
        v.addView(utama(getString(R.string.bagikan), R.drawable.ic_bagikan, new Runnable() { public void run() { pilihFormat(d, true); } }), letak(-1, 60, Gravity.BOTTOM, 20, 0, 20, 20));
        tampil(v, BIRU, false);

        final int ini = ++urutanHitung, uk = ukuran;
        final String sd = sandi;
        diam(new Kerja() { public Object kerjakan() throws Exception { return d.pdf(Utama.this, uk, sd).length(); } }, new Hasil() { public void siap(Object o) {
            if (ini != urutanHitung) return;
            long b = (Long) o;
            besar.setText(besarFile(b));
            if (uk == Dokumen.KECIL && b > Dokumen.BATAS_KECIL) ket.setText(R.string.k_lebih);
        } });
    }

    private String besarFile(long b) { return b < 1000000 ? Math.max(1, b / 1000) + " KB" : String.format(lokal(), "%.1f MB", b / 1e6); }

    /** aksi: 0 bagikan, 1 lihat, 2 simpan ke folder pilihan */
    private void kirim(final Dokumen d, final int aksi) {
        final int uk = ukuran;
        final String sd = sandi;
        kerja(R.string.p_pdf, new Kerja() { public Object kerjakan() throws Exception { return d.pdf(Utama.this, uk, sd); } }, new Hasil() { public void siap(Object o) {
            File f = (File) o;
            Uri u = Penyedia.uri(f);
            if (aksi == 2) {
                fileSimpan = f.getPath();
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/pdf");
                i.putExtra(Intent.EXTRA_TITLE, f.getName());
                buka(i, MINTA_SIMPAN, R.string.g_file);
                return;
            }
            Intent i = new Intent(aksi == 1 ? Intent.ACTION_VIEW : Intent.ACTION_SEND);
            if (aksi == 1) i.setDataAndType(u, "application/pdf");
            else { i.setType("application/pdf"); i.putExtra(Intent.EXTRA_STREAM, u); }
            i.setClipData(ClipData.newRawUri("", u));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            buka(aksi == 1 ? i : Intent.createChooser(i, getString(R.string.bagikan)), 0, R.string.g_pdf);
        } });
    }

    /** Bagikan sebagai PDF atau gambar. denganPdf false: hanya format gambar (tombol "Jadi gambar"). */
    private void pilihFormat(final Dokumen d, final boolean denganPdf) {
        final int awal = denganPdf ? 0 : 1;
        String[] ket = {getString(R.string.f_pdf), getString(R.string.f_jpg), getString(R.string.f_png), getString(R.string.f_webp), getString(R.string.f_svg)};
        String[] isi = new String[ket.length - awal];
        for (int i = awal; i < ket.length; i++) isi[i - awal] = Dokumen.FORMAT[i].toUpperCase(lokal()) + "  \u00b7  " + ket[i];
        new AlertDialog.Builder(this).setTitle(R.string.bagikan_sbg).setNegativeButton(R.string.batal, null)
                .setItems(isi, new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int i) {
                    if (i + awal == 0) kirim(d, 0); else kirimGambar(d, i + awal);
                } }).show();
    }

    private void kirimGambar(final Dokumen d, final int format) {
        final int uk = ukuran;
        if (sandi != null) pesan(R.string.gambar_tanpa_sandi);
        kerja(R.string.p_tunggu, new Kerja() { public Object kerjakan() throws Exception {
            ArrayList<Uri> r = new ArrayList<Uri>();
            for (File f : d.gambar(Utama.this, format, uk)) r.add(Penyedia.uri(f));
            return r;
        } }, new Hasil() { @SuppressWarnings("unchecked") public void siap(Object o) {
            ArrayList<Uri> r = (ArrayList<Uri>) o;
            if (r.isEmpty()) return;
            Intent i = new Intent(r.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
            i.setType(Dokumen.JENIS[format]);
            if (r.size() == 1) i.putExtra(Intent.EXTRA_STREAM, r.get(0));
            else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, r);
            ClipData c = ClipData.newRawUri("", r.get(0));
            for (int n = 1; n < r.size(); n++) c.addItem(new ClipData.Item(r.get(n)));
            i.setClipData(c);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            buka(Intent.createChooser(i, getString(R.string.bagikan)), 0, R.string.g_umum);
        } });
    }

    private void cetak(final Dokumen d) {
        kerja(R.string.p_pdf, new Kerja() { public Object kerjakan() throws Exception {
            File f = new File(getCacheDir(), "cetak.pdf");
            return d.pdfCetak(f);
        } }, new Hasil() { public void siap(Object o) {
            PrintManager p = (PrintManager) getSystemService(PRINT_SERVICE);
            if (p != null) p.print(d.nama(), new Cetak((File) o, d.halaman().size()), new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
        } });
    }

    private void kunci(final Dokumen d) {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        e.setHint(R.string.sandi);
        if (sandi != null) e.setText(sandi);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(R.string.kunci).setMessage(R.string.sandi_ket).setView(bungkus(e)).setNegativeButton(R.string.batal, null)
                .setPositiveButton(R.string.kunci, klik(new Runnable() { public void run() {
                    String s = e.getText().toString();
                    sandi = s.isEmpty() ? null : s;
                    detail(d);
                } }));
        if (sandi != null) b.setNeutralButton(R.string.buka_kunci, klik(new Runnable() { public void run() { sandi = null; detail(d); } }));
        b.show();
    }

    private void gantiNama(final Dokumen d) {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setText(d.nama());
        e.selectAll();
        new AlertDialog.Builder(this).setTitle(R.string.ganti_nama).setView(bungkus(e)).setNegativeButton(R.string.batal, null)
                .setPositiveButton(R.string.simpan, klik(new Runnable() { public void run() {
                    String s = e.getText().toString().trim();
                    if (s.isEmpty()) return;
                    try { d.gantiNama(s); } catch (IOException x) { pesan(R.string.g_umum); }
                    detail(d);
                } })).show();
    }

    // ================================================================ atur halaman

    private void atur() {
        layar = ATUR;
        final Dokumen d = dokumen();
        final List<File> h = d.halaman();
        LinearLayout v = tumpuk(PUTIH);
        v.addView(kepala(getString(R.string.atur), null, null));
        LinearLayout isi = tumpuk(0);
        isi.setPadding(dp(20), dp(4), dp(20), dp(20));
        for (int i = 0; i < h.size(); i++) {
            final int n = i;
            LinearLayout b = baris();
            b.setBackground(bidang(MUDA, 20));
            b.setPadding(dp(12), dp(10), dp(8), dp(10));
            ImageView g = new ImageView(this);
            g.setBackgroundColor(PUTIH);
            muat(g, h.get(i), 240);
            b.addView(g, ukur(54, 74, 0, 0, 14, 0));
            b.addView(teks(getString(R.string.hal_ke, i + 1), 16, TINTA, TEBAL), bagi(-2, 0, 4));
            if (i > 0) b.addView(bulat(R.drawable.ic_naik, R.string.naik, 0, BIRU, 22, new Runnable() { public void run() { tukar(h.get(n), h.get(n - 1)); } }), ukur(44, 44, 0, 0, 0, 0));
            if (i < h.size() - 1) b.addView(bulat(R.drawable.ic_turun, R.string.turun, 0, BIRU, 22, new Runnable() { public void run() { tukar(h.get(n), h.get(n + 1)); } }), ukur(44, 44, 0, 0, 0, 0));
            if (h.size() > 1) b.addView(bulat(R.drawable.ic_hapus, R.string.hapus, 0, 0xffc2321a, 22, new Runnable() { public void run() {
                tanya(getString(R.string.hapus_hal), R.string.hapus, new Runnable() { public void run() { h.get(n).delete(); atur(); } });
            } }), ukur(44, 44, 0, 0, 0, 0));
            isi.addView(b, ukur(-1, -2, 0, 0, 0, 10));
        }
        ScrollView g = new ScrollView(this);
        g.addView(isi);
        v.addView(g, sisa());
        tampil(v, PUTIH, true);
    }

    private void tukar(File a, File b) {
        try { Dokumen.tukar(a, b); } catch (IOException e) { pesan(R.string.g_umum); }
        atur();
    }
}
