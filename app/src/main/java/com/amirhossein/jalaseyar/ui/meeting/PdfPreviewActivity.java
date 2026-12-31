package com.amirhossein.jalaseyar.ui.meeting;

import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.amirhossein.jalaseyar.R;
import com.amirhossein.jalaseyar.databinding.ActivityPdfPreviewBinding;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PdfPreviewActivity extends AppCompatActivity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ActivityResultLauncher<String> save = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/pdf"), this::copy);
    private ActivityPdfPreviewBinding b;
    private File file;
    private int page, count;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityPdfPreviewBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        String name = getIntent().getStringExtra("file");
        if (name == null || !name.equals(new File(name).getName())) {
            finish();
            return;
        }
        file = new File(new File(getCacheDir(), "pdf"), name);
        b.back.setOnClickListener(v -> finish());
        b.prev.setOnClickListener(v -> show(page - 1));
        b.next.setOnClickListener(v -> show(page + 1));
        b.save.setOnClickListener(v -> save.launch(file.getName()));
        b.share.setOnClickListener(v -> share());
        show(state == null ? 0 : state.getInt("page"));
    }

    private void busy(boolean active) {
        b.progress.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        b.prev.setEnabled(!active && page > 0);
        b.next.setEnabled(!active && page + 1 < count);
        b.save.setEnabled(!active);
        b.share.setEnabled(!active);
    }

    private void show(int index) {
        busy(true);
        int width = Math.min(1800, Math.max(1000, getResources().getDisplayMetrics().widthPixels));
        worker.execute(() -> {
            try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfRenderer renderer = new PdfRenderer(fd);
                 PdfRenderer.Page current = renderer.openPage(index)) {
                int total = renderer.getPageCount();
                Bitmap image = Bitmap.createBitmap(width, width * current.getHeight() / current.getWidth(),
                        Bitmap.Config.ARGB_8888);
                image.eraseColor(Color.WHITE);
                current.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    page = index;
                    count = total;
                    b.page.setText(getString(R.string.paper_page, page + 1, count));
                    b.image.setImageBitmap(image);
                    busy(false);
                });
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    toast(R.string.paper_error);
                    finish();
                });
            }
        });
    }

    private void copy(Uri uri) {
        if (uri == null) return;
        busy(true);
        worker.execute(() -> {
            boolean saved = false;
            try (FileInputStream in = new FileInputStream(file);
                 OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IOException();
                byte[] buffer = new byte[32768];
                int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                out.flush();
                saved = true;
            } catch (IOException | RuntimeException e) {
                saved = false;
            }
            int result = saved ? R.string.paper_saved : R.string.paper_error;
            runOnUiThread(() -> {
                toast(result);
                if (!isDestroyed()) busy(false);
            });
        });
    }

    private void share() {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".pdf", file);
            Intent intent = new Intent(Intent.ACTION_SEND).setType("application/pdf")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri(file.getName(), uri));
            startActivity(Intent.createChooser(intent, getString(R.string.paper_share)));
        } catch (RuntimeException e) {
            toast(R.string.paper_error);
        }
    }

    private void toast(int res) {
        Toast.makeText(getApplicationContext(), res, Toast.LENGTH_SHORT).show();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("page", page);
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }
}
