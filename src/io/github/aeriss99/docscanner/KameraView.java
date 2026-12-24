package io.github.aeriss99.docscanner;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ImageFormat;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Kamera 3:4 yang mencari kertas di tiap gambar pratinjau. Kalau kertas diam cukup lama,
 * foto diambil sendiri. Semua panggilan balik ke pendengar terjadi di thread tampilan.
 */
public class KameraView extends FrameLayout implements TextureView.SurfaceTextureListener {
    interface Pendengar {
        int CARI = 0, TAHAN = 1, AMBIL = 2, GANTI = 3, DEKAT = 4, MUNDUR = 5, GELAP = 6, GERAK = 7, FOKUS = 8, BURAM = 9;
        void keadaan(int k);
        void siap(boolean adaLampu);
        void foto(byte[] jpeg, float[] sudut);
        void gagal();
    }

    private static final int AW = 240, AH = 320;
    private static final long LAMA_DIAM = 900;

    private final Activity layar;
    private final Pendengar p;
    private final TextureView gambar;
    private final Garis garis;
    private HandlerThread utas;
    private Handler latar;
    private CameraDevice kamera;
    private CameraCaptureSession sesi;
    private CaptureRequest.Builder pratinjau;
    private ImageReader bacaKecil, bacaFoto;
    private Surface permukaan;
    private Size ukuranPratinjau;
    private int putaran;
    private volatile boolean hidup, memotret, otomatis = true, fokus;
    private volatile int fokusKini = -1; // CONTROL_AF_STATE terakhir dari pratinjau
    private boolean bisaFokus;
    private boolean lampu, adaLampu;
    private boolean mau; // diminta hidup oleh layar; tetap true selama percobaan ulang
    private int generasi, percobaan;
    private final Handler utama = new Handler(android.os.Looper.getMainLooper());

    // Hanya disentuh dari utas kamera
    private float[] terakhir;
    private long mulaiDiam, bolehLagi;
    private int hilang, keadaanKini = -1;
    private float tajamMaks;
    private long tajamWaktu;
    private boolean tungguGanti; // jangan memotret halaman yang sama dua kali
    private float[] awal;
    private volatile float[] sudutKini;

    KameraView(Activity a, boolean tungguGanti, Pendengar p) {
        super(a);
        layar = a;
        this.p = p;
        this.tungguGanti = tungguGanti;
        gambar = new TextureView(a);
        gambar.setSurfaceTextureListener(this);
        garis = new Garis(a);
        addView(gambar, new LayoutParams(-1, -1));
        addView(garis, new LayoutParams(-1, -1));
    }

    @Override protected void onMeasure(int w, int h) {
        int lebar = MeasureSpec.getSize(w), tinggi = lebar * 4 / 3;
        super.onMeasure(MeasureSpec.makeMeasureSpec(lebar, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(tinggi, MeasureSpec.EXACTLY));
    }

    void otomatis(boolean ya) { otomatis = ya; }

    void lampu(boolean ya) {
        lampu = ya;
        ulangi();
    }

    // ---------------------------------------------------------------- buka dan tutup

    void mulai() {
        mau = true;
        percobaan = 0;
        nyala();
    }

    void berhenti() {
        mau = false;
        padam();
    }

    private void nyala() {
        if (hidup || !mau) return;
        hidup = true;
        generasi++;
        memotret = false;
        keadaanKini = -1;
        bolehLagi = SystemClock.elapsedRealtime() + 700;
        utas = new HandlerThread("kamera");
        utas.start();
        latar = new Handler(utas.getLooper());
        if (gambar.isAvailable()) buka();
    }

    private void padam() {
        if (!hidup) return;
        hidup = false;
        generasi++;
        try { if (sesi != null) sesi.close(); } catch (RuntimeException e) { /* sudah tertutup */ }
        if (kamera != null) kamera.close();
        sesi = null;
        kamera = null;
        // Pembaca gambar ditutup di utasnya sendiri, supaya tidak hilang saat sedang dibaca.
        final ImageReader a = bacaKecil, b = bacaFoto;
        final Surface c = permukaan;
        latar.post(new Runnable() { public void run() {
            if (a != null) a.close();
            if (b != null) b.close();
            if (c != null) c.release();
        } });
        utas.quitSafely();
        bacaKecil = null;
        bacaFoto = null;
        permukaan = null;
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { if (hidup) buka(); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { berhenti(); return true; }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) {}
    @Override protected void onDetachedFromWindow() { berhenti(); super.onDetachedFromWindow(); }

    /** Kamera kadang masih dipakai sesaat setelah ditutup, jadi dicoba lagi sebelum menyerah. */
    private void gagal() {
        final int g = generasi;
        utama.post(new Runnable() { public void run() {
            if (!hidup || g != generasi) return;
            padam();
            if (percobaan++ < 2) utama.postDelayed(new Runnable() { public void run() { nyala(); } }, 600);
            else if (mau) { mau = false; p.gagal(); }
        } });
    }

    private void buka() {
        if (kamera != null) return;
        CameraManager m = (CameraManager) layar.getSystemService(Context.CAMERA_SERVICE);
        try {
            String pilih = null;
            for (String id : m.getCameraIdList()) {
                Integer arah = m.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                if (arah != null && arah == CameraCharacteristics.LENS_FACING_BACK) { pilih = id; break; }
            }
            if (pilih == null) { gagal(); return; }
            CameraCharacteristics c = m.getCameraCharacteristics(pilih);
            StreamConfigurationMap peta = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Integer o = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
            putaran = o == null ? 90 : o;
            int[] af = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            bisaFokus = false;
            if (af != null) for (int a : af) if (a == CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_PICTURE) bisaFokus = true;
            Boolean l = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            adaLampu = l != null && l;
            ukuranPratinjau = pilihUkuran(peta.getOutputSizes(SurfaceTexture.class), 1440 * 1080);
            Size kecil = pilihUkuran(peta.getOutputSizes(ImageFormat.YUV_420_888), 640 * 480);
            Size foto = pilihUkuran(peta.getOutputSizes(ImageFormat.JPEG), 13500000);
            bacaKecil = ImageReader.newInstance(kecil.getWidth(), kecil.getHeight(), ImageFormat.YUV_420_888, 2);
            bacaKecil.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() { public void onImageAvailable(ImageReader r) { periksa(r); } }, latar);
            bacaFoto = ImageReader.newInstance(foto.getWidth(), foto.getHeight(), ImageFormat.JPEG, 1);
            bacaFoto.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() { public void onImageAvailable(ImageReader r) { terima(r); } }, latar);
            final int g = generasi;
            m.openCamera(pilih, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) {
                    if (!hidup || g != generasi) { d.close(); return; }
                    kamera = d;
                    siapkanSesi();
                    p.siap(adaLampu);
                }
                @Override public void onDisconnected(CameraDevice d) { d.close(); if (g == generasi) gagal(); }
                @Override public void onError(CameraDevice d, int e) { d.close(); if (g == generasi) gagal(); }
            }, utama);
        } catch (CameraAccessException e) { gagal(); }
        catch (RuntimeException e) { gagal(); }
    }

    /** Ukuran 4:3 terbesar yang tidak melebihi batas; kalau tidak ada, yang paling mendekati 4:3. */
    private static Size pilihUkuran(Size[] s, long batas) {
        Size baik = null;
        for (Size u : s) {
            long luas = (long) u.getWidth() * u.getHeight();
            if (luas > batas || u.getWidth() * 3 != u.getHeight() * 4) continue;
            if (baik == null || luas > (long) baik.getWidth() * baik.getHeight()) baik = u;
        }
        if (baik != null) return baik;
        double nilai = Double.MAX_VALUE;
        for (Size u : s) {
            double luas = (double) u.getWidth() * u.getHeight();
            double n = Math.abs(u.getWidth() / (double) u.getHeight() - 4 / 3.0) * 4 + Math.abs(Math.log(luas / batas));
            if (n < nilai) { nilai = n; baik = u; }
        }
        return baik;
    }

    private void siapkanSesi() {
        try {
            final int g = generasi;
            SurfaceTexture t = gambar.getSurfaceTexture();
            if (t == null) { gagal(); return; }
            t.setDefaultBufferSize(ukuranPratinjau.getWidth(), ukuranPratinjau.getHeight());
            permukaan = new Surface(t);
            pratinjau = kamera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            pratinjau.addTarget(permukaan);
            pratinjau.addTarget(bacaKecil.getSurface());
            pratinjau.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            kamera.createCaptureSession(Arrays.asList(permukaan, bacaKecil.getSurface(), bacaFoto.getSurface()), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) { if (hidup && g == generasi) { sesi = s; ulangi(); } }
                @Override public void onConfigureFailed(CameraCaptureSession s) { if (g == generasi) gagal(); }
            }, utama);
        } catch (CameraAccessException e) { gagal(); }
        catch (RuntimeException e) { gagal(); }
    }

    private void ulangi() {
        if (sesi == null || !hidup) return;
        try {
            pratinjau.set(CaptureRequest.FLASH_MODE, lampu ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            sesi.setRepeatingRequest(pratinjau.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult h) {
                    Integer f = h.get(CaptureResult.CONTROL_AF_STATE);
                    fokusKini = f == null ? -1 : f;
                    fokus = f == null || f != CaptureResult.CONTROL_AF_STATE_PASSIVE_SCAN && f != CaptureResult.CONTROL_AF_STATE_ACTIVE_SCAN;
                }
            }, latar);
        } catch (CameraAccessException e) { gagal(); }
        catch (RuntimeException e) { gagal(); }
    }

    // ---------------------------------------------------------------- foto

    /**
     * Fokus dikunci dulu (paling lama 1 detik), baru foto diambil dengan pengolahan mutu tertinggi,
     * supaya tulisan kecil tetap tajam seperti foto dari kamera bawaan.
     */
    void potret() {
        if (memotret || sesi == null || !hidup) return;
        memotret = true;
        umumkan(Pendengar.AMBIL);
        final int g = generasi;
        utama.postDelayed(new Runnable() { public void run() { if (g == generasi) memotret = false; } }, 7000);
        if (!bisaFokus) { ambil(); return; }
        try {
            pratinjau.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START);
            sesi.capture(pratinjau.build(), null, latar);
            pratinjau.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
        } catch (CameraAccessException e) { gagal(); return; }
        catch (RuntimeException e) { gagal(); return; }
        final long batas = SystemClock.elapsedRealtime() + 1000;
        latar.postDelayed(new Runnable() { public void run() {
            if (!hidup || g != generasi) return;
            int f = fokusKini;
            boolean kunci = f == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED || f == CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED;
            if (kunci || SystemClock.elapsedRealtime() > batas) ambil(); else latar.postDelayed(this, 40);
        } }, 80);
    }

    private void ambil() {
        if (sesi == null || !hidup) return;
        try {
            CaptureRequest.Builder b = kamera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            b.addTarget(bacaFoto.getSurface());
            b.set(CaptureRequest.CONTROL_AF_MODE, bisaFokus ? CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE : CaptureRequest.CONTROL_AF_MODE_OFF);
            b.set(CaptureRequest.FLASH_MODE, lampu ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            b.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY);
            b.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_HIGH_QUALITY);
            b.set(CaptureRequest.JPEG_ORIENTATION, putaran);
            b.set(CaptureRequest.JPEG_QUALITY, (byte) 97);
            sesi.capture(b.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult h) { lepasFokus(); }
                @Override public void onCaptureFailed(CameraCaptureSession s, CaptureRequest r, android.hardware.camera2.CaptureFailure f) { memotret = false; lepasFokus(); }
            }, latar);
        } catch (CameraAccessException e) { gagal(); }
        catch (RuntimeException e) { gagal(); }
    }

    /** Kembali ke fokus otomatis biasa untuk halaman berikutnya. */
    private void lepasFokus() {
        if (!bisaFokus || sesi == null || !hidup) return;
        try {
            pratinjau.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_CANCEL);
            sesi.capture(pratinjau.build(), null, latar);
            pratinjau.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
            ulangi();
        } catch (CameraAccessException e) { /* kamera sudah ditutup */ }
        catch (RuntimeException e) { /* kamera sudah ditutup */ }
    }

    private void terima(ImageReader r) {
        final byte[] data;
        Image i = null;
        try {
            i = r.acquireNextImage();
            if (i == null) return;
            ByteBuffer b = i.getPlanes()[0].getBuffer();
            data = new byte[b.remaining()];
            b.get(data);
        } catch (IllegalStateException e) { return; }
        finally { if (i != null) i.close(); }
        final float[] s = sudutKini;
        layar.runOnUiThread(new Runnable() { public void run() { if (hidup) p.foto(data, s); } });
    }

    // ---------------------------------------------------------------- cari kertas

    private void periksa(ImageReader r) {
        Image i = null;
        int[] px = null;
        try {
            i = r.acquireLatestImage();
            if (i == null || memotret || !hidup) return;
            px = keRgb(i);
        } catch (IllegalStateException e) { return; }
        finally { if (i != null) i.close(); }

        long kini = SystemClock.elapsedRealtime();
        float terang = rataTerang(px);
        float[] q = Mesin.cariKertas(px, AW, AH);
        boolean ada = q != null && q[8] > 0.42f && luas(q) > AW * AH * 0.06f;
        if (!ada) {
            if (++hilang > 4) { terakhir = null; sudutKini = null; garis.atur(null, 0); }
            mulaiDiam = 0;
            if (hilang > 4) tungguGanti = false;
            umumkan(terang < 50 && !lampu ? Pendengar.GELAP : tungguGanti ? Pendengar.GANTI : Pendengar.CARI);
            return;
        }
        hilang = 0;
        float beda = 0;
        float[] n = new float[8];
        for (int k = 0; k < 8; k++) {
            float ukur = k % 2 == 0 ? AW : AH;
            n[k] = q[k] / ukur;
            if (terakhir != null) {
                beda = Math.max(beda, Math.abs(n[k] - terakhir[k]));
                n[k] = terakhir[k] + (n[k] - terakhir[k]) * (Math.abs(n[k] - terakhir[k]) > 0.05f ? 1f : 0.5f);
            }
        }
        if (tungguGanti) {
            if (awal == null) awal = n.clone();
            for (int k = 0; k < 8; k++) if (Math.abs(n[k] - awal[k]) > 0.12f) tungguGanti = false;
        }
        // Arahan untuk pengguna, dari yang paling perlu diperbaiki dulu.
        float tj = tajam(px, q);
        if (kini - tajamWaktu > 3000) tajamMaks *= 0.6f;
        if (tj > tajamMaks) { tajamMaks = tj; tajamWaktu = kini; }
        boolean terpotong = false;
        for (int k = 0; k < 4; k++) if (n[k * 2] < 0.012f || n[k * 2] > 0.988f || n[k * 2 + 1] < 0.009f || n[k * 2 + 1] > 0.991f) terpotong = true;
        boolean kecil = luas(q) < AW * AH * 0.22f;
        boolean buram = fokus && (tj < 4.5f || tj < tajamMaks * 0.35f);
        int arahan = tungguGanti ? Pendengar.GANTI
                : terang < 45 && !lampu ? Pendengar.GELAP
                : terpotong ? Pendengar.MUNDUR
                : kecil ? Pendengar.DEKAT
                : terakhir != null && beda > 0.06f ? Pendengar.GERAK
                : !fokus ? Pendengar.FOKUS
                : buram ? Pendengar.BURAM : Pendengar.TAHAN;
        boolean diam = terakhir != null && beda < 0.022f && fokus && !buram && !terpotong;
        terakhir = n;
        sudutKini = n;
        if (!diam || !otomatis || tungguGanti || kini < bolehLagi) mulaiDiam = 0;
        else if (mulaiDiam == 0) mulaiDiam = kini;
        float maju = mulaiDiam == 0 ? 0 : Math.min(1f, (kini - mulaiDiam) / (float) LAMA_DIAM);
        garis.atur(n, maju);
        umumkan(arahan);
        if (maju >= 1) {
            mulaiDiam = 0;
            layar.runOnUiThread(new Runnable() { public void run() { potret(); } });
        }
    }

    private void umumkan(final int k) {
        if (k == keadaanKini) return;
        keadaanKini = k;
        layar.runOnUiThread(new Runnable() { public void run() { if (hidup) p.keadaan(k); } });
    }

    private static float rataTerang(int[] px) {
        long j = 0;
        for (int i = 0; i < px.length; i += 3) { int c = px[i]; j += ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29) >> 8; }
        return j / (float) ((px.length + 2) / 3);
    }

    /**
     * Ketajaman tulisan di dalam benda: rata-rata 10% perubahan terang paling tajam, dibagi terang setempat.
     * Foto tajam sekitar 15 sampai 80, buram berat di bawah 4.
     */
    private static float tajam(int[] px, float[] q) {
        float x0 = Math.min(Math.min(q[0], q[2]), Math.min(q[4], q[6])), x1 = Math.max(Math.max(q[0], q[2]), Math.max(q[4], q[6]));
        float y0 = Math.min(Math.min(q[1], q[3]), Math.min(q[5], q[7])), y1 = Math.max(Math.max(q[1], q[3]), Math.max(q[5], q[7]));
        int a = Math.max(1, (int) (x0 + (x1 - x0) * 0.15f)), b = Math.min(AW - 2, (int) (x1 - (x1 - x0) * 0.15f));
        int c = Math.max(1, (int) (y0 + (y1 - y0) * 0.15f)), d = Math.min(AH - 2, (int) (y1 - (y1 - y0) * 0.15f));
        if (b - a < 8 || d - c < 8) return 0;
        int[] hist = new int[512];
        long jt = 0;
        int n = 0;
        for (int y = c; y <= d; y++) for (int x = a; x <= b; x++) {
            int p = y * AW + x;
            int l = ab(px[p]) * 4 - ab(px[p - 1]) - ab(px[p + 1]) - ab(px[p - AW]) - ab(px[p + AW]);
            hist[Math.min(511, Math.abs(l))]++;
            jt += ab(px[p]);
            n++;
        }
        int sisa = n / 10, v = 511;
        long jum = 0;
        int ambil = 0;
        while (v > 0 && ambil < sisa) { int k = Math.min(hist[v], sisa - ambil); jum += (long) k * v; ambil += k; v--; }
        return ambil == 0 ? 0 : jum / (float) ambil / (jt / (float) n + 24) * 100;
    }

    private static int ab(int c) { return ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29) >> 8; }

    private static float luas(float[] q) {
        float a = 0;
        for (int i = 0; i < 4; i++) { int j = (i + 1) % 4; a += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1]; }
        return Math.abs(a) / 2;
    }

    /** YUV sensor ke RGB kecil yang sudah tegak. */
    private int[] keRgb(Image i) {
        int w = i.getWidth(), h = i.getHeight();
        Image.Plane[] b = i.getPlanes();
        ByteBuffer y = b[0].getBuffer(), u = b[1].getBuffer(), v = b[2].getBuffer();
        int by = b[0].getRowStride(), py = b[0].getPixelStride(), bu = b[1].getRowStride(), pu = b[1].getPixelStride(), bv = b[2].getRowStride(), pv = b[2].getPixelStride();
        int[] o = new int[AW * AH];
        for (int ty = 0; ty < AH; ty++) for (int tx = 0; tx < AW; tx++) {
            float a = (tx + 0.5f) / AW, c = (ty + 0.5f) / AH, sx, sy;
            if (putaran == 90) { sx = c; sy = 1 - a; }
            else if (putaran == 270) { sx = 1 - c; sy = a; }
            else if (putaran == 180) { sx = 1 - a; sy = 1 - c; }
            else { sx = a; sy = c; }
            int x = Math.min(w - 2, (int) (sx * w)), z = Math.min(h - 2, (int) (sy * h));
            int p0 = z * by + x * py;
            int Y = ((y.get(p0) & 255) + (y.get(p0 + py) & 255) + (y.get(p0 + by) & 255) + (y.get(p0 + by + py) & 255)) >> 2;
            int U = (u.get((z >> 1) * bu + (x >> 1) * pu) & 255) - 128, V = (v.get((z >> 1) * bv + (x >> 1) * pv) & 255) - 128;
            o[ty * AW + tx] = 0xff000000 | jepit(Y + 1.402f * V) << 16 | jepit(Y - 0.344f * U - 0.714f * V) << 8 | jepit(Y + 1.772f * U);
        }
        return o;
    }

    private static int jepit(float v) { return v < 0 ? 0 : v > 255 ? 255 : (int) v; }

    /** Garis kuning di tepi kertas; mengisi dari redup ke terang selama kertas diam. */
    private static class Garis extends View {
        private float[] q;
        private float maju;
        private final Paint c = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path jalur = new Path();
        private final float dp;

        Garis(Context k) { super(k); dp = getResources().getDisplayMetrics().density; }

        synchronized void atur(float[] s, float m) { q = s; maju = m; postInvalidate(); }

        @Override protected void onDraw(Canvas k) {
            float[] s;
            float m;
            synchronized (this) { s = q; m = maju; }
            if (s == null) return;
            int w = getWidth(), h = getHeight();
            jalur.rewind();
            jalur.moveTo(s[0] * w, s[1] * h);
            for (int i = 1; i < 4; i++) jalur.lineTo(s[i * 2] * w, s[i * 2 + 1] * h);
            jalur.close();
            c.setStyle(Paint.Style.FILL);
            c.setColor(0xffffd447);
            c.setAlpha((int) (24 + 70 * m));
            k.drawPath(jalur, c);
            c.setAlpha(255);
            c.setStyle(Paint.Style.STROKE);
            c.setStrokeJoin(Paint.Join.ROUND);
            c.setStrokeWidth(4 * dp);
            k.drawPath(jalur, c);
            for (int i = 0; i < 4; i++) {
                c.setStyle(Paint.Style.FILL);
                c.setColor(0xffffffff);
                k.drawCircle(s[i * 2] * w, s[i * 2 + 1] * h, 8 * dp, c);
                c.setStyle(Paint.Style.STROKE);
                c.setColor(0xffffd447);
                k.drawCircle(s[i * 2] * w, s[i * 2 + 1] * h, 8 * dp, c);
            }
        }
    }
}
