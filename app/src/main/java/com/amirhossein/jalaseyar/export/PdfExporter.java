package com.amirhossein.jalaseyar.export;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;

import com.amirhossein.jalaseyar.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

public final class PdfExporter {
    private static final int SCALE = 3;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Typeface regular, bold;

    public PdfExporter(Context context) {
        regular = context.getResources().getFont(R.font.vazir_regular);
        bold = context.getResources().getFont(R.font.vazir_bold);
        paint.setTextLocale(Locale.forLanguageTag("fa-IR"));
    }

    private float measure(String text, int size, boolean heavy) {
        paint.setTypeface(heavy ? bold : regular);
        paint.setTextSize(size * SCALE);
        return paint.measureText(text) / SCALE;
    }

    private void draw(Canvas canvas, FormalMinutes.Mark mark) {
        paint.setColor(mark.color);
        if (mark.text == null) {
            canvas.drawRect(mark.x, mark.y, mark.x + mark.width, mark.y + mark.height, paint);
            return;
        }
        measure(mark.text, mark.size, mark.bold);
        StaticLayout layout = StaticLayout.Builder.obtain(mark.text, 0, mark.text.length(), paint, mark.width * SCALE)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build();
        canvas.save();
        canvas.translate(mark.x, mark.y + mark.size + 2 - layout.getLineBaseline(0) / (float) SCALE);
        canvas.scale(1f / SCALE, 1f / SCALE);
        layout.draw(canvas);
        canvas.restore();
    }

    public File write(Context context, FormalMinutes.Data data) throws IOException {
        File directory = new File(context.getCacheDir(), "pdf");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException();
        File[] files = directory.listFiles();
        if (files != null) {
            long cutoff = System.currentTimeMillis() - 86400000L;
            for (File file : files) if (file.lastModified() < cutoff) file.delete();
        }
        File file = File.createTempFile("JalaseYar-", ".pdf", directory);
        PdfDocument pdf = new PdfDocument();
        try (FileOutputStream out = new FileOutputStream(file)) {
            int number = 0;
            for (List<FormalMinutes.Mark> rows : FormalMinutes.plan(data, this::measure)) {
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(
                        FormalMinutes.WIDTH, FormalMinutes.HEIGHT, ++number).create();
                PdfDocument.Page page = pdf.startPage(info);
                try {
                    for (FormalMinutes.Mark mark : rows) draw(page.getCanvas(), mark);
                } finally {
                    pdf.finishPage(page);
                }
            }
            pdf.writeTo(out);
        } catch (RuntimeException | IOException e) {
            file.delete();
            throw e;
        } finally {
            pdf.close();
        }
        return file;
    }
}
