package io.fixture;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import androidx.core.content.FileProvider;
import java.io.*;

public class Sender extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        File dir = new File(getCacheDir(), "samples");
        dir.mkdirs();
        File sample = new File(dir, "sample.txt");
        try (FileWriter w = new FileWriter(sample)) {
            w.write("DefaultGuard sample");
        } catch (IOException e) { throw new IllegalStateException(e); }
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".samples", sample);
        startActivity(new Intent(Intent.ACTION_VIEW)
            .setClassName("io.defaultguard", "io.defaultguard.Router")
            .setDataAndType(uri, "application/octet-stream")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        finish();
    }
}
