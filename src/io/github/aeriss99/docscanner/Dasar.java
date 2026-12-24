package io.github.aeriss99.docscanner;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Warna, huruf, tombol, bahasa, dan kerja latar yang dipakai semua layar. */
abstract class Dasar extends Activity {
    static final int BIRU = 0xff2340e0, BIRU_MUDA = 0xff3a55ea, TINTA = 0xff11163a, KUNING = 0xffffd447, MUDA = 0xfff1f3ff, REDUP = 0xff565c80, PUTIH = 0xffffffff;
    static final int BIASA = 0, TEBAL = 1, HITAM = 2;

    interface Kerja { Object kerjakan() throws Exception; }
    interface Hasil { void siap(Object o); }

    private static Typeface[] huruf;
    private static final ExecutorService GAMBAR = Executors.newFixedThreadPool(2);

    FrameLayout akar;
    boolean sibuk;
    private View tirai;
    private TextView tiraiTeks;

    /** Bahasa pilihan: "" berarti ikut HP. */
    static String bahasa(Context c) { return c.getSharedPreferences("atur", MODE_PRIVATE).getString("bahasa", ""); }

    @Override protected void attachBaseContext(Context c) {
        String b = bahasa(c);
        if (!b.isEmpty()) {
            Configuration k = new Configuration(c.getResources().getConfiguration());
            k.setLocale(new Locale(b));
            c = c.createConfigurationContext(k);
        }
        super.attachBaseContext(c);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (huruf == null) {
            huruf = new Typeface[3];
            String[] n = {"500", "700", "800"};
            for (int i = 0; i < 3; i++) {
                try { huruf[i] = Typeface.createFromAsset(getAssets(), "font/jakarta-" + n[i] + ".ttf"); }
                catch (RuntimeException e) { huruf[i] = i == 0 ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD; }
            }
        }
        akar = new FrameLayout(this);
        setContentView(akar);
    }

    static Typeface huruf(int tebal) { return huruf[tebal]; }

    @SuppressWarnings("deprecation") // getLocales() baru ada di API 24, sedangkan SDK build memakai API 23
    Locale lokal() { return getResources().getConfiguration().locale; }

    String tanggal(long w, String pola) { return new SimpleDateFormat(pola, lokal()).format(new Date(w)); }

    String jumlah(int n) { return n == 1 ? getString(R.string.hal_1) : getString(R.string.hal_n, n); }

    // ---------------------------------------------------------------- kerja latar

    void kerja(int label, final Kerja k, final Hasil h) {
        sibuk = true;
        tirai(getString(label));
        jalankan(k, h, true);
    }

    /** Tanpa layar tunggu; kegagalan diabaikan. */
    void diam(Kerja k, Hasil h) { jalankan(k, h, false); }

    private void jalankan(final Kerja k, final Hasil h, final boolean tampak) {
        new Thread(new Runnable() { public void run() {
            Object o = null;
            String salah = null;
            try { o = k.kerjakan(); }
            catch (OutOfMemoryError e) { salah = getString(R.string.g_memori); }
            catch (Exception e) { salah = e.getMessage() == null ? getString(R.string.g_umum) : e.getMessage(); }
            final Object hasil = o;
            final String gagal = salah;
            runOnUiThread(new Runnable() { public void run() {
                if (isDestroyed()) return;
                if (tampak) { sibuk = false; tirai(null); }
                if (gagal == null) h.siap(hasil);
                else if (tampak) { pesan(gagal); saatGagal(); }
            } });
        } }).start();
    }

    void saatGagal() {}

    private void tirai(String label) {
        if (tirai == null) {
            LinearLayout t = tumpuk(0xe6ffffff);
            t.setGravity(Gravity.CENTER);
            t.setClickable(true);
            t.setElevation(dp(30));
            t.addView(new ProgressBar(this), new LinearLayout.LayoutParams(dp(48), dp(48)));
            tiraiTeks = teks("", 15, TINTA, TEBAL);
            t.addView(tiraiTeks, ukur(-2, -2, 0, 14, 0, 0));
            tirai = t;
        }
        akar.removeView(tirai);
        if (label != null) { tiraiTeks.setText(label); akar.addView(tirai, new FrameLayout.LayoutParams(-1, -1)); }
    }

    void tampil(View v, int warnaStatus, boolean ikonGelap) {
        akar.removeAllViews();
        akar.addView(v, new FrameLayout.LayoutParams(-1, -1));
        getWindow().setStatusBarColor(warnaStatus);
        akar.setSystemUiVisibility(ikonGelap ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);
    }

    void muat(final ImageView v, final File f, final int sisi) {
        v.setTag(f.getPath());
        GAMBAR.execute(new Runnable() { public void run() {
            final Bitmap b;
            try { b = kecil(f, sisi); } catch (OutOfMemoryError e) { return; }
            runOnUiThread(new Runnable() { public void run() { if (f.getPath().equals(v.getTag())) v.setImageBitmap(b); } });
        } });
    }

    static Bitmap kecil(File f, int sisi) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= sisi) s *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = s;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    void pesan(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    void pesan(int s) { pesan(getString(s)); }

    void tanya(String s, int ya, final Runnable r) {
        new AlertDialog.Builder(this).setMessage(s).setNegativeButton(R.string.batal, null).setPositiveButton(ya, klik(r)).show();
    }

    static DialogInterface.OnClickListener klik(final Runnable r) {
        return new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int i) { r.run(); } };
    }

    FrameLayout bungkus(View v) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(v);
        return f;
    }

    // ---------------------------------------------------------------- pembuat tampilan

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    LinearLayout tumpuk(int warna) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        if (warna != 0) l.setBackgroundColor(warna);
        return l;
    }

    LinearLayout baris() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** Ukuran -1 dan -2 = penuh dan secukupnya; selain itu dalam dp. */
    LinearLayout.LayoutParams ukur(int w, int h, int ki, int at, int ka, int ba) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w > 0 ? dp(w) : w, h > 0 ? dp(h) : h);
        p.setMargins(dp(ki), dp(at), dp(ka), dp(ba));
        return p;
    }

    LinearLayout.LayoutParams bagi(int h, int ki, int ka) {
        LinearLayout.LayoutParams p = ukur(0, h, ki, 0, ka, 0);
        p.weight = 1;
        return p;
    }

    LinearLayout.LayoutParams sisa() { return new LinearLayout.LayoutParams(-1, 0, 1); }

    FrameLayout.LayoutParams letak(int w, int h, int g, int ki, int at, int ka, int ba) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w > 0 ? dp(w) : w, h > 0 ? dp(h) : h, g);
        p.setMargins(dp(ki), dp(at), dp(ka), dp(ba));
        return p;
    }

    TextView teks(String s, float sp, int warna, int tebal) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(warna);
        t.setTypeface(huruf[tebal]);
        return t;
    }

    TextView teks(int s, float sp, int warna, int tebal) { return teks(getString(s), sp, warna, tebal); }

    static TextView tengah(TextView t) { t.setGravity(Gravity.CENTER); return t; }

    GradientDrawable bidang(int warna, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(warna);
        g.setCornerRadius(dp(r));
        return g;
    }

    /** Hanya dua sudut atas atau bawah yang membulat. */
    GradientDrawable lembar(int warna, float r, boolean atas) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(warna);
        float a = atas ? dp(r) : 0, b = atas ? 0 : dp(r);
        g.setCornerRadii(new float[]{a, a, a, a, b, b, b, b});
        return g;
    }

    <V extends View> V tekan(V v, int warna, float r, final Runnable aksi) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2211163a), bidang(warna, r), bidang(PUTIH, r)));
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { if (!sibuk && aksi != null) aksi.run(); } });
        return v;
    }

    ImageView ikon(int id, int warna) {
        ImageView i = new ImageView(this);
        i.setImageResource(id);
        i.setColorFilter(warna);
        return i;
    }

    View bulat(int id, int label, int bg, int warna, float r, Runnable aksi) {
        ImageView i = ikon(id, warna);
        i.setScaleType(ImageView.ScaleType.CENTER);
        i.setContentDescription(getString(label));
        return tekan(i, bg, r, aksi);
    }

    View pil(String s, int bg, int warna, Runnable aksi) {
        TextView t = tengah(teks(s, 15, warna, TEBAL));
        t.setPadding(dp(16), 0, dp(16), 0);
        t.setSingleLine(true);
        return tekan(t, bg, 22, aksi);
    }

    View pilihan(String s, boolean aktif, int bgAktif, int tintaAktif, int bg, Runnable aksi) {
        TextView t = tengah(teks(s, 14, aktif ? tintaAktif : TINTA, TEBAL));
        t.setPadding(dp(4), 0, dp(4), 0);
        t.setSingleLine(true);
        t.setSelected(aktif);
        return tekan(t, aktif ? bgAktif : bg, 15, aksi);
    }

    /** Ikon dalam kotak lembut, label di bawahnya. */
    View aksi(int id, String s, Runnable aksi) {
        LinearLayout l = tumpuk(0);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView i = ikon(id, BIRU);
        i.setScaleType(ImageView.ScaleType.CENTER);
        i.setBackground(bidang(MUDA, 20));
        l.addView(i, ukur(56, 56, 0, 4, 0, 0));
        l.addView(tengah(teks(s, 13, TINTA, BIASA)), ukur(-1, -2, 0, 8, 0, 4));
        return tekan(l, 0, 18, aksi);
    }

    View alat(int id, int s, Runnable aksi) {
        LinearLayout l = tumpuk(0);
        l.setGravity(Gravity.CENTER);
        l.addView(ikon(id, BIRU), ukur(24, 24, 0, 0, 0, 0));
        l.addView(tengah(teks(s, 13, TINTA, BIASA)), ukur(-1, -2, 0, 6, 0, 0));
        return tekan(l, 0, 16, aksi);
    }

    View utama(String s, int id, Runnable aksi) {
        LinearLayout l = baris();
        l.setGravity(Gravity.CENTER);
        if (id != 0) l.addView(ikon(id, KUNING), ukur(24, 24, 0, 0, 10, 0));
        l.addView(teks(s, 17, PUTIH, TEBAL));
        tekan(l, BIRU, 20, aksi);
        l.setElevation(dp(6));
        return l;
    }
}
