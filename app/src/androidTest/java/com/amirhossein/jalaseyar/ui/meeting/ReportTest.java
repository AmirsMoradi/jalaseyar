package com.amirhossein.jalaseyar.ui.meeting;

import android.content.Context;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.amirhossein.jalaseyar.ai.Minutes;
import com.amirhossein.jalaseyar.export.FormalMinutes;
import com.amirhossein.jalaseyar.export.PdfExporter;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ReportTest {
    @Test public void existingDraftRetainsAudioAfterEditing() throws Exception {
        ReportData report = new ReportData("{\"source\":\"old\",\"entries\":[{\"type\":0,\"start\":12,"
                + "\"end\":90,\"text\":\"خلاصه\",\"owner\":\"\",\"due\":\"\"}]}");
        assertFalse(report.edited);
        assertEquals("", report.chair);
        report.edited = true;
        report.chair = "لیلا";
        report.entries.add(new Minutes.Entry(Minutes.TASK, -1, -1, "بازبینی", "مینا", "شنبه"));
        ReportData saved = new ReportData(report.encode());
        assertEquals("لیلا", saved.chair);
        assertTrue(saved.edited);
        assertEquals(12, saved.entries.get(0).start);
        assertEquals(-1, saved.entries.get(1).start);
        assertEquals("مینا", saved.entries.get(1).owner);
        assertEquals("شنبه", saved.entries.get(1).due);
    }

    @Test public void pdfOpensWithNativeRenderer() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        FormalMinutes.Data data = new FormalMinutes.Data();
        data.title = "پیگیری مصوبات";
        data.date = "۱۴۰۵/۰۹/۱۶";
        for (int i = 0; i < 60; i++) {
            data.entries.add(new Minutes.Entry(Minutes.TASK, -1, -1, "بررسی و تأیید گزارش " + i, "مینا", "شنبه"));
        }
        File pdf = new PdfExporter(app).write(app, data);
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(fd)) {
            assertTrue(renderer.getPageCount() > 1);
            try (PdfRenderer.Page page = renderer.openPage(0)) {
                assertEquals(595, page.getWidth());
                assertEquals(842, page.getHeight());
            }
        } finally {
            pdf.delete();
        }
    }
}
