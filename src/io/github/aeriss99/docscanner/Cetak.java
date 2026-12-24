package io.github.aeriss99.docscanner;

import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/** Mengirim PDF yang sudah jadi ke layanan cetak Android. */
class Cetak extends PrintDocumentAdapter {
    private final File pdf;
    private final int halaman;

    Cetak(File pdf, int halaman) { this.pdf = pdf; this.halaman = halaman; }

    @Override public void onLayout(PrintAttributes lama, PrintAttributes baru, CancellationSignal batal, LayoutResultCallback c, Bundle b) {
        if (batal.isCanceled()) { c.onLayoutCancelled(); return; }
        c.onLayoutFinished(new PrintDocumentInfo.Builder(pdf.getName()).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(halaman).build(), !baru.equals(lama));
    }

    @Override public void onWrite(PageRange[] r, ParcelFileDescriptor tujuan, CancellationSignal batal, WriteResultCallback c) {
        try {
            Dokumen.salin(new FileInputStream(pdf), new FileOutputStream(tujuan.getFileDescriptor()));
            c.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
        } catch (IOException e) { c.onWriteFailed(e.getMessage()); }
    }
}
